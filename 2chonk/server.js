import "dotenv/config";
import http from "node:http";
import crypto from "node:crypto";
import express from "express";
import { Server as SocketIOServer } from "socket.io";
import pg from "pg";
import {
  S3Client,
  PutObjectCommand,
  GetObjectCommand,
  HeadObjectCommand,
  DeleteObjectCommand,
  ListObjectsV2Command,
} from "@aws-sdk/client-s3";

const { Pool } = pg;

const PORT = Number(process.env.PORT || 3000);
const HEX64_RE = /^[0-9a-f]{64}$/;
const ROOM_KEY_RE = /^[a-zA-Z0-9_-]{8,128}$/;
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
// Supports non-expiring room assets (rooms/<roomId>/<uuid>) and media-only auto-expiring
// prefixes (media/images/<roomId>/<uuid>, media/videos/<roomId>/<uuid>) for R2 lifecycle rules.
const MEDIA_KEY_RE =
  /^(?:rooms|media\/images|media\/videos)\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const SENDER_RE = /^[\p{L}\p{N}_ .-]{1,48}$/u;
const MEMBER_ID_RE = /^[a-zA-Z0-9_.:@ -]{1,80}$/;
const ROOM_SELECT_COLS =
  "id, code_hash, created_at, receipts, moods, nicknames, last_seen, is_group, group_name, creator_id, admin_id, admin_ids, members, banned_members";
const VALID_TYPES = new Set([
  "text",
  "image",
  "doodle",
  "gif-mood",
  "sticker",
  "voice",
  "video",
  "file",
  "game",
]);
const VALID_GAMES = new Set([
  "ttt",
  "tictactoe",
  "rps",
  "c4",
  "gma",
  "guess_my_answer",
  "queens",
  "hangman",
  "tango",
]);
const VALID_REACTIONS = new Set(["love", "wow", "laugh", "sad"]);
const FEED_REACTION_TYPES = ["support", "love", "funny", "shock", "sad"];
const VALID_FEED_REACTIONS = new Set(FEED_REACTION_TYPES);
const FEED_COMMENT_KEYS = [
  "nice",
  "love_this",
  "awesome",
  "made_me_smile",
  "so_good",
  "thanks_for_sharing",
  "this_is_great",
  "sending_hugs",
];
const VALID_FEED_COMMENT_KEYS = new Set(FEED_COMMENT_KEYS);
const VALID_FEED_MEDIA_TYPES = new Set(["image", "video"]);
const MAX_FEED_CAPTION_LENGTH = 2000;
const MAX_FEED_MEDIA_URL_LENGTH = 2048;
const EMPTY_ROOM_MAX_AGE_HOURS = 48;
const EMPTY_ROOM_CLEANUP_INTERVAL_MS = 6 * 60 * 60 * 1000; // 6 hours
const DUPLICATE_ROOM_CODE_ERROR =
  "That secret code is already in use. Please choose another.";
const FEED_HANDLE_RE = /^[a-zA-Z0-9_.-]{3,30}$/;
const FEED_PIN_RE = /^\d{6}$/;
const FEED_AUTH_RATE_WINDOW_MS = 15 * 60 * 1000; // 15 minutes
const FEED_AUTH_MAX_FAILURES = 5;

// ---------- PostgreSQL Pool ----------
const useSsl =
  process.env.PG_SSL === "false"
    ? false
    : process.env.DATABASE_URL &&
        !process.env.DATABASE_URL.includes("localhost") &&
        !process.env.DATABASE_URL.includes("127.0.0.1")
      ? { rejectUnauthorized: false }
      : false;

const pool = new Pool({
  connectionString: process.env.DATABASE_URL,
  ssl: useSsl,
});

async function initDb() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS rooms (
      id UUID PRIMARY KEY,
      code_hash TEXT NOT NULL UNIQUE,
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
      receipts JSONB NOT NULL DEFAULT '{}'::jsonb,
      moods JSONB NOT NULL DEFAULT '{}'::jsonb,
      nicknames JSONB NOT NULL DEFAULT '{}'::jsonb,
      last_seen JSONB NOT NULL DEFAULT '{}'::jsonb,
      is_group BOOLEAN NOT NULL DEFAULT FALSE,
      group_name TEXT,
      creator_id TEXT,
      admin_id TEXT,
      members JSONB NOT NULL DEFAULT '[]'::jsonb,
      banned_members JSONB NOT NULL DEFAULT '[]'::jsonb
    );
  `);

  // Idempotent column additions for existing databases (Room 1 and 1-on-1 rooms stay is_group = FALSE)
  await pool.query(`ALTER TABLE rooms ADD COLUMN IF NOT EXISTS nicknames JSONB NOT NULL DEFAULT '{}'::jsonb;`);
  await pool.query(`ALTER TABLE rooms ADD COLUMN IF NOT EXISTS is_group BOOLEAN NOT NULL DEFAULT FALSE;`);
  await pool.query(`ALTER TABLE rooms ADD COLUMN IF NOT EXISTS group_name TEXT;`);
  await pool.query(`ALTER TABLE rooms ADD COLUMN IF NOT EXISTS creator_id TEXT;`);
  await pool.query(`ALTER TABLE rooms ADD COLUMN IF NOT EXISTS admin_id TEXT;`);
  await pool.query(`ALTER TABLE rooms ADD COLUMN IF NOT EXISTS admin_ids JSONB NOT NULL DEFAULT '[]'::jsonb;`);
  await pool.query(`ALTER TABLE rooms ADD COLUMN IF NOT EXISTS members JSONB NOT NULL DEFAULT '[]'::jsonb;`);
  await pool.query(`ALTER TABLE rooms ADD COLUMN IF NOT EXISTS banned_members JSONB NOT NULL DEFAULT '[]'::jsonb;`);

  // Safe backfill: preserve existing group creators as admin_id without touching 1-on-1 rooms
  await pool.query(`
    UPDATE rooms
    SET admin_id = creator_id
    WHERE is_group = TRUE AND admin_id IS NULL AND creator_id IS NOT NULL;
  `);

  // Case-insensitive unique constraint on room secret code hashes (safe idempotent migration)
  await pool.query(`
    DO $$
    BEGIN
      CREATE UNIQUE INDEX IF NOT EXISTS idx_rooms_code_hash_lower_unique
      ON rooms (LOWER(code_hash));
    EXCEPTION
      WHEN unique_violation THEN
        RAISE NOTICE 'Skipped idx_rooms_code_hash_lower_unique due to pre-existing case-variant rows.';
    END $$;
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS messages (
      id UUID PRIMARY KEY,
      room_id UUID NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
      sender TEXT NOT NULL CHECK (char_length(trim(sender)) > 0),
      type TEXT NOT NULL DEFAULT 'text',
      ciphertext TEXT NOT NULL DEFAULT '',
      iv TEXT NOT NULL DEFAULT '',
      media_key TEXT,
      mime_type TEXT,
      duration INTEGER,
      game TEXT,
      game_state JSONB,
      reactions JSONB NOT NULL DEFAULT '{}'::jsonb,
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
      edited_at TIMESTAMPTZ,
      seen_at TIMESTAMPTZ
    );
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_messages_room_created
    ON messages (room_id, created_at ASC);
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS stickers (
      id UUID PRIMARY KEY,
      room_id UUID NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
      media_key TEXT NOT NULL,
      iv TEXT NOT NULL DEFAULT '',
      mime_type TEXT NOT NULL,
      label TEXT NOT NULL DEFAULT 'sticker',
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_stickers_room_created
    ON stickers (room_id, created_at DESC);
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS notes (
      id UUID PRIMARY KEY,
      room_id UUID NOT NULL REFERENCES rooms(id) ON DELETE CASCADE,
      ciphertext TEXT NOT NULL,
      iv TEXT NOT NULL,
      done BOOLEAN NOT NULL DEFAULT FALSE,
      by_sender TEXT NOT NULL CHECK (char_length(trim(by_sender)) > 0),
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_notes_room_created
    ON notes (room_id, created_at DESC);
  `);

  // Backward-compatible migration: drop legacy 2-user ('me', 'him') CHECK constraints on existing DBs
  // so multi-member rooms can store arbitrary member names while preserving 100% of existing Room 1 data.
  await pool.query(`
    DO $$
    DECLARE
      c RECORD;
    BEGIN
      FOR c IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'messages'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%him%'
      LOOP
        EXECUTE format('ALTER TABLE messages DROP CONSTRAINT IF EXISTS %I', c.conname);
      END LOOP;

      FOR c IN
        SELECT conname
        FROM pg_constraint
        WHERE conrelid = 'notes'::regclass
          AND contype = 'c'
          AND pg_get_constraintdef(oid) LIKE '%him%'
      LOOP
        EXECUTE format('ALTER TABLE notes DROP CONSTRAINT IF EXISTS %I', c.conname);
      END LOOP;
    END $$;
  `);

  // ---------- Global Non-Human Feed Tables (safe idempotent migration) ----------
  await pool.query(`
    CREATE TABLE IF NOT EXISTS feed_posts (
      id UUID PRIMARY KEY,
      author_id TEXT NOT NULL,
      author_name TEXT NOT NULL,
      caption TEXT NOT NULL DEFAULT '',
      media_url TEXT,
      media_type TEXT CHECK (media_type IS NULL OR media_type IN ('image', 'video')),
      report_count INTEGER NOT NULL DEFAULT 0,
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`ALTER TABLE feed_posts ADD COLUMN IF NOT EXISTS caption TEXT NOT NULL DEFAULT '';`);
  await pool.query(`ALTER TABLE feed_posts ADD COLUMN IF NOT EXISTS media_url TEXT;`);
  await pool.query(`ALTER TABLE feed_posts ADD COLUMN IF NOT EXISTS media_type TEXT;`);
  await pool.query(`ALTER TABLE feed_posts ADD COLUMN IF NOT EXISTS report_count INTEGER NOT NULL DEFAULT 0;`);
  await pool.query(`ALTER TABLE feed_posts ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();`);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_feed_posts_created_at
    ON feed_posts (created_at DESC);
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS feed_reactions (
      post_id UUID NOT NULL REFERENCES feed_posts(id) ON DELETE CASCADE,
      user_id TEXT NOT NULL,
      reaction_type TEXT NOT NULL CHECK (reaction_type IN ('support', 'love', 'funny', 'shock', 'sad')),
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
      PRIMARY KEY (post_id, user_id)
    );
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_feed_reactions_post
    ON feed_reactions (post_id);
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS feed_comments (
      id UUID PRIMARY KEY,
      post_id UUID NOT NULL REFERENCES feed_posts(id) ON DELETE CASCADE,
      author_id TEXT NOT NULL,
      author_name TEXT NOT NULL,
      comment_key TEXT NOT NULL CHECK (
        comment_key IN (
          'nice',
          'love_this',
          'awesome',
          'made_me_smile',
          'so_good',
          'thanks_for_sharing',
          'this_is_great',
          'sending_hugs'
        )
      ),
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_feed_comments_post_created
    ON feed_comments (post_id, created_at ASC);
  `);

  // ---------- Feed Profile Accounts, Sessions & Room Linking (safe idempotent migration) ----------
  await pool.query(`
    CREATE TABLE IF NOT EXISTS feed_users (
      id UUID PRIMARY KEY,
      handle TEXT NOT NULL,
      display_name TEXT NOT NULL,
      pin_hash TEXT NOT NULL,
      recovery_phone_hash TEXT NOT NULL,
      avatar_url TEXT,
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`ALTER TABLE feed_users ADD COLUMN IF NOT EXISTS display_name TEXT NOT NULL DEFAULT '';`);
  await pool.query(`ALTER TABLE feed_users ADD COLUMN IF NOT EXISTS pin_hash TEXT NOT NULL DEFAULT '';`);
  await pool.query(`ALTER TABLE feed_users ADD COLUMN IF NOT EXISTS recovery_phone_hash TEXT NOT NULL DEFAULT '';`);
  await pool.query(`ALTER TABLE feed_users ADD COLUMN IF NOT EXISTS avatar_url TEXT;`);
  await pool.query(`ALTER TABLE feed_users ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();`);

  await pool.query(`
    CREATE UNIQUE INDEX IF NOT EXISTS idx_feed_users_handle_lower_unique
    ON feed_users (LOWER(handle));
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS feed_sessions (
      token_hash TEXT PRIMARY KEY,
      user_id UUID NOT NULL REFERENCES feed_users(id) ON DELETE CASCADE,
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
      last_used_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_feed_sessions_user
    ON feed_sessions (user_id);
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS user_rooms (
      id UUID PRIMARY KEY,
      user_id UUID NOT NULL REFERENCES feed_users(id) ON DELETE CASCADE,
      room_code TEXT NOT NULL,
      status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'left', 'removed')),
      joined_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`ALTER TABLE user_rooms ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'active';`);
  await pool.query(`ALTER TABLE user_rooms ADD COLUMN IF NOT EXISTS joined_at TIMESTAMPTZ NOT NULL DEFAULT NOW();`);

  await pool.query(`
    CREATE UNIQUE INDEX IF NOT EXISTS idx_user_rooms_user_room_lower_unique
    ON user_rooms (user_id, LOWER(room_code));
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_user_rooms_user_status
    ON user_rooms (user_id, status);
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS user_reports (
      id UUID PRIMARY KEY,
      reporter_id UUID NOT NULL REFERENCES feed_users(id) ON DELETE CASCADE,
      target_type TEXT NOT NULL,
      target_id TEXT NOT NULL,
      target_label TEXT NOT NULL DEFAULT '',
      reason TEXT NOT NULL DEFAULT '',
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_user_reports_reporter_created
    ON user_reports (reporter_id, created_at DESC);
  `);

  await pool.query(`
    CREATE TABLE IF NOT EXISTS user_blocks (
      id UUID PRIMARY KEY,
      user_id UUID NOT NULL REFERENCES feed_users(id) ON DELETE CASCADE,
      target_id TEXT NOT NULL,
      target_label TEXT NOT NULL DEFAULT '',
      room_code TEXT NOT NULL DEFAULT '',
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
  `);

  await pool.query(`
    CREATE UNIQUE INDEX IF NOT EXISTS idx_user_blocks_user_target_lower_unique
    ON user_blocks (user_id, LOWER(target_id));
  `);

  await pool.query(`
    CREATE INDEX IF NOT EXISTS idx_user_blocks_user_created
    ON user_blocks (user_id, created_at DESC);
  `);
}

// ---------- Cloudflare R2 Client (S3-compatible) ----------
function sanitizeR2Endpoint(rawEndpoint, rawAccountId) {
  let raw = String(rawEndpoint || "").trim();
  if (!raw) {
    raw = String(rawAccountId || "").trim();
  }
  if (!raw) return { endpoint: "", hostname: "" };

  // Strip accidental surrounding quotes
  raw = raw.replace(/^["']+|["']+$/g, "").trim();

  // Strip any leading scheme(s), including accidental duplicates like "https://https://"
  while (/^https?:\/+/i.test(raw)) {
    raw = raw.replace(/^https?:\/+/i, "").trim();
  }

  // Keep host[:port] only (drops trailing slashes or accidental /bucket paths)
  raw = raw.replace(/^\/+/, "").split(/[/?#]/)[0].trim();
  if (!raw) return { endpoint: "", hostname: "" };

  // If a bare Cloudflare account ID was provided, construct the R2 S3 hostname
  const host = raw.includes(".") ? raw : `${raw}.r2.cloudflarestorage.com`;

  try {
    const parsed = new URL(`https://${host}`);
    if (
      !parsed.hostname ||
      parsed.hostname === "https" ||
      parsed.hostname === "http" ||
      !parsed.hostname.includes(".")
    ) {
      return { endpoint: "", hostname: "" };
    }
    return {
      endpoint: parsed.origin,
      hostname: parsed.hostname,
    };
  } catch {
    return { endpoint: "", hostname: "" };
  }
}

const { endpoint: r2Endpoint, hostname: r2EndpointHost } = sanitizeR2Endpoint(
  process.env.R2_ENDPOINT,
  process.env.R2_ACCOUNT_ID
);
const r2AccessKeyId = String(process.env.R2_ACCESS_KEY_ID || "").trim();
const r2SecretAccessKey = String(process.env.R2_SECRET_ACCESS_KEY || "").trim();
const r2Bucket = String(
  process.env.R2_BUCKET_NAME || process.env.R2_BUCKET || ""
)
  .trim()
  .replace(/^["']+|["']+$/g, "")
  .trim();

const hasR2 = Boolean(
  r2Endpoint && r2AccessKeyId && r2SecretAccessKey && r2Bucket
);

const r2Client = hasR2
  ? new S3Client({
      region: "auto",
      endpoint: r2Endpoint,
      forcePathStyle: true,
      credentials: {
        accessKeyId: r2AccessKeyId,
        secretAccessKey: r2SecretAccessKey,
      },
    })
  : null;

const MAX_PRESIGN_BYTES = 160 * 1024 * 1024; // 150MB max raw video + AES-GCM tag headroom

// Configurable R2 storage cap & media-only expiry settings (override via Railway env vars)
const parsedMaxStorageGb = Number(process.env.R2_MAX_STORAGE_GB);
const R2_MAX_STORAGE_GB =
  Number.isFinite(parsedMaxStorageGb) && parsedMaxStorageGb > 0
    ? parsedMaxStorageGb
    : 10;
const R2_MAX_STORAGE_BYTES = Math.round(
  R2_MAX_STORAGE_GB * 1024 * 1024 * 1024
);
const parsedExpiryDays = Number(process.env.R2_MEDIA_EXPIRY_DAYS);
const R2_MEDIA_EXPIRY_DAYS =
  Number.isFinite(parsedExpiryDays) && parsedExpiryDays > 0
    ? Math.round(parsedExpiryDays)
    : 7;

const R2_USAGE_CACHE_TTL_MS = 60 * 1000;
let r2UsageCache = { usedBytes: 0, objectCount: 0, updatedAt: 0 };
let r2UsageInFlight = null;

function formatR2UsageResponse(usedBytes) {
  const safeUsed = Math.max(0, Number(usedBytes) || 0);
  const usedGb = Number((safeUsed / (1024 * 1024 * 1024)).toFixed(3));
  const percent =
    R2_MAX_STORAGE_BYTES > 0
      ? Math.min(100, Number(((safeUsed / R2_MAX_STORAGE_BYTES) * 100).toFixed(1)))
      : 0;
  return {
    used_bytes: safeUsed,
    max_bytes: R2_MAX_STORAGE_BYTES,
    used_gb: usedGb,
    max_gb: R2_MAX_STORAGE_GB,
    percent,
    expiry_days: R2_MEDIA_EXPIRY_DAYS,
  };
}

async function getR2StorageUsage(forceRefresh = false) {
  if (!r2Client || !hasR2) {
    return formatR2UsageResponse(0);
  }
  const now = Date.now();
  if (
    !forceRefresh &&
    r2UsageCache.updatedAt > 0 &&
    now - r2UsageCache.updatedAt < R2_USAGE_CACHE_TTL_MS
  ) {
    return formatR2UsageResponse(r2UsageCache.usedBytes);
  }
  if (r2UsageInFlight) {
    return r2UsageInFlight;
  }

  r2UsageInFlight = (async () => {
    try {
      let totalBytes = 0;
      let totalObjects = 0;
      let continuationToken = undefined;
      let pages = 0;
      do {
        const resp = await r2Client.send(
          new ListObjectsV2Command({
            Bucket: r2Bucket,
            ContinuationToken: continuationToken,
            MaxKeys: 1000,
          })
        );
        const contents = Array.isArray(resp.Contents) ? resp.Contents : [];
        for (const obj of contents) {
          if (typeof obj.Size === "number" && obj.Size > 0) {
            totalBytes += obj.Size;
          }
          totalObjects += 1;
        }
        continuationToken = resp.IsTruncated ? resp.NextContinuationToken : undefined;
        pages += 1;
      } while (continuationToken && pages < 100);

      r2UsageCache = {
        usedBytes: totalBytes,
        objectCount: totalObjects,
        updatedAt: Date.now(),
      };
      return formatR2UsageResponse(totalBytes);
    } catch (err) {
      console.error("R2 usage scan error:", err);
      return formatR2UsageResponse(r2UsageCache.usedBytes);
    } finally {
      r2UsageInFlight = null;
    }
  })();

  return r2UsageInFlight;
}

function recordR2UploadBytes(bytes) {
  const n = Number(bytes);
  if (r2UsageCache.updatedAt > 0 && Number.isFinite(n) && n > 0) {
    r2UsageCache.usedBytes += n;
    r2UsageCache.objectCount += 1;
  }
}

function buildMediaKey(roomId, mediaType) {
  const normalized = String(mediaType || "").trim().toLowerCase();
  const id = crypto.randomUUID();
  // Media-only auto-expiry prefixes (configured via Cloudflare R2 lifecycle rules on media/images/ & media/videos/)
  if (normalized === "image" || normalized === "photo") {
    return `media/images/${roomId}/${id}`;
  }
  if (normalized === "video") {
    return `media/videos/${roomId}/${id}`;
  }
  // Stickers, doodles, voice notes, documents/files, and custom audio stay non-expiring under rooms/
  return `rooms/${roomId}/${id}`;
}

function mediaKeyBelongsToRoom(mediaKey, roomId) {
  if (!mediaKey || !roomId || !MEDIA_KEY_RE.test(mediaKey)) return false;
  return (
    mediaKey.startsWith(`rooms/${roomId}/`) ||
    mediaKey.startsWith(`media/images/${roomId}/`) ||
    mediaKey.startsWith(`media/videos/${roomId}/`)
  );
}

function encodeRfc3986(str) {
  return encodeURIComponent(str).replace(
    /[!'()*]/g,
    (c) => `%${c.charCodeAt(0).toString(16).toUpperCase()}`
  );
}

function hmacSha256(key, data) {
  return crypto.createHmac("sha256", key).update(data, "utf8").digest();
}

function createR2PresignedPutUrl(mediaKey, expiresSeconds = 600) {
  const safeExpires = Math.max(60, Math.min(3600, Math.floor(expiresSeconds)));
  const now = new Date();
  const yyyy = String(now.getUTCFullYear());
  const mm = String(now.getUTCMonth() + 1).padStart(2, "0");
  const dd = String(now.getUTCDate()).padStart(2, "0");
  const HH = String(now.getUTCHours()).padStart(2, "0");
  const MM = String(now.getUTCMinutes()).padStart(2, "0");
  const SS = String(now.getUTCSeconds()).padStart(2, "0");
  const dateStamp = `${yyyy}${mm}${dd}`;
  const amzDate = `${dateStamp}T${HH}${MM}${SS}Z`;
  const region = "auto";
  const service = "s3";
  const credentialScope = `${dateStamp}/${region}/${service}/aws4_request`;

  const endpointUrl = new URL(r2Endpoint);
  const canonicalUri =
    "/" +
    [r2Bucket, ...mediaKey.split("/").filter(Boolean)]
      .map(encodeRfc3986)
      .join("/");

  const queryParams = [
    ["X-Amz-Algorithm", "AWS4-HMAC-SHA256"],
    ["X-Amz-Credential", `${r2AccessKeyId}/${credentialScope}`],
    ["X-Amz-Date", amzDate],
    ["X-Amz-Expires", String(safeExpires)],
    ["X-Amz-SignedHeaders", "host"],
  ].sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0));

  const canonicalQuery = queryParams
    .map(([k, v]) => `${encodeRfc3986(k)}=${encodeRfc3986(v)}`)
    .join("&");

  const canonicalHeaders = `host:${endpointUrl.host}\n`;
  const signedHeaders = "host";
  const canonicalRequest = [
    "PUT",
    canonicalUri,
    canonicalQuery,
    canonicalHeaders,
    signedHeaders,
    "UNSIGNED-PAYLOAD",
  ].join("\n");

  const canonicalHash = crypto
    .createHash("sha256")
    .update(canonicalRequest, "utf8")
    .digest("hex");

  const stringToSign = [
    "AWS4-HMAC-SHA256",
    amzDate,
    credentialScope,
    canonicalHash,
  ].join("\n");

  const kDate = hmacSha256(`AWS4${r2SecretAccessKey}`, dateStamp);
  const kRegion = hmacSha256(kDate, region);
  const kService = hmacSha256(kRegion, service);
  const kSigning = hmacSha256(kService, "aws4_request");
  const signature = crypto
    .createHmac("sha256", kSigning)
    .update(stringToSign, "utf8")
    .digest("hex");

  return `${endpointUrl.origin}${canonicalUri}?${canonicalQuery}&X-Amz-Signature=${signature}`;
}

async function deleteR2ObjectSafe(mediaKey) {
  if (!r2Client || !mediaKey || !MEDIA_KEY_RE.test(mediaKey)) return;
  try {
    await r2Client.send(
      new DeleteObjectCommand({
        Bucket: r2Bucket,
        Key: mediaKey,
      })
    );
    // Invalidate cached usage so next check reflects reclaimed space
    r2UsageCache.updatedAt = 0;
  } catch (_) {
    // Best-effort cleanup
  }
}

// ---------- Helpers ----------
function normalizeRoomKey(raw) {
  if (typeof raw !== "string") return "";
  return raw.trim();
}

function isValidHash(hash) {
  const clean = normalizeRoomKey(hash);
  return HEX64_RE.test(clean) || ROOM_KEY_RE.test(clean);
}

function extractRoomKey(body, headers) {
  const fromBody = normalizeRoomKey(body?.codeHash || body?.roomId || "");
  if (fromBody) return fromBody;
  return normalizeRoomKey(headers?.["x-room-hash"] || headers?.["x-room-id"] || "");
}

function normalizeSender(raw) {
  if (typeof raw !== "string") return "";
  const trimmed = raw.trim();
  if (!trimmed || trimmed.length > 48) return "";
  if (!SENDER_RE.test(trimmed)) return "";
  return trimmed;
}

function isValidSender(sender) {
  return normalizeSender(sender).length > 0;
}

function normalizeMemberId(raw) {
  if (typeof raw !== "string") return "";
  const trimmed = raw.trim();
  if (!trimmed || trimmed.length > 80) return "";
  if (!MEMBER_ID_RE.test(trimmed)) return "";
  return trimmed;
}

function normalizeGroupName(raw) {
  if (typeof raw !== "string") return "";
  return raw.replace(/[\u0000-\u001F\u007F]/g, "").trim().slice(0, 64);
}

function parseMembersList(raw) {
  if (!Array.isArray(raw)) return [];
  const out = [];
  for (const item of raw) {
    if (typeof item === "string" && item.trim()) {
      out.push({ id: item.trim(), name: item.trim(), joined_at: 0 });
    } else if (item && typeof item === "object") {
      const id = String(item.id || item.name || "").trim();
      const name = String(item.name || item.id || "").trim();
      if (id || name) {
        out.push({
          id: id || name,
          name: name || id,
          joined_at: Number(item.joined_at) || 0,
        });
      }
    }
  }
  return out;
}

function parseBannedList(raw) {
  if (!Array.isArray(raw)) return [];
  const out = [];
  for (const item of raw) {
    if (typeof item === "string" && item.trim()) {
      out.push({ id: item.trim(), name: item.trim(), banned_at: 0 });
    } else if (item && typeof item === "object") {
      const id = String(item.id || "").trim();
      const name = String(item.name || "").trim();
      if (id || name) {
        out.push({
          id: id || name,
          name: name || id,
          banned_at: Number(item.banned_at) || 0,
        });
      }
    }
  }
  return out;
}

function isMemberBanned(room, userId, sender) {
  if (!room || !room.is_group) return false;
  const banned = parseBannedList(room.banned_members);
  const cleanId = normalizeMemberId(userId || "").toLowerCase();
  const cleanName = normalizeSender(sender || "").toLowerCase();
  return banned.some((b) => {
    const bId = String(b.id || "").trim().toLowerCase();
    const bName = String(b.name || "").trim().toLowerCase();
    return (
      (cleanId && (bId === cleanId || bName === cleanId)) ||
      (cleanName && (bId === cleanName || bName === cleanName))
    );
  });
}

function resolveRoomAdminId(room) {
  if (!room || !room.is_group) return null;
  const explicit = normalizeMemberId(room.admin_id || room.creator_id || "");
  if (explicit) return explicit;
  const members = parseMembersList(room.members);
  if (members.length === 0) return null;
  // Safe fallback for legacy group rooms without an admin set: earliest/first member
  const ordered = [...members].sort((a, b) => (a.joined_at || 0) - (b.joined_at || 0));
  return ordered[0]?.id || ordered[0]?.name || null;
}

function parseAdminIdsList(raw) {
  if (!Array.isArray(raw)) return [];
  const seen = new Set();
  const out = [];
  for (const item of raw) {
    const id = normalizeMemberId(typeof item === "string" ? item : "");
    if (!id) continue;
    const key = id.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(id);
  }
  return out;
}

function isRoomAdmin(room, callerUserId, callerSender = "") {
  if (!room || !room.is_group) return false;
  const primaryAdminId = resolveRoomAdminId(room);
  const extraAdmins = parseAdminIdsList(room.admin_ids);
  const allAdmins = new Set();
  if (primaryAdminId) allAdmins.add(primaryAdminId.toLowerCase());
  for (const a of extraAdmins) allAdmins.add(a.toLowerCase());
  if (allAdmins.size === 0) return false;
  const cleanId = normalizeMemberId(callerUserId || "").toLowerCase();
  const cleanSender = normalizeSender(callerSender || "").toLowerCase();
  return Boolean(
    (cleanId && allAdmins.has(cleanId)) ||
      (cleanSender && allAdmins.has(cleanSender))
  );
}

function serializeGroupMeta(room, callerUserId = "", callerSender = "", includeCallerRole = true) {
  const members = parseMembersList(room.members);
  const bannedMembers = parseBannedList(room.banned_members);
  const adminId = resolveRoomAdminId(room);
  const adminIds = parseAdminIdsList(room.admin_ids);
  const createdBy = room.creator_id || adminId || null;
  const meta = {
    is_group: Boolean(room.is_group),
    isGroup: Boolean(room.is_group),
    group_name: room.group_name || null,
    groupName: room.group_name || null,
    creator_id: createdBy,
    creatorId: createdBy,
    created_by: createdBy,
    createdBy,
    admin_id: adminId,
    adminId,
    admin_ids: adminIds,
    adminIds,
    members,
    banned_members: bannedMembers,
    bannedMembers,
  };
  if (includeCallerRole) {
    const isAdmin = isRoomAdmin(room, callerUserId, callerSender);
    meta.is_admin = isAdmin;
    meta.isAdmin = isAdmin;
  }
  return meta;
}

function upsertGroupMember(room, userId, sender) {
  const members = parseMembersList(room.members);
  const id = normalizeMemberId(userId || "") || sender;
  const idx = members.findIndex(
    (m) =>
      m.id.toLowerCase() === id.toLowerCase() ||
      (sender && m.name.toLowerCase() === sender.toLowerCase())
  );
  if (idx !== -1) {
    const existing = members[idx];
    if (existing.name !== sender || existing.id !== id) {
      members[idx] = { ...existing, id, name: sender };
      return { changed: true, members };
    }
    return { changed: false, members };
  }
  members.push({ id, name: sender, joined_at: Date.now() });
  return { changed: true, members };
}

async function getOrCreateRoom(codeHash) {
  const existing = await findRoomByHash(codeHash);
  if (existing) return existing;

  const newId = crypto.randomUUID();
  try {
    const inserted = await pool.query(
      `INSERT INTO rooms (id, code_hash)
       VALUES ($1, $2)
       RETURNING ${ROOM_SELECT_COLS}`,
      [newId, codeHash]
    );
    return inserted.rows[0];
  } catch (err) {
    if (err && err.code === "23505") {
      const raced = await findRoomByHash(codeHash);
      if (raced) return raced;
    }
    throw err;
  }
}

async function createOneOnOneRoomStrict(codeHash) {
  const existing = await findRoomByHash(codeHash);
  if (existing) {
    return { conflict: true };
  }

  const newId = crypto.randomUUID();
  try {
    const inserted = await pool.query(
      `INSERT INTO rooms (id, code_hash, is_group)
       VALUES ($1, $2, FALSE)
       RETURNING ${ROOM_SELECT_COLS}`,
      [newId, codeHash]
    );
    return { conflict: false, room: inserted.rows[0] };
  } catch (err) {
    if (err && err.code === "23505") {
      return { conflict: true };
    }
    throw err;
  }
}

async function findRoomByHash(codeHash) {
  const res = await pool.query(
    `SELECT ${ROOM_SELECT_COLS} FROM rooms WHERE LOWER(code_hash) = LOWER($1) LIMIT 1`,
    [codeHash]
  );
  return res.rows[0] || null;
}

// Auto-cleanup empty 1-on-1 rooms (0 messages, created > 48h ago). Never touches group rooms or rooms with messages.
async function cleanupEmptyOneOnOneRooms() {
  try {
    const result = await pool.query(`
      DELETE FROM rooms
      WHERE is_group = FALSE
        AND created_at < NOW() - INTERVAL '48 hours'
        AND NOT EXISTS (
          SELECT 1 FROM messages m WHERE m.room_id = rooms.id
        )
      RETURNING id, code_hash
    `);
    const deletedCount = result.rowCount || 0;
    if (deletedCount > 0) {
      const deletedHashes = [];
      for (const row of result.rows) {
        roomPresence.delete(row.id);
        if (row.code_hash) deletedHashes.push(String(row.code_hash).toLowerCase());
      }
      if (deletedHashes.length > 0) {
        await pool
          .query(`DELETE FROM user_rooms WHERE LOWER(room_code) = ANY($1::text[])`, [deletedHashes])
          .catch(() => {});
      }
      console.log(
        `[cleanup] Deleted ${deletedCount} empty 1-on-1 room(s) older than ${EMPTY_ROOM_MAX_AGE_HOURS}h.`
      );
    }
    return deletedCount;
  } catch (err) {
    console.error("[cleanup] Empty room cleanup failed:", err);
    return 0;
  }
}

// ---------- Feed Profile Auth, Scrypt Hashing, Rate Limiting & Room Linking Helpers ----------
function normalizeFeedHandle(raw) {
  if (typeof raw !== "string") return "";
  const cleaned = raw.trim().replace(/^@+/, "");
  if (!FEED_HANDLE_RE.test(cleaned)) return "";
  return cleaned;
}

function normalizeFeedDisplayName(raw, fallback = "") {
  const s = typeof raw === "string" ? raw.trim() : "";
  if (s && s.length <= 48 && !/[\r\n\0]/.test(s)) return s;
  const fb = typeof fallback === "string" ? fallback.trim() : "";
  if (fb && fb.length <= 48 && !/[\r\n\0]/.test(fb)) return fb;
  return "";
}

function normalizeFeedPin(raw) {
  if (typeof raw !== "string" && typeof raw !== "number") return "";
  const s = String(raw).trim();
  return FEED_PIN_RE.test(s) ? s : "";
}

function normalizeRecoveryPhoneDigits(raw) {
  if (typeof raw !== "string" && typeof raw !== "number") return "";
  const digits = String(raw).replace(/\D/g, "");
  if (digits.length < 7 || digits.length > 15) return "";
  return digits;
}

function scryptHashSecret(secret) {
  return new Promise((resolve, reject) => {
    const salt = crypto.randomBytes(16).toString("hex");
    crypto.scrypt(String(secret), salt, 64, { N: 16384, r: 8, p: 1 }, (err, derived) => {
      if (err) return reject(err);
      resolve(`scrypt$${salt}$${derived.toString("hex")}`);
    });
  });
}

function scryptVerifySecret(secret, storedHash) {
  return new Promise((resolve) => {
    if (typeof storedHash !== "string" || !storedHash.startsWith("scrypt$")) {
      return resolve(false);
    }
    const parts = storedHash.split("$");
    if (parts.length !== 3) return resolve(false);
    const [, salt, expectedHex] = parts;
    if (!salt || !expectedHex) return resolve(false);
    const expectedBuf = Buffer.from(expectedHex, "hex");
    if (expectedBuf.length === 0) return resolve(false);
    crypto.scrypt(
      String(secret),
      salt,
      expectedBuf.length,
      { N: 16384, r: 8, p: 1 },
      (err, derived) => {
        if (err || derived.length !== expectedBuf.length) return resolve(false);
        try {
          resolve(crypto.timingSafeEqual(derived, expectedBuf));
        } catch (_) {
          resolve(false);
        }
      }
    );
  });
}

function hashSessionToken(token) {
  return crypto.createHash("sha256").update(String(token)).digest("hex");
}

function extractAuthTokenFromRequest(req) {
  const authHeader = String(req?.headers?.authorization || "").trim();
  if (/^bearer\s+/i.test(authHeader)) {
    const tok = authHeader.replace(/^bearer\s+/i, "").trim();
    if (tok) return tok;
  }
  const headerTok = String(
    req?.headers?.["x-feed-token"] || req?.headers?.["x-auth-token"] || ""
  ).trim();
  if (headerTok) return headerTok;
  const queryTok = String(req?.query?.token || "").trim();
  if (queryTok) return queryTok;
  return "";
}

function extractAuthTokenFromSocket(socket, payload) {
  const fromPayload = String(payload?.token || payload?.authToken || "").trim();
  if (fromPayload) return fromPayload;
  const fromAuth = String(socket?.handshake?.auth?.token || "").trim();
  if (fromAuth) return fromAuth;
  const authHeader = String(socket?.handshake?.headers?.authorization || "").trim();
  if (/^bearer\s+/i.test(authHeader)) {
    return authHeader.replace(/^bearer\s+/i, "").trim();
  }
  const hdrTok = String(
    socket?.handshake?.headers?.["x-feed-token"] ||
      socket?.handshake?.headers?.["x-auth-token"] ||
      ""
  ).trim();
  return hdrTok;
}

function serializeFeedUser(row) {
  const createdDate = row.created_at instanceof Date ? row.created_at : new Date(row.created_at);
  const createdIso = Number.isNaN(createdDate.getTime())
    ? new Date().toISOString()
    : createdDate.toISOString();
  const createdMs = Number.isNaN(createdDate.getTime()) ? Date.now() : createdDate.getTime();
  return {
    id: row.id,
    handle: row.handle,
    display_name: row.display_name || row.handle,
    displayName: row.display_name || row.handle,
    avatar_url: row.avatar_url || null,
    avatarUrl: row.avatar_url || null,
    has_recovery_phone: Boolean(row.recovery_phone_hash),
    hasRecoveryPhone: Boolean(row.recovery_phone_hash),
    created_at: createdIso,
    createdAt: createdMs,
  };
}

async function createFeedSession(userId) {
  const token = crypto.randomBytes(32).toString("hex");
  const tokenHash = hashSessionToken(token);
  await pool.query(
    `INSERT INTO feed_sessions (token_hash, user_id) VALUES ($1, $2)`,
    [tokenHash, userId]
  );
  return token;
}

async function resolveFeedUserByToken(token) {
  if (!token || typeof token !== "string" || token.length < 16 || token.length > 256) {
    return null;
  }
  const tokenHash = hashSessionToken(token);
  const res = await pool.query(
    `SELECT u.id, u.handle, u.display_name, u.avatar_url, u.recovery_phone_hash, u.created_at, s.last_used_at
     FROM feed_sessions s
     JOIN feed_users u ON u.id = s.user_id
     WHERE s.token_hash = $1
     LIMIT 1`,
    [tokenHash]
  );
  const row = res.rows[0];
  if (!row) return null;

  // Opportunistically refresh last_used_at at most once every 5 minutes
  const lastUsedMs = row.last_used_at ? new Date(row.last_used_at).getTime() : 0;
  if (Date.now() - lastUsedMs > 5 * 60 * 1000) {
    pool
      .query(`UPDATE feed_sessions SET last_used_at = NOW() WHERE token_hash = $1`, [tokenHash])
      .catch(() => {});
  }
  return row;
}

async function resolveFeedAuthUser(req) {
  const token = extractAuthTokenFromRequest(req);
  if (!token) return null;
  try {
    return await resolveFeedUserByToken(token);
  } catch (_) {
    return null;
  }
}

async function requireFeedAuth(req, res, next) {
  try {
    const token = extractAuthTokenFromRequest(req);
    if (!token) {
      return res.status(401).json({
        error: "Authentication required. Please sign in with your @handle.",
      });
    }
    const user = await resolveFeedUserByToken(token);
    if (!user) {
      return res.status(401).json({
        error: "Invalid or expired session token. Please sign in again.",
      });
    }
    req.feedUser = user;
    return next();
  } catch (err) {
    console.error("requireFeedAuth error:", err);
    return res.status(500).json({ error: "Authentication check failed." });
  }
}

// Per-@handle failed-attempt rate limiter for /feed/auth/login and /feed/auth/reset-pin
// Max 5 failed attempts per 15 minutes per @handle -> 429 Too Many Requests
const feedAuthFailures = new Map();

function checkFeedAuthRateLimit(handleLower) {
  const now = Date.now();
  if (feedAuthFailures.size > 2000) {
    for (const [k, stamps] of feedAuthFailures.entries()) {
      const recent = stamps.filter((ts) => now - ts < FEED_AUTH_RATE_WINDOW_MS);
      if (recent.length === 0) feedAuthFailures.delete(k);
      else feedAuthFailures.set(k, recent);
    }
  }
  const existing = feedAuthFailures.get(handleLower) || [];
  const recent = existing.filter((ts) => now - ts < FEED_AUTH_RATE_WINDOW_MS);
  if (recent.length === 0) {
    feedAuthFailures.delete(handleLower);
    return { blocked: false, retryAfterSec: 0 };
  }
  feedAuthFailures.set(handleLower, recent);
  if (recent.length >= FEED_AUTH_MAX_FAILURES) {
    const oldest = recent[0];
    const retryAfterSec = Math.max(1, Math.ceil((FEED_AUTH_RATE_WINDOW_MS - (now - oldest)) / 1000));
    return { blocked: true, retryAfterSec };
  }
  return { blocked: false, retryAfterSec: 0 };
}

function recordFeedAuthFailure(handleLower) {
  if (!handleLower) return;
  const now = Date.now();
  const existing = feedAuthFailures.get(handleLower) || [];
  const recent = existing.filter((ts) => now - ts < FEED_AUTH_RATE_WINDOW_MS);
  recent.push(now);
  feedAuthFailures.set(handleLower, recent);
}

function clearFeedAuthFailures(handleLower) {
  if (!handleLower) return;
  feedAuthFailures.delete(handleLower);
}

// Room linking helpers (user_rooms)
async function linkUserToRoom(userId, roomCode) {
  if (!userId || !roomCode) return { blocked: false };
  const existing = await pool.query(
    `SELECT id, status FROM user_rooms WHERE user_id = $1 AND LOWER(room_code) = LOWER($2) LIMIT 1`,
    [userId, roomCode]
  );
  if (existing.rows.length > 0) {
    const row = existing.rows[0];
    if (row.status === "removed") {
      return { blocked: true, status: "removed" };
    }
    if (row.status !== "active") {
      await pool.query(
        `UPDATE user_rooms SET status = 'active', joined_at = NOW() WHERE id = $1`,
        [row.id]
      );
    }
    return { blocked: false, status: "active" };
  }

  try {
    await pool.query(
      `INSERT INTO user_rooms (id, user_id, room_code, status)
       VALUES ($1, $2, $3, 'active')`,
      [crypto.randomUUID(), userId, roomCode]
    );
    return { blocked: false, status: "active" };
  } catch (err) {
    if (err && err.code === "23505") {
      const raced = await pool.query(
        `SELECT status FROM user_rooms WHERE user_id = $1 AND LOWER(room_code) = LOWER($2) LIMIT 1`,
        [userId, roomCode]
      );
      if (raced.rows[0]?.status === "removed") {
        return { blocked: true, status: "removed" };
      }
      return { blocked: false, status: raced.rows[0]?.status || "active" };
    }
    throw err;
  }
}

async function findFeedUserIdsByMemberIdentity(targetId, targetName) {
  const candidates = new Set();
  const cleanId = normalizeMemberId(targetId || "");
  const cleanName = normalizeSender(targetName || "");
  if (cleanId) candidates.add(cleanId.toLowerCase());
  if (cleanName) candidates.add(cleanName.toLowerCase());
  const strippedId = cleanId.replace(/^@+/, "").toLowerCase();
  const strippedName = cleanName.replace(/^@+/, "").toLowerCase();
  if (strippedId) candidates.add(strippedId);
  if (strippedName) candidates.add(strippedName);
  if (candidates.size === 0) return [];

  const vals = [...candidates];
  const { rows } = await pool.query(
    `SELECT id FROM feed_users
     WHERE LOWER(id::text) = ANY($1::text[])
        OR LOWER(handle) = ANY($1::text[])
        OR LOWER(display_name) = ANY($1::text[])`,
    [vals]
  );
  return rows.map((r) => r.id);
}

async function setUserRoomsStatusForMember(roomCode, targetId, targetName, nextStatus) {
  if (!roomCode) return;
  try {
    const userIds = await findFeedUserIdsByMemberIdentity(targetId, targetName);
    for (const uid of userIds) {
      const existing = await pool.query(
        `SELECT id, status FROM user_rooms WHERE user_id = $1 AND LOWER(room_code) = LOWER($2) LIMIT 1`,
        [uid, roomCode]
      );
      if (existing.rows.length > 0) {
        // Never allow voluntary 'left' to overwrite an admin 'removed' ban
        if (nextStatus === "left" && existing.rows[0].status === "removed") {
          continue;
        }
        await pool.query(
          `UPDATE user_rooms SET status = $2 WHERE id = $1`,
          [existing.rows[0].id, nextStatus]
        );
      } else if (nextStatus === "removed") {
        // Record removal even if the member had not previously linked via REST
        await pool
          .query(
            `INSERT INTO user_rooms (id, user_id, room_code, status)
             VALUES ($1, $2, $3, 'removed')`,
            [crypto.randomUUID(), uid, roomCode]
          )
          .catch(() => {});
      }
    }
  } catch (err) {
    console.error("setUserRoomsStatusForMember error:", err);
  }
}

async function findRoomById(roomId) {
  if (!UUID_RE.test(roomId || "")) return null;
  const res = await pool.query(
    `SELECT ${ROOM_SELECT_COLS} FROM rooms WHERE id = $1`,
    [roomId]
  );
  return res.rows[0] || null;
}

function serializeMessage(row) {
  return {
    id: row.id,
    room_id: row.room_id,
    sender: row.sender,
    type: row.type || "text",
    ciphertext: row.ciphertext || "",
    iv: row.iv || "",
    media_key: row.media_key || null,
    mime_type: row.mime_type || null,
    duration: typeof row.duration === "number" ? row.duration : 0,
    game: row.game || "",
    game_state: row.game_state || null,
    reactions: row.reactions && typeof row.reactions === "object" ? row.reactions : {},
    ts: row.created_at ? new Date(row.created_at).getTime() : Date.now(),
    edited: Boolean(row.edited_at),
    edited_at: row.edited_at ? new Date(row.edited_at).getTime() : null,
    seen_at: row.seen_at ? new Date(row.seen_at).getTime() : null,
  };
}

function serializeNote(row) {
  return {
    id: row.id,
    ciphertext: row.ciphertext,
    iv: row.iv,
    done: Boolean(row.done),
    by: row.by_sender,
    created_at: row.created_at ? new Date(row.created_at).getTime() : Date.now(),
  };
}

function serializeSticker(row) {
  return {
    id: row.id,
    media_key: row.media_key,
    iv: row.iv,
    mime_type: row.mime_type,
    label: row.label || "sticker",
    created_at: row.created_at ? new Date(row.created_at).getTime() : Date.now(),
  };
}

// ---------- In-Memory Room Presence Tracking (Multi-Member, Per-Room Isolated) ----------
// Map<roomId, Map<socketId, { sender: string, memberName: string }>>
const roomPresence = new Map();

function getPresenceSnapshot(roomId) {
  const map = roomPresence.get(roomId);
  // Keep me/him keys present for 100% backward compatibility with Room 1 clients,
  // while dynamically tracking any number of connected members in every room.
  const online = { me: false, him: false };
  const activeMemberNames = new Set();
  if (map) {
    for (const entry of map.values()) {
      if (entry && entry.sender) {
        online[entry.sender] = true;
        activeMemberNames.add(entry.memberName || entry.sender);
      }
    }
  }
  const onlineMembers = Array.from(activeMemberNames);
  return {
    online,
    online_members: onlineMembers,
    online_count: onlineMembers.length,
  };
}

function getOnlineSenders(roomId) {
  return getPresenceSnapshot(roomId).online;
}

function addSocketPresence(roomId, socketId, sender, memberName = sender, userId = sender) {
  let map = roomPresence.get(roomId);
  if (!map) {
    map = new Map();
    roomPresence.set(roomId, map);
  }
  map.set(socketId, {
    sender,
    memberName: normalizeSender(memberName) || sender,
    userId: normalizeMemberId(userId) || sender,
  });
}

function removeSocketPresence(roomId, socketId) {
  const map = roomPresence.get(roomId);
  if (!map) return;
  map.delete(socketId);
  if (map.size === 0) {
    roomPresence.delete(roomId);
  }
}

// ---------- Express + HTTP + Socket.IO ----------
const app = express();
const server = http.createServer(app);
const io = new SocketIOServer(server, {
  maxHttpBufferSize: 1e6,
});

app.disable("x-powered-by");

// Security & privacy headers
app.use((req, res, next) => {
  res.setHeader("Referrer-Policy", "no-referrer");
  if (req.path.startsWith("/api/") || req.path === "/feed" || req.path.startsWith("/feed/")) {
    res.setHeader("Cache-Control", "no-store");
  }
  next();
});

// Raw binary upload route MUST come before JSON body parser
app.post(
  "/api/media/upload",
  express.raw({ type: "application/octet-stream", limit: "25mb" }),
  async (req, res) => {
    try {
      if (!r2Client) {
        return res
          .status(503)
          .json({ error: "Cloudflare R2 storage is not configured." });
      }
      const codeHash = extractRoomKey(null, req.headers);
      if (!isValidHash(codeHash)) {
        return res.status(400).json({ error: "Invalid room hash." });
      }
      if (!Buffer.isBuffer(req.body) || req.body.length === 0) {
        return res.status(400).json({ error: "Empty encrypted media payload." });
      }

      const room = await getOrCreateRoom(codeHash);

      const usage = await getR2StorageUsage();
      if (
        usage.used_bytes >= R2_MAX_STORAGE_BYTES ||
        usage.used_bytes + req.body.length > R2_MAX_STORAGE_BYTES
      ) {
        return res.status(429).json({
          error: "Storage full",
          code: "STORAGE_FULL",
          ...usage,
        });
      }

      const mediaKey = buildMediaKey(room.id, req.headers["x-media-type"]);

      await r2Client.send(
        new PutObjectCommand({
          Bucket: r2Bucket,
          Key: mediaKey,
          Body: req.body,
          ContentType: "application/octet-stream",
        })
      );
      recordR2UploadBytes(req.body.length);

      return res.json({ media_key: mediaKey });
    } catch (err) {
      console.error("R2 upload error:", err);
      return res.status(500).json({ error: "Media upload failed." });
    }
  }
);

const MEDIA_CACHE_CONTROL = "private, max-age=31536000, immutable";

function parseByteRange(rangeHeader) {
  if (!rangeHeader || typeof rangeHeader !== "string") return null;
  const trimmed = rangeHeader.trim();
  const match = trimmed.match(/^bytes=(\d*)-(\d*)$/i);
  if (!match) return { invalid: true };
  const [, startStr, endStr] = match;
  if (startStr === "" && endStr === "") return { invalid: true };
  if (startStr !== "" && endStr !== "" && Number(startStr) > Number(endStr)) {
    return { invalid: true };
  }
  return { invalid: false, header: `bytes=${startStr}-${endStr}` };
}

async function authorizeMediaRequest(req, res) {
  if (!r2Client) {
    res.status(503).json({ error: "Cloudflare R2 storage is not configured." });
    return null;
  }

  let rawKey = "";
  try {
    rawKey = decodeURIComponent(req.params[0] || "");
  } catch (_) {
    res.status(400).json({ error: "Invalid media key." });
    return null;
  }
  if (!MEDIA_KEY_RE.test(rawKey)) {
    res.status(400).json({ error: "Invalid media key." });
    return null;
  }

  // Verify caller possesses the matching room hash / roomId
  const codeHash = extractRoomKey(null, req.headers);
  if (!isValidHash(codeHash)) {
    res.status(403).json({ error: "Missing room authorization." });
    return null;
  }
  const room = await findRoomByHash(codeHash);
  if (!room || !mediaKeyBelongsToRoom(rawKey, room.id)) {
    res.status(403).json({ error: "Forbidden." });
    return null;
  }

  return rawKey;
}

// Metadata probe for encrypted media (supports Accept-Ranges & Content-Length)
app.head("/api/media/*", async (req, res) => {
  try {
    const rawKey = await authorizeMediaRequest(req, res);
    if (!rawKey) return;

    const meta = await r2Client.send(
      new HeadObjectCommand({
        Bucket: r2Bucket,
        Key: rawKey,
      })
    );

    res.setHeader("Accept-Ranges", "bytes");
    res.setHeader("Content-Type", meta.ContentType || "application/octet-stream");
    res.setHeader("Cache-Control", MEDIA_CACHE_CONTROL);
    if (typeof meta.ContentLength === "number") {
      res.setHeader("Content-Length", String(meta.ContentLength));
    }
    if (meta.ETag) {
      res.setHeader("ETag", meta.ETag);
    }
    return res.status(200).end();
  } catch (err) {
    if (err && (err.name === "NotFound" || err.name === "NoSuchKey" || err.$metadata?.httpStatusCode === 404)) {
      return res.status(404).end();
    }
    console.error("R2 head error:", err);
    return res.status(500).end();
  }
});

// Stream encrypted binary blob back from R2 with HTTP Range (206 Partial Content) support
app.get("/api/media/*", async (req, res) => {
  try {
    const rawKey = await authorizeMediaRequest(req, res);
    if (!rawKey) return;

    const parsedRange = parseByteRange(req.headers.range);
    if (parsedRange && parsedRange.invalid) {
      res.setHeader("Accept-Ranges", "bytes");
      return res.status(416).end();
    }

    const getParams = {
      Bucket: r2Bucket,
      Key: rawKey,
    };
    if (parsedRange && parsedRange.header) {
      getParams.Range = parsedRange.header;
    }

    const obj = await r2Client.send(new GetObjectCommand(getParams));

    const isPartial = Boolean(parsedRange && obj.ContentRange);
    res.status(isPartial ? 206 : 200);
    res.setHeader("Accept-Ranges", "bytes");
    res.setHeader("Content-Type", obj.ContentType || "application/octet-stream");
    res.setHeader("Cache-Control", MEDIA_CACHE_CONTROL);
    if (isPartial) {
      res.setHeader("Content-Range", obj.ContentRange);
    }
    if (typeof obj.ContentLength === "number") {
      res.setHeader("Content-Length", String(obj.ContentLength));
    }
    if (obj.ETag) {
      res.setHeader("ETag", obj.ETag);
    }

    if (obj.Body && typeof obj.Body.pipe === "function") {
      req.on("close", () => {
        if (!res.writableEnded && typeof obj.Body.destroy === "function") {
          obj.Body.destroy();
        }
      });
      obj.Body.on("error", () => {
        if (!res.headersSent) res.status(500).end();
        else res.end();
      });
      obj.Body.pipe(res);
    } else if (obj.Body && typeof obj.Body.transformToByteArray === "function") {
      const bytes = await obj.Body.transformToByteArray();
      res.end(Buffer.from(bytes));
    } else {
      res.status(404).end();
    }
  } catch (err) {
    if (err && (err.name === "InvalidRange" || err.$metadata?.httpStatusCode === 416)) {
      res.setHeader("Accept-Ranges", "bytes");
      return res.status(416).end();
    }
    if (err && (err.name === "NoSuchKey" || err.$metadata?.httpStatusCode === 404)) {
      return res.status(404).json({ error: "Media not found." });
    }
    console.error("R2 fetch error:", err);
    return res.status(500).json({ error: "Media fetch failed." });
  }
});

app.use(express.json({ limit: "2mb" }));

// Health check
app.get("/api/health", (_req, res) => {
  res.json({ ok: true, r2: hasR2 });
});

// Cloud storage usage readout for authenticated room clients
app.get("/api/storage/usage", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.query, req.headers);
    if (!isValidHash(codeHash)) {
      return res.status(403).json({ error: "Missing room authorization." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room) {
      return res.status(403).json({ error: "Forbidden." });
    }
    const usage = await getR2StorageUsage(req.query?.refresh === "1");
    return res.json(usage);
  } catch (err) {
    console.error("GET /api/storage/usage error:", err);
    return res.status(500).json({ error: "Unable to read storage usage." });
  }
});

// Issue a short-lived presigned Cloudflare R2 PUT URL for direct device-to-R2 streaming uploads
app.post("/api/media/presign", async (req, res) => {
  try {
    if (!r2Client || !hasR2) {
      return res
        .status(503)
        .json({ error: "Cloudflare R2 storage is not configured." });
    }
    const codeHash = extractRoomKey(req.body, req.headers);
    if (!isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid room hash." });
    }
    const rawSize = Number(req.body?.size ?? req.body?.bytes ?? 0);
    if (Number.isFinite(rawSize) && rawSize > MAX_PRESIGN_BYTES) {
      return res.status(413).json({ error: "File exceeds maximum upload size (150 MB)." });
    }
    const incomingBytes =
      Number.isFinite(rawSize) && rawSize > 0 ? Math.round(rawSize) : 0;

    const usage = await getR2StorageUsage();
    if (
      usage.used_bytes >= R2_MAX_STORAGE_BYTES ||
      usage.used_bytes + incomingBytes > R2_MAX_STORAGE_BYTES
    ) {
      return res.status(429).json({
        error: "Storage full",
        code: "STORAGE_FULL",
        ...usage,
      });
    }

    const room = await getOrCreateRoom(codeHash);
    const mediaType =
      req.body?.mediaType ||
      req.body?.media_type ||
      req.body?.type ||
      req.headers["x-media-type"] ||
      "";
    const mediaKey = buildMediaKey(room.id, mediaType);
    const expiresIn = 600;
    const uploadUrl = createR2PresignedPutUrl(mediaKey, expiresIn);
    if (incomingBytes > 0) {
      recordR2UploadBytes(incomingBytes);
    }

    return res.json({
      media_key: mediaKey,
      upload_url: uploadUrl,
      expires_in: expiresIn,
    });
  } catch (err) {
    console.error("R2 presign error:", err);
    return res.status(500).json({ error: "Failed to generate upload URL." });
  }
});

// Explicitly create a new 1-on-1 room (rejects duplicate secret codes with 409 Conflict)
app.post("/api/rooms/create", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    if (!isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid secret code hash." });
    }

    const callerUserId = normalizeMemberId(
      req.body?.userId || req.body?.memberId || req.headers["x-user-id"] || ""
    );
    const callerSender = normalizeSender(req.body?.sender || req.body?.memberName || "");

    const created = await createOneOnOneRoomStrict(codeHash);
    if (created.conflict) {
      return res.status(409).json({
        error: DUPLICATE_ROOM_CODE_ERROR,
        code: "ROOM_EXISTS",
      });
    }

    const room = created.room;
    const authUser = await resolveFeedAuthUser(req);
    if (authUser) {
      await linkUserToRoom(authUser.id, room.code_hash).catch(() => {});
    }
    const presence = getPresenceSnapshot(room.id);
    return res.status(201).json({
      ok: true,
      room: {
        id: room.id,
        code_hash: room.code_hash,
        codeHash: room.code_hash,
        receipts: room.receipts || {},
        moods: room.moods || {},
        nicknames: room.nicknames || {},
        last_seen: room.last_seen || {},
        online: presence.online,
        online_members: presence.online_members,
        online_count: presence.online_count,
        ...serializeGroupMeta(room, callerUserId || authUser?.id || "", callerSender || authUser?.handle || ""),
      },
    });
  } catch (err) {
    console.error("POST /api/rooms/create error:", err);
    return res.status(500).json({ error: "Unable to create room." });
  }
});

// Return authenticated user's active linked rooms so logging in on a new device restores their room list
app.get("/api/rooms/mine", requireFeedAuth, async (req, res) => {
  try {
    const user = req.feedUser;
    const { rows } = await pool.query(
      `SELECT ur.room_code, ur.status, ur.joined_at,
              r.id AS room_id, r.code_hash, r.is_group, r.group_name,
              r.creator_id, r.admin_id, r.admin_ids, r.members, r.banned_members, r.last_seen, r.created_at
       FROM user_rooms ur
       JOIN rooms r ON LOWER(r.code_hash) = LOWER(ur.room_code)
       WHERE ur.user_id = $1
         AND ur.status = 'active'
         AND NOT EXISTS (
           SELECT 1 FROM user_blocks ub
           WHERE ub.user_id = $1
             AND (
               LOWER(ub.target_id) = LOWER(r.code_hash)
               OR LOWER(ub.target_id) = LOWER(ur.room_code)
               OR (ub.room_code <> '' AND (LOWER(ub.room_code) = LOWER(r.code_hash) OR LOWER(ub.room_code) = LOWER(ur.room_code)))
             )
         )
       ORDER BY ur.joined_at DESC`,
      [user.id]
    );

    const rooms = [];
    for (const row of rows) {
      const roomObj = {
        id: row.room_id,
        code_hash: row.code_hash,
        is_group: row.is_group,
        group_name: row.group_name,
        creator_id: row.creator_id,
        admin_id: row.admin_id,
        admin_ids: row.admin_ids,
        members: row.members,
        banned_members: row.banned_members,
        last_seen: row.last_seen,
      };
      if (
        roomObj.is_group &&
        (isMemberBanned(roomObj, user.id, user.handle) ||
          isMemberBanned(roomObj, user.id, user.display_name))
      ) {
        continue;
      }
      const presence = getPresenceSnapshot(roomObj.id);
      const joinedDate = row.joined_at instanceof Date ? row.joined_at : new Date(row.joined_at);
      rooms.push({
        id: roomObj.id,
        room_code: row.room_code,
        roomCode: row.room_code,
        code_hash: roomObj.code_hash,
        codeHash: roomObj.code_hash,
        status: row.status,
        joined_at: Number.isNaN(joinedDate.getTime()) ? null : joinedDate.toISOString(),
        joinedAt: Number.isNaN(joinedDate.getTime()) ? 0 : joinedDate.getTime(),
        online: presence.online,
        online_members: presence.online_members,
        online_count: presence.online_count,
        ...serializeGroupMeta(roomObj, user.id, user.handle),
      });
    }

    return res.json({ ok: true, rooms });
  } catch (err) {
    console.error("GET /api/rooms/mine error:", err);
    return res.status(500).json({ error: "Unable to load your rooms." });
  }
});

// Mark a room as 'left' for the authenticated user only (allows rejoining later via secret code if room still exists)
app.post("/api/rooms/leave", requireFeedAuth, async (req, res) => {
  try {
    const user = req.feedUser;
    const roomCode = normalizeRoomKey(
      req.body?.room_code ||
        req.body?.roomCode ||
        req.body?.codeHash ||
        req.body?.roomId ||
        req.headers["x-room-hash"] ||
        req.headers["x-room-id"] ||
        ""
    );
    if (!isValidHash(roomCode)) {
      return res.status(400).json({ error: "Invalid room_code." });
    }

    const existingLink = await pool.query(
      `SELECT id, status FROM user_rooms WHERE user_id = $1 AND LOWER(room_code) = LOWER($2) LIMIT 1`,
      [user.id, roomCode]
    );
    if (existingLink.rows.length > 0 && existingLink.rows[0].status === "removed") {
      return res.status(403).json({
        error: "You have been removed from this room by the admin.",
        code: "BANNED",
      });
    }

    if (existingLink.rows.length > 0) {
      await pool.query(
        `UPDATE user_rooms SET status = 'left' WHERE id = $1`,
        [existingLink.rows[0].id]
      );
    } else {
      await pool
        .query(
          `INSERT INTO user_rooms (id, user_id, room_code, status)
           VALUES ($1, $2, $3, 'left')`,
          [crypto.randomUUID(), user.id, roomCode]
        )
        .catch(() => {});
    }

    // If this room is a group, also remove the user from its active members cleanly
    const room = await findRoomByHash(roomCode);
    if (room && room.is_group) {
      await executeLeaveGroup(room, user.id, user.display_name || user.handle, null).catch(() => {});
    }

    return res.json({
      ok: true,
      room_code: roomCode,
      roomCode,
      status: "left",
    });
  } catch (err) {
    console.error("POST /api/rooms/leave error:", err);
    return res.status(500).json({ error: "Unable to leave room." });
  }
});

// Open / hydrate a room (supports codeHash or roomId; rejects banned users or deleted groups)
app.post("/api/rooms/open", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    if (!isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid secret code hash." });
    }

    const createOnly = Boolean(
      req.body?.createOnly ||
        req.body?.create_only ||
        String(req.body?.mode || "").trim().toLowerCase() === "create"
    );
    const requireExisting = Boolean(req.body?.isGroup || req.body?.requireExisting);
    const callerUserId = normalizeMemberId(
      req.body?.userId || req.body?.memberId || req.headers["x-user-id"] || ""
    );
    const callerSender = normalizeSender(req.body?.sender || req.body?.memberName || "");

    let room;
    if (createOnly) {
      const created = await createOneOnOneRoomStrict(codeHash);
      if (created.conflict) {
        return res.status(409).json({
          error: DUPLICATE_ROOM_CODE_ERROR,
          code: "ROOM_EXISTS",
        });
      }
      room = created.room;
    } else {
      room = requireExisting
        ? await findRoomByHash(codeHash)
        : await getOrCreateRoom(codeHash);
    }

    if (!room) {
      return res.status(404).json({
        error: "Group does not exist or has been deleted.",
        code: "GROUP_NOT_FOUND",
      });
    }

    if (room.is_group && isMemberBanned(room, callerUserId, callerSender)) {
      return res.status(403).json({
        error: "You have been removed from this group.",
        code: "BANNED",
      });
    }

    // Auto-link room in user_rooms when caller is authenticated with a Feed profile token
    const authUser = await resolveFeedAuthUser(req);
    if (authUser) {
      if (
        room.is_group &&
        (isMemberBanned(room, authUser.id, authUser.handle) ||
          isMemberBanned(room, authUser.id, authUser.display_name))
      ) {
        return res.status(403).json({
          error: "You have been removed from this group.",
          code: "BANNED",
        });
      }
      const link = await linkUserToRoom(authUser.id, room.code_hash);
      if (link.blocked) {
        return res.status(403).json({
          error: "You have been removed from this group.",
          code: "BANNED",
        });
      }
    }

    const [msgRes, noteRes, stickerRes] = await Promise.all([
      pool.query(
        `SELECT * FROM messages WHERE room_id = $1 ORDER BY created_at ASC`,
        [room.id]
      ),
      pool.query(
        `SELECT * FROM notes WHERE room_id = $1 ORDER BY created_at DESC`,
        [room.id]
      ),
      pool.query(
        `SELECT * FROM stickers WHERE room_id = $1 ORDER BY created_at DESC`,
        [room.id]
      ),
    ]);

    const presence = getPresenceSnapshot(room.id);
    return res.json({
      room: {
        id: room.id,
        receipts: room.receipts || {},
        moods: room.moods || {},
        nicknames: room.nicknames || {},
        last_seen: room.last_seen || {},
        online: presence.online,
        online_members: presence.online_members,
        online_count: presence.online_count,
        ...serializeGroupMeta(room, callerUserId, callerSender),
      },
      messages: msgRes.rows.map(serializeMessage),
      notes: noteRes.rows.map(serializeNote),
      stickers: stickerRes.rows.map(serializeSticker),
    });
  } catch (err) {
    console.error("POST /api/rooms/open error:", err);
    return res.status(500).json({ error: "Unable to open room." });
  }
});

// Create a new Group Room with creator/admin permissions (never touches existing rooms)
app.post("/api/groups/create", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const groupName = normalizeGroupName(req.body?.groupName || req.body?.group_name || "");
    const rawCreatorId =
      req.body?.adminId ||
      req.body?.admin_id ||
      req.body?.creatorId ||
      req.body?.creator_id ||
      req.body?.userId ||
      req.headers["x-user-id"] ||
      req.body?.sender ||
      "";
    const creatorId = normalizeMemberId(rawCreatorId);
    const creatorName = normalizeSender(req.body?.sender || req.body?.creatorName || req.body?.memberName || creatorId);

    if (!isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid group secret code hash." });
    }
    if (!groupName) {
      return res.status(400).json({ error: "Group name is required." });
    }
    if (!creatorId || !creatorName) {
      return res.status(400).json({ error: "Creator identity is required." });
    }

    const existing = await findRoomByHash(codeHash);
    if (existing) {
      return res.status(409).json({
        error: DUPLICATE_ROOM_CODE_ERROR,
        code: "ROOM_EXISTS",
      });
    }

    const newId = crypto.randomUUID();
    const initialMembers = [{ id: creatorId, name: creatorName, joined_at: Date.now() }];
    let inserted;
    try {
      inserted = await pool.query(
        `INSERT INTO rooms (id, code_hash, is_group, group_name, creator_id, admin_id, members, banned_members)
         VALUES ($1, $2, TRUE, $3, $4, $4, $5, '[]'::jsonb)
         RETURNING ${ROOM_SELECT_COLS}`,
        [newId, codeHash, groupName, creatorId, JSON.stringify(initialMembers)]
      );
    } catch (insertErr) {
      if (insertErr && insertErr.code === "23505") {
        return res.status(409).json({
          error: DUPLICATE_ROOM_CODE_ERROR,
          code: "ROOM_EXISTS",
        });
      }
      throw insertErr;
    }
    const room = inserted.rows[0];
    const authUser = await resolveFeedAuthUser(req);
    if (authUser) {
      await linkUserToRoom(authUser.id, room.code_hash).catch(() => {});
    }
    return res.status(201).json({
      ok: true,
      room: {
        id: room.id,
        ...serializeGroupMeta(room, creatorId, creatorName),
      },
    });
  } catch (err) {
    console.error("POST /api/groups/create error:", err);
    return res.status(500).json({ error: "Unable to create group." });
  }
});

// Batch metadata & admin-role lookup strictly for codeHashes already known to the client
app.post("/api/rooms/list", async (req, res) => {
  try {
    const rawList = Array.isArray(req.body?.codeHashes)
      ? req.body.codeHashes
      : Array.isArray(req.body?.roomIds)
        ? req.body.roomIds
        : [];
    const uniqueHashes = [...new Set(
      rawList
        .map((v) => String(v || "").trim().toLowerCase())
        .filter((h) => isValidHash(h))
    )].slice(0, 50);

    const callerUserId = normalizeMemberId(
      req.body?.userId || req.body?.adminId || req.body?.memberId || req.headers["x-user-id"] || ""
    );
    const callerSender = normalizeSender(req.body?.sender || req.body?.memberName || "");

    if (uniqueHashes.length === 0) {
      return res.json({ ok: true, rooms: [] });
    }

    const { rows } = await pool.query(
      `SELECT ${ROOM_SELECT_COLS} FROM rooms WHERE LOWER(code_hash) = ANY($1::text[])`,
      [uniqueHashes]
    );

    const rooms = [];
    for (const room of rows) {
      if (room.is_group && isMemberBanned(room, callerUserId, callerSender)) {
        continue;
      }
      const presence = getPresenceSnapshot(room.id);
      rooms.push({
        id: room.id,
        code_hash: room.code_hash,
        codeHash: room.code_hash,
        online: presence.online,
        online_members: presence.online_members,
        online_count: presence.online_count,
        ...serializeGroupMeta(room, callerUserId, callerSender),
      });
    }

    return res.json({ ok: true, rooms });
  } catch (err) {
    console.error("POST /api/rooms/list error:", err);
    return res.status(500).json({ error: "Unable to list rooms." });
  }
});

// Group room metadata & admin status lookup (lightweight, no message history)
app.post("/api/groups/info", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const callerUserId = normalizeMemberId(
      req.body?.userId || req.body?.adminId || req.body?.memberId || req.headers["x-user-id"] || ""
    );
    const callerSender = normalizeSender(req.body?.sender || req.body?.memberName || "");
    if (!isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid room hash." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room || !room.is_group) {
      return res.status(404).json({ error: "Group not found." });
    }
    if (isMemberBanned(room, callerUserId, callerSender)) {
      return res.status(403).json({ error: "You have been removed from this group.", code: "BANNED" });
    }
    const presence = getPresenceSnapshot(room.id);
    return res.json({
      ok: true,
      room: {
        id: room.id,
        online: presence.online,
        online_members: presence.online_members,
        online_count: presence.online_count,
        ...serializeGroupMeta(room, callerUserId, callerSender),
      },
    });
  } catch (err) {
    console.error("POST /api/groups/info error:", err);
    return res.status(500).json({ error: "Unable to fetch group info." });
  }
});

// Admin-only: Add a member to a group (supports @handle lookup + user_rooms auto-link)
app.post("/api/groups/add-member", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const callerAdminId = normalizeMemberId(
      req.body?.adminId ||
        req.body?.admin_id ||
        req.body?.creatorId ||
        req.body?.creator_id ||
        req.body?.userId ||
        req.headers["x-user-id"] ||
        ""
    );
    const callerSender = normalizeSender(req.body?.sender || "");
    const rawTargetHandle = String(req.body?.target_handle || req.body?.targetHandle || req.body?.handle || "").trim();
    const targetId = normalizeMemberId(req.body?.targetId || req.body?.targetUserId || req.body?.memberId || "");
    const targetName = normalizeSender(req.body?.targetName || req.body?.memberName || req.body?.name || "");

    if (!isValidHash(codeHash) || (!callerAdminId && !callerSender) || (!rawTargetHandle && !targetId && !targetName)) {
      return res.status(400).json({ error: "Invalid add member request." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room || !room.is_group) {
      return res.status(404).json({ error: "Group not found." });
    }

    const result = await executeAddGroupMember(room, callerAdminId, callerSender, targetId, targetName, rawTargetHandle);
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.json({ ok: true, ...result.meta });
  } catch (err) {
    console.error("POST /api/groups/add-member error:", err);
    return res.status(500).json({ error: "Unable to add member." });
  }
});

// Admin-only: Promote a group member to co-admin
app.post("/api/groups/promote-admin", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const callerAdminId = normalizeMemberId(
      req.body?.adminId ||
        req.body?.admin_id ||
        req.body?.creatorId ||
        req.body?.creator_id ||
        req.body?.userId ||
        req.headers["x-user-id"] ||
        ""
    );
    const callerSender = normalizeSender(req.body?.sender || "");
    const targetId = normalizeMemberId(req.body?.targetId || req.body?.targetUserId || req.body?.memberId || "");
    const targetName = normalizeSender(req.body?.targetName || req.body?.memberName || req.body?.name || "");

    if (!isValidHash(codeHash) || (!callerAdminId && !callerSender) || (!targetId && !targetName)) {
      return res.status(400).json({ error: "Invalid promote admin request." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room || !room.is_group) {
      return res.status(404).json({ error: "Group not found." });
    }

    const result = await executeSetGroupAdminRole(room, callerAdminId, callerSender, targetId, targetName, true);
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.json({ ok: true, ...result.meta });
  } catch (err) {
    console.error("POST /api/groups/promote-admin error:", err);
    return res.status(500).json({ error: "Unable to promote admin." });
  }
});

// Admin-only: Demote a co-admin back to regular member (cannot demote primary creator/admin_id)
app.post("/api/groups/demote-admin", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const callerAdminId = normalizeMemberId(
      req.body?.adminId ||
        req.body?.admin_id ||
        req.body?.creatorId ||
        req.body?.creator_id ||
        req.body?.userId ||
        req.headers["x-user-id"] ||
        ""
    );
    const callerSender = normalizeSender(req.body?.sender || "");
    const targetId = normalizeMemberId(req.body?.targetId || req.body?.targetUserId || req.body?.memberId || "");
    const targetName = normalizeSender(req.body?.targetName || req.body?.memberName || req.body?.name || "");

    if (!isValidHash(codeHash) || (!callerAdminId && !callerSender) || (!targetId && !targetName)) {
      return res.status(400).json({ error: "Invalid demote admin request." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room || !room.is_group) {
      return res.status(404).json({ error: "Group not found." });
    }

    const result = await executeSetGroupAdminRole(room, callerAdminId, callerSender, targetId, targetName, false);
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.json({ ok: true, ...result.meta });
  } catch (err) {
    console.error("POST /api/groups/demote-admin error:", err);
    return res.status(500).json({ error: "Unable to demote admin." });
  }
});

// ---------- Report & Block Endpoints (requireFeedAuth) ----------
app.post("/api/reports", requireFeedAuth, async (req, res) => {
  try {
    const reporterId = req.feedUser.id;
    const rawType = String(req.body?.target_type || req.body?.targetType || "room").trim().toLowerCase();
    const targetType = ["room", "group", "user"].includes(rawType) ? rawType : "room";
    const targetId = String(req.body?.target_id || req.body?.targetId || "").trim().slice(0, 128);
    const targetLabel = String(req.body?.target_label || req.body?.targetLabel || "").trim().slice(0, 120);
    const reason = String(req.body?.reason || "").trim().slice(0, 500);

    if (!targetId) {
      return res.status(400).json({ error: "target_id is required." });
    }

    const id = crypto.randomUUID();
    const inserted = await pool.query(
      `INSERT INTO user_reports (id, reporter_id, target_type, target_id, target_label, reason)
       VALUES ($1, $2, $3, $4, $5, $6)
       RETURNING id, reporter_id, target_type, target_id, target_label, reason, created_at`,
      [id, reporterId, targetType, targetId, targetLabel, reason]
    );
    return res.status(201).json({ ok: true, report: inserted.rows[0] });
  } catch (err) {
    console.error("POST /api/reports error:", err);
    return res.status(500).json({ error: "Unable to submit report." });
  }
});

app.get("/api/blocks", requireFeedAuth, async (req, res) => {
  try {
    const userId = req.feedUser.id;
    const { rows } = await pool.query(
      `SELECT id, target_id, target_label, room_code, created_at
       FROM user_blocks
       WHERE user_id = $1
       ORDER BY created_at DESC`,
      [userId]
    );
    const blocks = rows.map((row) => {
      const createdDate = row.created_at instanceof Date ? row.created_at : new Date(row.created_at);
      return {
        id: row.id,
        target_id: row.target_id,
        targetId: row.target_id,
        target_label: row.target_label,
        targetLabel: row.target_label,
        room_code: row.room_code,
        roomCode: row.room_code,
        created_at: Number.isNaN(createdDate.getTime()) ? null : createdDate.toISOString(),
        createdAt: Number.isNaN(createdDate.getTime()) ? 0 : createdDate.getTime(),
      };
    });
    return res.json({ ok: true, blocks });
  } catch (err) {
    console.error("GET /api/blocks error:", err);
    return res.status(500).json({ error: "Unable to load blocked users." });
  }
});

app.post("/api/blocks", requireFeedAuth, async (req, res) => {
  try {
    const userId = req.feedUser.id;
    const targetId = String(req.body?.target_id || req.body?.targetId || "").trim().slice(0, 128);
    const targetLabel = String(req.body?.target_label || req.body?.targetLabel || targetId).trim().slice(0, 120);
    const roomCode = String(req.body?.room_code || req.body?.roomCode || "").trim().slice(0, 128);

    if (!targetId) {
      return res.status(400).json({ error: "target_id is required." });
    }

    const id = crypto.randomUUID();
    const inserted = await pool.query(
      `INSERT INTO user_blocks (id, user_id, target_id, target_label, room_code)
       VALUES ($1, $2, $3, $4, $5)
       ON CONFLICT (user_id, LOWER(target_id))
       DO UPDATE SET target_label = EXCLUDED.target_label, room_code = COALESCE(NULLIF(EXCLUDED.room_code, ''), user_blocks.room_code)
       RETURNING id, target_id, target_label, room_code, created_at`,
      [id, userId, targetId, targetLabel, roomCode]
    );

    if (roomCode) {
      await pool.query(
        `UPDATE user_rooms SET status = 'left' WHERE user_id = $1 AND LOWER(room_code) = LOWER($2)`,
        [userId, roomCode]
      );
    }

    const row = inserted.rows[0];
    return res.status(201).json({
      ok: true,
      block: {
        id: row.id,
        target_id: row.target_id,
        targetId: row.target_id,
        target_label: row.target_label,
        targetLabel: row.target_label,
        room_code: row.room_code,
        roomCode: row.room_code,
        created_at: row.created_at,
      },
    });
  } catch (err) {
    console.error("POST /api/blocks error:", err);
    return res.status(500).json({ error: "Unable to block target." });
  }
});

app.delete("/api/blocks/:targetId", requireFeedAuth, async (req, res) => {
  try {
    const userId = req.feedUser.id;
    const targetId = String(req.params.targetId || "").trim();
    if (!targetId) {
      return res.status(400).json({ error: "targetId is required." });
    }
    await pool.query(
      `DELETE FROM user_blocks
       WHERE user_id = $1
         AND (LOWER(target_id) = LOWER($2) OR (room_code <> '' AND LOWER(room_code) = LOWER($2)))`,
      [userId, targetId]
    );
    return res.json({ ok: true });
  } catch (err) {
    console.error("DELETE /api/blocks/:targetId error:", err);
    return res.status(500).json({ error: "Unable to unblock target." });
  }
});

// Admin-only: Remove & ban a member from a group (REST endpoint mirroring Socket.IO remove_member)
app.post("/api/groups/remove-member", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const callerAdminId = normalizeMemberId(
      req.body?.adminId ||
        req.body?.admin_id ||
        req.body?.creatorId ||
        req.body?.creator_id ||
        req.body?.userId ||
        req.headers["x-user-id"] ||
        ""
    );
    const callerSender = normalizeSender(req.body?.sender || "");
    const targetId = normalizeMemberId(req.body?.targetId || req.body?.targetUserId || req.body?.memberId || "");
    const targetName = normalizeSender(req.body?.targetName || req.body?.memberName || req.body?.targetMember || "");

    if (!isValidHash(codeHash) || (!callerAdminId && !callerSender) || (!targetId && !targetName)) {
      return res.status(400).json({ error: "Invalid remove member request." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room || !room.is_group) {
      return res.status(404).json({ error: "Group not found." });
    }

    const result = await executeRemoveGroupMember(room, callerAdminId, callerSender, targetId, targetName);
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.json({ ok: true, ...result.meta });
  } catch (err) {
    console.error("POST /api/groups/remove-member error:", err);
    return res.status(500).json({ error: "Unable to remove member." });
  }
});

// Admin-only: Permanently delete a group and disconnect everyone (REST endpoint mirroring delete_group)
async function handleDeleteGroupRequest(req, res) {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const callerAdminId = normalizeMemberId(
      req.body?.adminId ||
        req.body?.admin_id ||
        req.body?.creatorId ||
        req.body?.creator_id ||
        req.body?.userId ||
        req.headers["x-user-id"] ||
        ""
    );
    const callerSender = normalizeSender(req.body?.sender || "");
    if (!isValidHash(codeHash) || (!callerAdminId && !callerSender)) {
      return res.status(400).json({ error: "Invalid delete group request." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room || !room.is_group) {
      return res.status(404).json({ error: "Group not found." });
    }

    const result = await executeDeleteGroup(room, callerAdminId, callerSender);
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.json({ ok: true });
  } catch (err) {
    console.error("DELETE group error:", err);
    return res.status(500).json({ error: "Unable to delete group." });
  }
}

app.post("/api/groups/delete", handleDeleteGroupRequest);
app.delete("/api/groups", handleDeleteGroupRequest);

// Member exit: Leave a group cleanly (REST endpoint mirroring leave_group)
app.post("/api/groups/leave", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const userId = normalizeMemberId(req.body?.userId || req.body?.memberId || req.body?.sender || "");
    const sender = normalizeSender(req.body?.sender || req.body?.memberName || userId);
    if (!isValidHash(codeHash) || (!userId && !sender)) {
      return res.status(400).json({ error: "Invalid leave group request." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room || !room.is_group) {
      return res.status(404).json({ error: "Group not found." });
    }

    const result = await executeLeaveGroup(room, userId, sender, null);
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.json({ ok: true, ...result.meta });
  } catch (err) {
    console.error("POST /api/groups/leave error:", err);
    return res.status(500).json({ error: "Unable to leave group." });
  }
});

// Lightweight per-IP rate guard for GET /api/rooms/check (60 req / 60s)
const ROOM_CHECK_RATE_WINDOW_MS = 60_000;
const ROOM_CHECK_RATE_LIMIT = 60;
const roomCheckRateHits = new Map();

function isRoomCheckRateLimited(req) {
  const now = Date.now();
  const forwarded = String(req.headers["x-forwarded-for"] || "").split(",")[0].trim();
  const ip = forwarded || req.ip || req.socket?.remoteAddress || "unknown";
  if (roomCheckRateHits.size > 1000) {
    for (const [k, entry] of roomCheckRateHits.entries()) {
      if (now - entry.start >= ROOM_CHECK_RATE_WINDOW_MS) {
        roomCheckRateHits.delete(k);
      }
    }
  }
  const entry = roomCheckRateHits.get(ip);
  if (!entry || now - entry.start >= ROOM_CHECK_RATE_WINDOW_MS) {
    roomCheckRateHits.set(ip, { start: now, count: 1 });
    return false;
  }
  entry.count += 1;
  return entry.count > ROOM_CHECK_RATE_LIMIT;
}

// Lightweight secret-code availability check (case-insensitive against LOWER(code_hash), no extra data leaked)
app.get("/api/rooms/check", async (req, res) => {
  try {
    if (isRoomCheckRateLimited(req)) {
      return res.status(429).json({ error: "Too many requests." });
    }
    const codeHash = normalizeRoomKey(
      req.query?.code || req.query?.codeHash || req.query?.roomId || ""
    );
    if (!isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid code." });
    }
    const existing = await pool.query(
      `SELECT 1 FROM rooms WHERE LOWER(code_hash) = LOWER($1) LIMIT 1`,
      [codeHash]
    );
    return res.json({ available: existing.rows.length === 0 });
  } catch (err) {
    console.error("GET /api/rooms/check error:", err);
    return res.status(500).json({ error: "Check failed." });
  }
});

// Check if a target codeHash already has messages (before migration)
app.post("/api/rooms/check", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    if (!isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid code hash." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room) {
      return res.json({ inUse: false });
    }
    const countRes = await pool.query(
      `SELECT COUNT(*)::int AS cnt FROM messages WHERE room_id = $1`,
      [room.id]
    );
    return res.json({ inUse: countRes.rows[0].cnt > 0 });
  } catch (err) {
    console.error("POST /api/rooms/check error:", err);
    return res.status(500).json({ error: "Check failed." });
  }
});

// Atomic PostgreSQL migration for Change Secret Code
app.post("/api/rooms/migrate", async (req, res) => {
  const {
    oldCodeHash,
    newCodeHash,
    messages = [],
    notes = [],
    stickers = [],
    moods = {},
    receipts = {},
    last_seen = {},
  } = req.body || {};

  if (!isValidHash(oldCodeHash) || !isValidHash(newCodeHash)) {
    return res.status(400).json({ error: "Invalid code hashes." });
  }
  if (oldCodeHash === newCodeHash) {
    return res.status(400).json({ error: "New code matches current code." });
  }

  const client = await pool.connect();
  const oldMediaKeysToDelete = [];

  try {
    await client.query("BEGIN");

    const oldRoomRes = await client.query(
      `SELECT id FROM rooms WHERE LOWER(code_hash) = LOWER($1) FOR UPDATE`,
      [oldCodeHash]
    );
    if (oldRoomRes.rows.length === 0) {
      await client.query("ROLLBACK");
      return res.status(404).json({ error: "Current room not found." });
    }
    const oldRoomId = oldRoomRes.rows[0].id;

    // Collect old R2 keys for cleanup after commit
    const oldMsgKeys = await client.query(
      `SELECT media_key FROM messages WHERE room_id = $1 AND media_key IS NOT NULL`,
      [oldRoomId]
    );
    const oldStickerKeys = await client.query(
      `SELECT media_key FROM stickers WHERE room_id = $1 AND media_key IS NOT NULL`,
      [oldRoomId]
    );
    for (const r of oldMsgKeys.rows) oldMediaKeysToDelete.push(r.media_key);
    for (const r of oldStickerKeys.rows) oldMediaKeysToDelete.push(r.media_key);

    // Ensure target room does not already have messages
    const existingTarget = await client.query(
      `SELECT id FROM rooms WHERE LOWER(code_hash) = LOWER($1)`,
      [newCodeHash]
    );
    let newRoomId;
    if (existingTarget.rows.length > 0) {
      newRoomId = existingTarget.rows[0].id;
      const msgCount = await client.query(
        `SELECT COUNT(*)::int AS cnt FROM messages WHERE room_id = $1`,
        [newRoomId]
      );
      if (msgCount.rows[0].cnt > 0) {
        await client.query("ROLLBACK");
        return res
          .status(409)
          .json({ error: DUPLICATE_ROOM_CODE_ERROR, code: "ROOM_EXISTS" });
      }
      await client.query(
        `UPDATE rooms SET receipts = $2, moods = $3, last_seen = $4 WHERE id = $1`,
        [
          newRoomId,
          JSON.stringify(receipts || {}),
          JSON.stringify(moods || {}),
          JSON.stringify(last_seen || {}),
        ]
      );
    } else {
      newRoomId = crypto.randomUUID();
      await client.query(
        `INSERT INTO rooms (id, code_hash, receipts, moods, last_seen)
         VALUES ($1, $2, $3, $4, $5)`,
        [
          newRoomId,
          newCodeHash,
          JSON.stringify(receipts || {}),
          JSON.stringify(moods || {}),
          JSON.stringify(last_seen || {}),
        ]
      );
    }

    // Insert re-encrypted messages preserving timestamps, reactions, seen_at, edited_at
    const newMediaKeys = new Set();
    for (const m of messages) {
      if (!m || !isValidSender(m.sender)) continue;
      const msgId = UUID_RE.test(m.id || "") ? m.id : crypto.randomUUID();
      const msgType = VALID_TYPES.has(m.type) ? m.type : "text";
      const createdAt = m.ts ? new Date(m.ts) : new Date();
      const editedAt = m.edited_at ? new Date(m.edited_at) : null;
      const seenAt = m.seen_at ? new Date(m.seen_at) : null;
      const mediaKey =
        m.media_key && MEDIA_KEY_RE.test(m.media_key) ? m.media_key : null;
      if (mediaKey) newMediaKeys.add(mediaKey);

      await client.query(
        `INSERT INTO messages (
           id, room_id, sender, type, ciphertext, iv,
           media_key, mime_type, duration, game, game_state,
           reactions, created_at, edited_at, seen_at
         ) VALUES (
           $1, $2, $3, $4, $5, $6,
           $7, $8, $9, $10, $11,
           $12, $13, $14, $15
         )`,
        [
          msgId,
          newRoomId,
          m.sender,
          msgType,
          String(m.ciphertext || ""),
          String(m.iv || ""),
          mediaKey,
          m.mime_type || null,
          typeof m.duration === "number" ? m.duration : null,
          m.game || null,
          m.game_state ? JSON.stringify(m.game_state) : null,
          JSON.stringify(m.reactions || {}),
          createdAt,
          editedAt,
          seenAt,
        ]
      );
    }

    // Insert re-encrypted shared notes
    for (const n of notes) {
      if (!n || !isValidSender(n.by)) continue;
      const noteId = UUID_RE.test(n.id || "") ? n.id : crypto.randomUUID();
      const createdAt = n.created_at ? new Date(n.created_at) : new Date();
      await client.query(
        `INSERT INTO notes (id, room_id, ciphertext, iv, done, by_sender, created_at)
         VALUES ($1, $2, $3, $4, $5, $6, $7)`,
        [
          noteId,
          newRoomId,
          String(n.ciphertext || ""),
          String(n.iv || ""),
          Boolean(n.done),
          n.by,
          createdAt,
        ]
      );
    }

    // Insert re-encrypted custom stickers
    for (const s of stickers) {
      if (!s || !s.media_key || !MEDIA_KEY_RE.test(s.media_key)) continue;
      const stickerId = UUID_RE.test(s.id || "") ? s.id : crypto.randomUUID();
      const createdAt = s.created_at ? new Date(s.created_at) : new Date();
      newMediaKeys.add(s.media_key);
      await client.query(
        `INSERT INTO stickers (id, room_id, media_key, iv, mime_type, label, created_at)
         VALUES ($1, $2, $3, $4, $5, $6, $7)`,
        [
          stickerId,
          newRoomId,
          s.media_key,
          String(s.iv || ""),
          String(s.mime_type || "image/webp"),
          s.label === "gif" ? "gif" : "sticker",
          createdAt,
        ]
      );
    }

    // Delete old room (cascades old messages/notes/stickers cleanly)
    await client.query(`DELETE FROM rooms WHERE id = $1`, [oldRoomId]);
    await client.query("COMMIT");

    // Best-effort cleanup of replaced old R2 objects
    for (const oldKey of oldMediaKeysToDelete) {
      if (!newMediaKeys.has(oldKey)) {
        deleteR2ObjectSafe(oldKey);
      }
    }

    return res.json({ ok: true, room_id: newRoomId });
  } catch (err) {
    await client.query("ROLLBACK").catch(() => {});
    console.error("POST /api/rooms/migrate error:", err);
    return res.status(500).json({ error: "Migration failed." });
  } finally {
    client.release();
  }
});

// Clear all messages in a room (/clear)
app.post("/api/rooms/clear", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    if (!isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid code hash." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room) return res.json({ ok: true });

    const mediaRows = await pool.query(
      `SELECT media_key FROM messages WHERE room_id = $1 AND media_key IS NOT NULL`,
      [room.id]
    );
    await pool.query(`DELETE FROM messages WHERE room_id = $1`, [room.id]);

    for (const r of mediaRows.rows) {
      deleteR2ObjectSafe(r.media_key);
    }

    io.to(room.id).emit("room_cleared");
    return res.json({ ok: true });
  } catch (err) {
    console.error("POST /api/rooms/clear error:", err);
    return res.status(500).json({ error: "Failed to clear room." });
  }
});

// Daily Mood Check-in update (encrypted ciphertext + iv, scoped per room)
app.post("/api/rooms/mood", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const { sender: rawSender, ciphertext, iv } = req.body || {};
    const sender = normalizeSender(rawSender);
    if (!isValidHash(codeHash) || !sender) {
      return res.status(400).json({ error: "Invalid request." });
    }
    const room = await getOrCreateRoom(codeHash);
    const nextMoods = { ...(room.moods || {}) };
    if (ciphertext && iv) {
      nextMoods[sender] = {
        ciphertext: String(ciphertext),
        iv: String(iv),
      };
    } else {
      delete nextMoods[sender];
    }

    await pool.query(`UPDATE rooms SET moods = $2 WHERE id = $1`, [
      room.id,
      JSON.stringify(nextMoods),
    ]);

    io.to(room.id).emit("mood_updated", { moods: nextMoods });
    return res.json({ moods: nextMoods });
  } catch (err) {
    console.error("POST /api/rooms/mood error:", err);
    return res.status(500).json({ error: "Unable to update mood." });
  }
});

// Messenger-style nicknames (encrypted ciphertext + iv, scoped per room; strictly blocks self-edit)
app.post("/api/rooms/nickname", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const {
      editor: rawEditor,
      target: rawTarget,
      ciphertext,
      iv,
    } = req.body || {};
    const editor = normalizeSender(rawEditor);
    const target = normalizeSender(rawTarget);
    if (!isValidHash(codeHash) || !editor || !target) {
      return res.status(400).json({ error: "Invalid nickname request." });
    }
    if (editor.toLowerCase() === target.toLowerCase()) {
      return res.status(403).json({ error: "You cannot change your own nickname." });
    }

    const room = await getOrCreateRoom(codeHash);
    const nextNicknames = { ...(room.nicknames || {}) };

    if (!ciphertext || !iv) {
      delete nextNicknames[target];
    } else {
      nextNicknames[target] = {
        ciphertext: String(ciphertext),
        iv: String(iv),
        setBy: editor,
        updatedAt: Date.now(),
      };
    }

    await pool.query(`UPDATE rooms SET nicknames = $2 WHERE id = $1`, [
      room.id,
      JSON.stringify(nextNicknames),
    ]);

    io.to(room.id).emit("nickname_updated", { nicknames: nextNicknames });
    return res.json({ nicknames: nextNicknames });
  } catch (err) {
    console.error("POST /api/rooms/nickname error:", err);
    return res.status(500).json({ error: "Unable to update nickname." });
  }
});

// Shared Notes / Pinned Messages CRUD (scoped strictly per room)
app.post("/api/notes", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const { ciphertext, iv, by: rawBy } = req.body || {};
    const by = normalizeSender(rawBy);
    if (
      !isValidHash(codeHash) ||
      !by ||
      typeof ciphertext !== "string" ||
      typeof iv !== "string" ||
      !ciphertext ||
      !iv
    ) {
      return res.status(400).json({ error: "Invalid note payload." });
    }
    const room = await getOrCreateRoom(codeHash);
    const noteId = crypto.randomUUID();
    const inserted = await pool.query(
      `INSERT INTO notes (id, room_id, ciphertext, iv, done, by_sender)
       VALUES ($1, $2, $3, $4, FALSE, $5)
       RETURNING *`,
      [noteId, room.id, ciphertext, iv, by]
    );
    const note = serializeNote(inserted.rows[0]);
    io.to(room.id).emit("note_created", note);
    return res.json(note);
  } catch (err) {
    console.error("POST /api/notes error:", err);
    return res.status(500).json({ error: "Unable to create note." });
  }
});

app.patch("/api/notes/:id", async (req, res) => {
  try {
    const { id } = req.params;
    const codeHash = extractRoomKey(req.body, req.headers);
    const { done } = req.body || {};
    if (!UUID_RE.test(id) || !isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid note update." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room) return res.status(404).json({ error: "Room not found." });

    const updated = await pool.query(
      `UPDATE notes SET done = $3
       WHERE id = $1 AND room_id = $2
       RETURNING *`,
      [id, room.id, Boolean(done)]
    );
    if (updated.rows.length === 0) {
      return res.status(404).json({ error: "Note not found." });
    }
    const note = serializeNote(updated.rows[0]);
    io.to(room.id).emit("note_updated", note);
    return res.json(note);
  } catch (err) {
    console.error("PATCH /api/notes/:id error:", err);
    return res.status(500).json({ error: "Unable to update note." });
  }
});

app.delete("/api/notes/:id", async (req, res) => {
  try {
    const { id } = req.params;
    const codeHash = extractRoomKey(req.body, req.headers);
    if (!UUID_RE.test(id) || !isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid note delete." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room) return res.status(404).json({ error: "Room not found." });

    await pool.query(`DELETE FROM notes WHERE id = $1 AND room_id = $2`, [
      id,
      room.id,
    ]);
    io.to(room.id).emit("note_deleted", { id });
    return res.json({ ok: true });
  } catch (err) {
    console.error("DELETE /api/notes/:id error:", err);
    return res.status(500).json({ error: "Unable to delete note." });
  }
});

// Saved Custom Stickers / GIFs CRUD (scoped strictly per room)
app.post("/api/stickers", async (req, res) => {
  try {
    const codeHash = extractRoomKey(req.body, req.headers);
    const { media_key, iv, mime_type, label } = req.body || {};
    if (
      !isValidHash(codeHash) ||
      !media_key ||
      !MEDIA_KEY_RE.test(media_key) ||
      typeof iv !== "string" ||
      !iv
    ) {
      return res.status(400).json({ error: "Invalid sticker payload." });
    }
    const room = await getOrCreateRoom(codeHash);
    if (!mediaKeyBelongsToRoom(media_key, room.id)) {
      return res.status(403).json({ error: "Media key does not belong to room." });
    }

    const stickerId = crypto.randomUUID();
    const inserted = await pool.query(
      `INSERT INTO stickers (id, room_id, media_key, iv, mime_type, label)
       VALUES ($1, $2, $3, $4, $5, $6)
       RETURNING *`,
      [
        stickerId,
        room.id,
        media_key,
        iv,
        String(mime_type || "image/webp"),
        label === "gif" ? "gif" : "sticker",
      ]
    );
    const sticker = serializeSticker(inserted.rows[0]);
    io.to(room.id).emit("sticker_created", sticker);
    return res.json(sticker);
  } catch (err) {
    console.error("POST /api/stickers error:", err);
    return res.status(500).json({ error: "Unable to save sticker." });
  }
});

app.delete("/api/stickers/:id", async (req, res) => {
  try {
    const { id } = req.params;
    const codeHash = extractRoomKey(req.body, req.headers);
    if (!UUID_RE.test(id) || !isValidHash(codeHash)) {
      return res.status(400).json({ error: "Invalid sticker delete." });
    }
    const room = await findRoomByHash(codeHash);
    if (!room) return res.status(404).json({ error: "Room not found." });

    const deleted = await pool.query(
      `DELETE FROM stickers WHERE id = $1 AND room_id = $2 RETURNING media_key`,
      [id, room.id]
    );
    if (deleted.rows.length > 0 && deleted.rows[0].media_key) {
      deleteR2ObjectSafe(deleted.rows[0].media_key);
    }
    io.to(room.id).emit("sticker_deleted", { id });
    return res.json({ ok: true });
  } catch (err) {
    console.error("DELETE /api/stickers/:id error:", err);
    return res.status(500).json({ error: "Unable to delete sticker." });
  }
});

// ---------- Global Non-Human Feed Helpers & REST Endpoints ----------
function emptyFeedReactionCounts() {
  return {
    support: 0,
    love: 0,
    funny: 0,
    shock: 0,
    sad: 0,
  };
}

function extractFeedUserId(body, query, headers) {
  const raw =
    body?.user_id ||
    body?.userId ||
    body?.author_id ||
    body?.authorId ||
    query?.user_id ||
    query?.userId ||
    headers?.["x-user-id"] ||
    "";
  return normalizeMemberId(raw);
}

function extractFeedAuthorName(body, headers, fallbackId = "") {
  const raw =
    body?.author_name ||
    body?.authorName ||
    body?.sender ||
    body?.memberName ||
    headers?.["x-user-name"] ||
    fallbackId ||
    "";
  return normalizeSender(raw);
}

function parseFeedMediaUrl(raw) {
  if (raw === undefined || raw === null) return { value: null, invalid: false };
  const s = String(raw).trim();
  if (!s) return { value: null, invalid: false };
  if (s.length > MAX_FEED_MEDIA_URL_LENGTH || /[\s\r\n\0]/.test(s)) {
    return { value: null, invalid: true };
  }
  if (/^https?:\/\//i.test(s) || s.startsWith("/")) {
    return { value: s, invalid: false };
  }
  return { value: null, invalid: true };
}

function parseFeedMediaType(raw) {
  if (raw === undefined || raw === null) return { value: null, invalid: false };
  const s = String(raw).trim().toLowerCase();
  if (!s) return { value: null, invalid: false };
  if (VALID_FEED_MEDIA_TYPES.has(s)) {
    return { value: s, invalid: false };
  }
  return { value: null, invalid: true };
}

function serializeFeedPost(row, reactionCounts = null, myReaction = null, commentCount = 0) {
  const counts = { ...emptyFeedReactionCounts(), ...(reactionCounts || {}) };
  const createdDate = row.created_at instanceof Date ? row.created_at : new Date(row.created_at);
  const createdIso = Number.isNaN(createdDate.getTime()) ? new Date().toISOString() : createdDate.toISOString();
  const createdMs = Number.isNaN(createdDate.getTime()) ? Date.now() : createdDate.getTime();
  return {
    id: row.id,
    author_id: row.author_id,
    authorId: row.author_id,
    author_handle: row.author_handle || null,
    authorHandle: row.author_handle || null,
    author_name: row.author_name,
    authorName: row.author_name,
    author_avatar_url: row.author_avatar_url || null,
    authorAvatarUrl: row.author_avatar_url || null,
    caption: row.caption || "",
    media_url: row.media_url || null,
    mediaUrl: row.media_url || null,
    media_type: row.media_type || null,
    mediaType: row.media_type || null,
    report_count: Number(row.report_count || 0),
    reportCount: Number(row.report_count || 0),
    reactions: counts,
    my_reaction: myReaction || null,
    myReaction: myReaction || null,
    comment_count: Number(commentCount || 0),
    commentCount: Number(commentCount || 0),
    created_at: createdIso,
    createdAt: createdMs,
  };
}

function serializeFeedComment(row) {
  const createdDate = row.created_at instanceof Date ? row.created_at : new Date(row.created_at);
  const createdIso = Number.isNaN(createdDate.getTime()) ? new Date().toISOString() : createdDate.toISOString();
  const createdMs = Number.isNaN(createdDate.getTime()) ? Date.now() : createdDate.getTime();
  return {
    id: row.id,
    post_id: row.post_id,
    postId: row.post_id,
    author_id: row.author_id,
    authorId: row.author_id,
    author_handle: row.author_handle || null,
    authorHandle: row.author_handle || null,
    author_name: row.author_name,
    authorName: row.author_name,
    author_avatar_url: row.author_avatar_url || null,
    authorAvatarUrl: row.author_avatar_url || null,
    comment_key: row.comment_key,
    commentKey: row.comment_key,
    created_at: createdIso,
    createdAt: createdMs,
  };
}

async function getFeedPostReactionCounts(postId) {
  const counts = emptyFeedReactionCounts();
  const { rows } = await pool.query(
    `SELECT reaction_type, COUNT(*)::int AS cnt
     FROM feed_reactions
     WHERE post_id = $1
     GROUP BY reaction_type`,
    [postId]
  );
  for (const r of rows) {
    if (VALID_FEED_REACTIONS.has(r.reaction_type)) {
      counts[r.reaction_type] = Number(r.cnt || 0);
    }
  }
  return counts;
}

// ---------- Feed Profile Auth, Recovery & Profile Endpoints ----------

// GET /feed/users/check?handle=... -> { available: true | false }
app.get("/feed/users/check", async (req, res) => {
  try {
    if (isRoomCheckRateLimited(req)) {
      return res.status(429).json({ error: "Too many requests." });
    }
    const handle = normalizeFeedHandle(req.query?.handle || "");
    if (!handle) {
      return res.status(400).json({
        error: "Invalid handle. Use 3-30 letters, numbers, '_', '.', or '-'.",
        available: false,
      });
    }
    const existing = await pool.query(
      `SELECT 1 FROM feed_users WHERE LOWER(handle) = LOWER($1) LIMIT 1`,
      [handle]
    );
    return res.json({ available: existing.rows.length === 0 });
  } catch (err) {
    console.error("GET /feed/users/check error:", err);
    return res.status(500).json({ error: "Handle availability check failed." });
  }
});

// POST /feed/auth/register — create @handle profile with 6-digit PIN + recovery phone (avatar_url optional)
app.post("/feed/auth/register", async (req, res) => {
  try {
    const handle = normalizeFeedHandle(req.body?.handle || "");
    const pin = normalizeFeedPin(req.body?.pin);
    const recoveryPhoneDigits = normalizeRecoveryPhoneDigits(
      req.body?.recovery_phone ?? req.body?.recoveryPhone
    );
    const displayName = normalizeFeedDisplayName(
      req.body?.display_name ?? req.body?.displayName,
      handle
    );
    const parsedAvatar = parseFeedMediaUrl(req.body?.avatar_url ?? req.body?.avatarUrl);

    if (!handle) {
      return res
        .status(400)
        .json({ error: "Valid handle is required (3-30 letters, numbers, '_', '.', or '-')." });
    }
    if (!pin) {
      return res.status(400).json({ error: "A 6-digit numeric PIN is required." });
    }
    if (!recoveryPhoneDigits) {
      return res
        .status(400)
        .json({ error: "A valid recovery phone number (7-15 digits) is required." });
    }
    if (!displayName) {
      return res.status(400).json({ error: "Valid display_name is required." });
    }
    if (parsedAvatar.invalid) {
      return res.status(400).json({ error: "Invalid avatar_url." });
    }

    const existing = await pool.query(
      `SELECT 1 FROM feed_users WHERE LOWER(handle) = LOWER($1) LIMIT 1`,
      [handle]
    );
    if (existing.rows.length > 0) {
      return res.status(409).json({
        error: "That handle is already taken. Please choose another.",
        code: "HANDLE_EXISTS",
      });
    }

    const [pinHash, recoveryPhoneHash] = await Promise.all([
      scryptHashSecret(pin),
      scryptHashSecret(recoveryPhoneDigits),
    ]);

    const userId = crypto.randomUUID();
    let inserted;
    try {
      inserted = await pool.query(
        `INSERT INTO feed_users (id, handle, display_name, pin_hash, recovery_phone_hash, avatar_url)
         VALUES ($1, $2, $3, $4, $5, $6)
         RETURNING id, handle, display_name, avatar_url, recovery_phone_hash, created_at`,
        [userId, handle, displayName, pinHash, recoveryPhoneHash, parsedAvatar.value]
      );
    } catch (insertErr) {
      if (insertErr && insertErr.code === "23505") {
        return res.status(409).json({
          error: "That handle is already taken. Please choose another.",
          code: "HANDLE_EXISTS",
        });
      }
      throw insertErr;
    }

    const userRow = inserted.rows[0];
    const token = await createFeedSession(userRow.id);
    clearFeedAuthFailures(handle.toLowerCase());

    return res.status(201).json({
      ok: true,
      token,
      user: serializeFeedUser(userRow),
    });
  } catch (err) {
    console.error("POST /feed/auth/register error:", err);
    return res.status(500).json({ error: "Unable to register account." });
  }
});

// POST /feed/auth/login — verify @handle + 6-digit PIN (rate-limited: 5 failed attempts / 15m per @handle)
app.post("/feed/auth/login", async (req, res) => {
  try {
    const handle = normalizeFeedHandle(req.body?.handle || "");
    const pin = normalizeFeedPin(req.body?.pin);
    if (!handle || !pin) {
      return res.status(400).json({ error: "Valid handle and 6-digit PIN are required." });
    }

    const handleLower = handle.toLowerCase();
    const rate = checkFeedAuthRateLimit(handleLower);
    if (rate.blocked) {
      res.setHeader("Retry-After", String(rate.retryAfterSec));
      return res.status(429).json({
        error: "Too many failed attempts. Please try again in 15 minutes.",
        retry_after_seconds: rate.retryAfterSec,
      });
    }

    const found = await pool.query(
      `SELECT id, handle, display_name, pin_hash, recovery_phone_hash, avatar_url, created_at
       FROM feed_users
       WHERE LOWER(handle) = LOWER($1)
       LIMIT 1`,
      [handle]
    );
    const userRow = found.rows[0];
    if (!userRow) {
      recordFeedAuthFailure(handleLower);
      return res.status(401).json({ error: "Invalid handle or PIN." });
    }

    const validPin = await scryptVerifySecret(pin, userRow.pin_hash);
    if (!validPin) {
      recordFeedAuthFailure(handleLower);
      return res.status(401).json({ error: "Invalid handle or PIN." });
    }

    clearFeedAuthFailures(handleLower);
    const token = await createFeedSession(userRow.id);
    return res.json({
      ok: true,
      token,
      user: serializeFeedUser(userRow),
    });
  } catch (err) {
    console.error("POST /feed/auth/login error:", err);
    return res.status(500).json({ error: "Unable to sign in." });
  }
});

// POST /feed/auth/reset-pin — verify @handle + recovery_phone, set new 6-digit PIN (rate-limited: 5 failures / 15m)
app.post("/feed/auth/reset-pin", async (req, res) => {
  try {
    const handle = normalizeFeedHandle(req.body?.handle || "");
    const recoveryPhoneDigits = normalizeRecoveryPhoneDigits(
      req.body?.recovery_phone ?? req.body?.recoveryPhone
    );
    const newPin = normalizeFeedPin(req.body?.new_pin ?? req.body?.newPin);

    if (!handle || !recoveryPhoneDigits || !newPin) {
      return res.status(400).json({
        error: "Valid handle, recovery_phone (7-15 digits), and 6-digit new_pin are required.",
      });
    }

    const handleLower = handle.toLowerCase();
    const rate = checkFeedAuthRateLimit(handleLower);
    if (rate.blocked) {
      res.setHeader("Retry-After", String(rate.retryAfterSec));
      return res.status(429).json({
        error: "Too many failed attempts. Please try again in 15 minutes.",
        retry_after_seconds: rate.retryAfterSec,
      });
    }

    const found = await pool.query(
      `SELECT id, recovery_phone_hash
       FROM feed_users
       WHERE LOWER(handle) = LOWER($1)
       LIMIT 1`,
      [handle]
    );
    const userRow = found.rows[0];
    if (!userRow) {
      recordFeedAuthFailure(handleLower);
      return res.status(401).json({ error: "Handle or recovery phone number did not match." });
    }

    const phoneMatches = await scryptVerifySecret(
      recoveryPhoneDigits,
      userRow.recovery_phone_hash
    );
    if (!phoneMatches) {
      recordFeedAuthFailure(handleLower);
      return res.status(401).json({ error: "Handle or recovery phone number did not match." });
    }

    const nextPinHash = await scryptHashSecret(newPin);
    await pool.query(`UPDATE feed_users SET pin_hash = $2 WHERE id = $1`, [
      userRow.id,
      nextPinHash,
    ]);
    // Revoke existing sessions after PIN reset so stolen devices cannot stay signed in
    await pool.query(`DELETE FROM feed_sessions WHERE user_id = $1`, [userRow.id]);
    clearFeedAuthFailures(handleLower);

    return res.json({ ok: true });
  } catch (err) {
    console.error("POST /feed/auth/reset-pin error:", err);
    return res.status(500).json({ error: "Unable to reset PIN." });
  }
});

// GET /feed/me — fetch authenticated user's profile (never returns pin_hash or recovery_phone_hash)
app.get("/feed/me", requireFeedAuth, async (req, res) => {
  return res.json({
    ok: true,
    user: serializeFeedUser(req.feedUser),
  });
});

// PATCH /feed/me — update display_name, avatar_url, and/or recovery_phone (auth required)
app.patch("/feed/me", requireFeedAuth, async (req, res) => {
  try {
    const user = req.feedUser;
    const updates = [];
    const params = [user.id];

    const hasDisplayName =
      Object.prototype.hasOwnProperty.call(req.body || {}, "display_name") ||
      Object.prototype.hasOwnProperty.call(req.body || {}, "displayName");
    if (hasDisplayName) {
      const nextName = normalizeFeedDisplayName(
        req.body?.display_name ?? req.body?.displayName,
        ""
      );
      if (!nextName) {
        return res.status(400).json({ error: "Invalid display_name." });
      }
      params.push(nextName);
      updates.push(`display_name = $${params.length}`);
    }

    const hasAvatarUrl =
      Object.prototype.hasOwnProperty.call(req.body || {}, "avatar_url") ||
      Object.prototype.hasOwnProperty.call(req.body || {}, "avatarUrl");
    if (hasAvatarUrl) {
      const parsedAvatar = parseFeedMediaUrl(req.body?.avatar_url ?? req.body?.avatarUrl);
      if (parsedAvatar.invalid) {
        return res.status(400).json({ error: "Invalid avatar_url." });
      }
      params.push(parsedAvatar.value);
      updates.push(`avatar_url = $${params.length}`);
    }

    const hasRecoveryPhone =
      Object.prototype.hasOwnProperty.call(req.body || {}, "recovery_phone") ||
      Object.prototype.hasOwnProperty.call(req.body || {}, "recoveryPhone");
    if (hasRecoveryPhone) {
      const digits = normalizeRecoveryPhoneDigits(
        req.body?.recovery_phone ?? req.body?.recoveryPhone
      );
      if (!digits) {
        return res
          .status(400)
          .json({ error: "A valid recovery phone number (7-15 digits) is required." });
      }
      const nextPhoneHash = await scryptHashSecret(digits);
      params.push(nextPhoneHash);
      updates.push(`recovery_phone_hash = $${params.length}`);
    }

    if (updates.length === 0) {
      return res.status(400).json({
        error: "Provide display_name, avatar_url, or recovery_phone to update.",
      });
    }

    const updated = await pool.query(
      `UPDATE feed_users
       SET ${updates.join(", ")}
       WHERE id = $1
       RETURNING id, handle, display_name, avatar_url, recovery_phone_hash, created_at`,
      params
    );
    if (updated.rows.length === 0) {
      return res.status(404).json({ error: "User not found." });
    }

    return res.json({
      ok: true,
      user: serializeFeedUser(updated.rows[0]),
    });
  } catch (err) {
    console.error("PATCH /feed/me error:", err);
    return res.status(500).json({ error: "Unable to update profile." });
  }
});

// GET /feed — global posts newest-first (auth required) with pagination, 5 reaction counts, myReaction, and comment count
app.get("/feed", requireFeedAuth, async (req, res) => {
  try {
    const rawLimit = Number(req.query?.limit);
    const rawOffset = Number(req.query?.offset);
    const limit = Number.isFinite(rawLimit)
      ? Math.min(50, Math.max(1, Math.floor(rawLimit)))
      : 20;
    const offset = Number.isFinite(rawOffset)
      ? Math.max(0, Math.floor(rawOffset))
      : 0;
    const callerUserId = req.feedUser.id;

    const postsRes = await pool.query(
      `SELECT p.id, p.author_id, p.author_name, p.caption, p.media_url, p.media_type,
              p.report_count, p.created_at,
              u.handle AS author_handle, u.avatar_url AS author_avatar_url
       FROM feed_posts p
       LEFT JOIN feed_users u ON u.id::text = p.author_id
       ORDER BY p.created_at DESC, p.id DESC
       LIMIT $1 OFFSET $2`,
      [limit + 1, offset]
    );

    const hasMore = postsRes.rows.length > limit;
    const postRows = hasMore ? postsRes.rows.slice(0, limit) : postsRes.rows;
    const postIds = postRows.map((r) => r.id);

    const reactionsByPost = new Map();
    const commentCountByPost = new Map();
    const myReactionByPost = new Map();

    if (postIds.length > 0) {
      const [reactionRowsRes, commentRowsRes, myReactionRowsRes] = await Promise.all([
        pool.query(
          `SELECT post_id, reaction_type, COUNT(*)::int AS cnt
           FROM feed_reactions
           WHERE post_id = ANY($1::uuid[])
           GROUP BY post_id, reaction_type`,
          [postIds]
        ),
        pool.query(
          `SELECT post_id, COUNT(*)::int AS cnt
           FROM feed_comments
           WHERE post_id = ANY($1::uuid[])
           GROUP BY post_id`,
          [postIds]
        ),
        pool.query(
          `SELECT post_id, reaction_type
           FROM feed_reactions
           WHERE post_id = ANY($1::uuid[]) AND LOWER(user_id) = LOWER($2)`,
          [postIds, callerUserId]
        ),
      ]);

      for (const r of reactionRowsRes.rows) {
        let counts = reactionsByPost.get(r.post_id);
        if (!counts) {
          counts = emptyFeedReactionCounts();
          reactionsByPost.set(r.post_id, counts);
        }
        if (VALID_FEED_REACTIONS.has(r.reaction_type)) {
          counts[r.reaction_type] = Number(r.cnt || 0);
        }
      }

      for (const r of commentRowsRes.rows) {
        commentCountByPost.set(r.post_id, Number(r.cnt || 0));
      }

      for (const r of myReactionRowsRes.rows) {
        myReactionByPost.set(r.post_id, r.reaction_type || null);
      }
    }

    const posts = postRows.map((row) =>
      serializeFeedPost(
        row,
        reactionsByPost.get(row.id) || emptyFeedReactionCounts(),
        myReactionByPost.get(row.id) || null,
        commentCountByPost.get(row.id) || 0
      )
    );

    return res.json({
      ok: true,
      posts,
      limit,
      offset,
      hasMore,
      has_more: hasMore,
      allowed_reactions: FEED_REACTION_TYPES,
      allowed_comment_keys: FEED_COMMENT_KEYS,
    });
  } catch (err) {
    console.error("GET /feed error:", err);
    return res.status(500).json({ error: "Unable to load feed." });
  }
});

// POST /feed — create a global feed post (auth required) with caption and optional R2 media_url + media_type
app.post("/feed", requireFeedAuth, async (req, res) => {
  try {
    const authorId = req.feedUser.id;
    const authorName = req.feedUser.display_name || req.feedUser.handle;
    const caption = String(req.body?.caption ?? "").trim();

    if (caption.length > MAX_FEED_CAPTION_LENGTH) {
      return res
        .status(400)
        .json({ error: `Caption exceeds maximum length (${MAX_FEED_CAPTION_LENGTH} chars).` });
    }

    const parsedMediaUrl = parseFeedMediaUrl(req.body?.media_url ?? req.body?.mediaUrl);
    if (parsedMediaUrl.invalid) {
      return res.status(400).json({ error: "Invalid media_url." });
    }
    const parsedMediaType = parseFeedMediaType(req.body?.media_type ?? req.body?.mediaType);
    if (parsedMediaType.invalid) {
      return res.status(400).json({ error: "Invalid media_type. Must be 'image' or 'video'." });
    }

    const mediaUrl = parsedMediaUrl.value;
    const mediaType = mediaUrl ? parsedMediaType.value : null;
    if (mediaUrl && !mediaType) {
      return res.status(400).json({ error: "media_type ('image' or 'video') is required when media_url is set." });
    }
    if (!caption && !mediaUrl) {
      return res.status(400).json({ error: "Post must include a caption or media." });
    }

    const id = crypto.randomUUID();
    const inserted = await pool.query(
      `INSERT INTO feed_posts (id, author_id, author_name, caption, media_url, media_type)
       VALUES ($1, $2, $3, $4, $5, $6)
       RETURNING id, author_id, author_name, caption, media_url, media_type, report_count, created_at`,
      [id, authorId, authorName, caption, mediaUrl, mediaType]
    );

    const post = serializeFeedPost(
      {
        ...inserted.rows[0],
        author_handle: req.feedUser.handle,
        author_avatar_url: req.feedUser.avatar_url || null,
      },
      emptyFeedReactionCounts(),
      null,
      0
    );
    io.emit("feed_post_created", { post });
    return res.status(201).json({ ok: true, post });
  } catch (err) {
    console.error("POST /feed error:", err);
    return res.status(500).json({ error: "Unable to create feed post." });
  }
});

// POST /feed/:id/react — auth required; toggle off if same, switch if different, return updated counts + myReaction
app.post("/feed/:id/react", requireFeedAuth, async (req, res) => {
  try {
    const { id } = req.params;
    if (!UUID_RE.test(id)) {
      return res.status(400).json({ error: "Invalid post id." });
    }

    const userId = req.feedUser.id;
    const reactionType = String(req.body?.reaction_type ?? req.body?.reactionType ?? "")
      .trim()
      .toLowerCase();

    if (!VALID_FEED_REACTIONS.has(reactionType)) {
      return res.status(400).json({
        error: "Invalid reaction_type.",
        allowed_reactions: FEED_REACTION_TYPES,
      });
    }

    const postCheck = await pool.query(`SELECT id FROM feed_posts WHERE id = $1`, [id]);
    if (postCheck.rows.length === 0) {
      return res.status(404).json({ error: "Post not found." });
    }

    const client = await pool.connect();
    let myReaction = null;
    try {
      await client.query("BEGIN");
      const existing = await client.query(
        `SELECT user_id, reaction_type
         FROM feed_reactions
         WHERE post_id = $1 AND LOWER(user_id) = LOWER($2)
         FOR UPDATE`,
        [id, userId]
      );
      if (existing.rows.length > 0 && existing.rows[0].reaction_type === reactionType) {
        // Toggle off if same reaction tapped again
        await client.query(
          `DELETE FROM feed_reactions WHERE post_id = $1 AND user_id = $2`,
          [id, existing.rows[0].user_id]
        );
        myReaction = null;
      } else if (existing.rows.length > 0) {
        // Switch reaction cleanly
        await client.query(
          `UPDATE feed_reactions
           SET reaction_type = $3, created_at = NOW()
           WHERE post_id = $1 AND user_id = $2`,
          [id, existing.rows[0].user_id, reactionType]
        );
        myReaction = reactionType;
      } else {
        await client.query(
          `INSERT INTO feed_reactions (post_id, user_id, reaction_type)
           VALUES ($1, $2, $3)
           ON CONFLICT (post_id, user_id)
           DO UPDATE SET reaction_type = EXCLUDED.reaction_type, created_at = NOW()`,
          [id, userId, reactionType]
        );
        myReaction = reactionType;
      }
      await client.query("COMMIT");
    } catch (err) {
      await client.query("ROLLBACK").catch(() => {});
      throw err;
    } finally {
      client.release();
    }

    const reactions = await getFeedPostReactionCounts(id);

    io.emit("feed_post_reacted", {
      post_id: id,
      postId: id,
      user_id: userId,
      userId,
      reaction_type: myReaction,
      reactionType: myReaction,
      reactions,
    });

    return res.json({
      ok: true,
      post_id: id,
      postId: id,
      reactions,
      my_reaction: myReaction,
      myReaction,
    });
  } catch (err) {
    console.error("POST /feed/:id/react error:", err);
    return res.status(500).json({ error: "Unable to update reaction." });
  }
});

// GET /feed/:id/comments — list preset comments for a feed post (auth required)
app.get("/feed/:id/comments", requireFeedAuth, async (req, res) => {
  try {
    const { id } = req.params;
    if (!UUID_RE.test(id)) {
      return res.status(400).json({ error: "Invalid post id." });
    }

    const postCheck = await pool.query(`SELECT id FROM feed_posts WHERE id = $1`, [id]);
    if (postCheck.rows.length === 0) {
      return res.status(404).json({ error: "Post not found." });
    }

    const rawLimit = Number(req.query?.limit);
    const rawOffset = Number(req.query?.offset);
    const limit = Number.isFinite(rawLimit)
      ? Math.min(100, Math.max(1, Math.floor(rawLimit)))
      : 50;
    const offset = Number.isFinite(rawOffset)
      ? Math.max(0, Math.floor(rawOffset))
      : 0;

    const [commentsRes, countRes] = await Promise.all([
      pool.query(
        `SELECT c.id, c.post_id, c.author_id, c.author_name, c.comment_key, c.created_at,
                u.handle AS author_handle, u.avatar_url AS author_avatar_url
         FROM feed_comments c
         LEFT JOIN feed_users u ON u.id::text = c.author_id
         WHERE c.post_id = $1
         ORDER BY c.created_at ASC, c.id ASC
         LIMIT $2 OFFSET $3`,
        [id, limit, offset]
      ),
      pool.query(
        `SELECT COUNT(*)::int AS cnt FROM feed_comments WHERE post_id = $1`,
        [id]
      ),
    ]);

    const comments = commentsRes.rows.map(serializeFeedComment);
    const commentCount = Number(countRes.rows[0]?.cnt || 0);

    return res.json({
      ok: true,
      post_id: id,
      postId: id,
      comments,
      comment_count: commentCount,
      commentCount,
      limit,
      offset,
      allowed_comment_keys: FEED_COMMENT_KEYS,
    });
  } catch (err) {
    console.error("GET /feed/:id/comments error:", err);
    return res.status(500).json({ error: "Unable to load comments." });
  }
});

// POST /feed/:id/comments — auth required; strictly preset comment_key only (reject unknown keys with 400)
app.post("/feed/:id/comments", requireFeedAuth, async (req, res) => {
  try {
    const { id } = req.params;
    if (!UUID_RE.test(id)) {
      return res.status(400).json({ error: "Invalid post id." });
    }

    const commentKey = String(req.body?.comment_key ?? req.body?.commentKey ?? "")
      .trim()
      .toLowerCase();
    if (!VALID_FEED_COMMENT_KEYS.has(commentKey)) {
      return res.status(400).json({
        error: "Invalid comment_key. Only allowed preset comment keys are accepted.",
        allowed_comment_keys: FEED_COMMENT_KEYS,
      });
    }

    const authorId = req.feedUser.id;
    const authorName = req.feedUser.display_name || req.feedUser.handle;

    const postCheck = await pool.query(`SELECT id FROM feed_posts WHERE id = $1`, [id]);
    if (postCheck.rows.length === 0) {
      return res.status(404).json({ error: "Post not found." });
    }

    const commentId = crypto.randomUUID();
    const inserted = await pool.query(
      `INSERT INTO feed_comments (id, post_id, author_id, author_name, comment_key)
       VALUES ($1, $2, $3, $4, $5)
       RETURNING id, post_id, author_id, author_name, comment_key, created_at`,
      [commentId, id, authorId, authorName, commentKey]
    );
    const countRes = await pool.query(
      `SELECT COUNT(*)::int AS cnt FROM feed_comments WHERE post_id = $1`,
      [id]
    );

    const comment = serializeFeedComment({
      ...inserted.rows[0],
      author_handle: req.feedUser.handle,
      author_avatar_url: req.feedUser.avatar_url || null,
    });
    const commentCount = Number(countRes.rows[0]?.cnt || 0);

    io.emit("feed_comment_added", {
      post_id: id,
      postId: id,
      comment,
      comment_count: commentCount,
      commentCount,
    });

    return res.status(201).json({
      ok: true,
      post_id: id,
      postId: id,
      comment,
      comment_count: commentCount,
      commentCount,
    });
  } catch (err) {
    console.error("POST /feed/:id/comments error:", err);
    return res.status(500).json({ error: "Unable to add comment." });
  }
});

// POST /feed/:id/report — auth required; increment report_count for moderation review
app.post("/feed/:id/report", requireFeedAuth, async (req, res) => {
  try {
    const { id } = req.params;
    if (!UUID_RE.test(id)) {
      return res.status(400).json({ error: "Invalid post id." });
    }

    const updated = await pool.query(
      `UPDATE feed_posts
       SET report_count = report_count + 1
       WHERE id = $1
       RETURNING id, report_count`,
      [id]
    );
    if (updated.rows.length === 0) {
      return res.status(404).json({ error: "Post not found." });
    }

    const reportCount = Number(updated.rows[0].report_count || 0);
    return res.json({
      ok: true,
      post_id: id,
      postId: id,
      report_count: reportCount,
      reportCount,
    });
  } catch (err) {
    console.error("POST /feed/:id/report error:", err);
    return res.status(500).json({ error: "Unable to report post." });
  }
});

// DELETE /feed/:id — auth required; author only (returns 403 otherwise)
app.delete("/feed/:id", requireFeedAuth, async (req, res) => {
  try {
    const { id } = req.params;
    if (!UUID_RE.test(id)) {
      return res.status(400).json({ error: "Invalid post id." });
    }

    const existing = await pool.query(
      `SELECT id, author_id FROM feed_posts WHERE id = $1`,
      [id]
    );
    if (existing.rows.length === 0) {
      return res.status(404).json({ error: "Post not found." });
    }

    const postAuthorId = String(existing.rows[0].author_id || "").trim().toLowerCase();
    const isAuthor =
      postAuthorId === String(req.feedUser.id || "").toLowerCase() ||
      postAuthorId === String(req.feedUser.handle || "").toLowerCase();
    if (!isAuthor) {
      return res.status(403).json({ error: "Only the post author can delete this post." });
    }

    await pool.query(`DELETE FROM feed_posts WHERE id = $1`, [id]);

    io.emit("feed_post_deleted", {
      id,
      post_id: id,
      postId: id,
    });

    return res.json({
      ok: true,
      id,
      post_id: id,
      postId: id,
    });
  } catch (err) {
    console.error("DELETE /feed/:id error:", err);
    return res.status(500).json({ error: "Unable to delete post." });
  }
});

// Headless API/Socket.IO backend only — web chat frontend disabled
app.get("/", (_req, res) => {
  res.setHeader("Cache-Control", "no-store");
  return res.json({ status: "ok" });
});

app.use((_req, res) => {
  res.setHeader("Cache-Control", "no-store");
  return res.status(404).json({ error: "Not found." });
});

// ---------- Group Management Helpers (Admin Controls & Member Exit) ----------
async function executeAddGroupMember(
  room,
  callerAdminId,
  callerSender,
  rawTargetId,
  rawTargetName,
  rawTargetHandle = ""
) {
  if (!room || !room.is_group) {
    return { status: 404, error: "Group not found." };
  }
  if (!isRoomAdmin(room, callerAdminId, callerSender)) {
    return { status: 403, error: "Only the group admin can add members." };
  }

  let resolvedId = "";
  let resolvedName = "";
  let linkedFeedUserId = null;

  const explicitHandle = String(rawTargetHandle || "").trim().replace(/^@+/, "");
  const inferredHandle =
    !explicitHandle && String(rawTargetName || "").trim().startsWith("@")
      ? String(rawTargetName || "").trim().replace(/^@+/, "")
      : "";
  const lookupHandle = explicitHandle || inferredHandle;

  if (lookupHandle) {
    const userRes = await pool.query(
      `SELECT id, handle, display_name FROM feed_users WHERE LOWER(handle) = LOWER($1) LIMIT 1`,
      [lookupHandle]
    );
    if (userRes.rows.length === 0) {
      return { status: 404, error: `User @${lookupHandle} not found.` };
    }
    const feedUser = userRes.rows[0];
    linkedFeedUserId = feedUser.id;
    resolvedId = String(feedUser.id);
    resolvedName = `@${feedUser.handle}`;
  } else {
    const cleanTargetId = normalizeMemberId(rawTargetId || "");
    const cleanTargetName = normalizeSender(rawTargetName || "");
    resolvedName = cleanTargetName || cleanTargetId;
    resolvedId = cleanTargetId || cleanTargetName;
  }

  if (!resolvedId && !resolvedName) {
    return { status: 400, error: "Target member not specified." };
  }

  const members = parseMembersList(room.members);
  const banned = parseBannedList(room.banned_members);

  const alreadyMember = members.some(
    (m) =>
      m.id.toLowerCase() === resolvedId.toLowerCase() ||
      m.name.toLowerCase() === resolvedName.toLowerCase()
  );
  const nextMembers = alreadyMember
    ? members
    : [...members, { id: resolvedId, name: resolvedName, joined_at: Date.now() }];

  // Unban if the admin is explicitly re-adding a previously removed member
  const nextBanned = banned.filter(
    (b) =>
      b.id.toLowerCase() !== resolvedId.toLowerCase() &&
      b.name.toLowerCase() !== resolvedName.toLowerCase()
  );

  const updatedRes = await pool.query(
    `UPDATE rooms SET members = $2, banned_members = $3 WHERE id = $1 RETURNING ${ROOM_SELECT_COLS}`,
    [room.id, JSON.stringify(nextMembers), JSON.stringify(nextBanned)]
  );
  const updatedRoom = updatedRes.rows[0];

  // Auto-link invited @handle user into user_rooms as 'active' so the group appears in GET /api/rooms/mine
  if (linkedFeedUserId) {
    await pool.query(
      `INSERT INTO user_rooms (id, user_id, room_code, status)
       VALUES ($1, $2, $3, 'active')
       ON CONFLICT (user_id, LOWER(room_code))
       DO UPDATE SET status = 'active'`,
      [crypto.randomUUID(), linkedFeedUserId, updatedRoom.code_hash]
    );
  } else {
    // Re-invited/unbanned member: restore user_rooms status to 'active' if previously marked 'removed'
    await setUserRoomsStatusForMember(updatedRoom.code_hash, resolvedId, resolvedName, "active");
  }

  const meta = serializeGroupMeta(updatedRoom, callerAdminId, callerSender);
  const broadcastMeta = serializeGroupMeta(updatedRoom, "", "", false);

  io.to(room.id).emit("group_member_added", {
    room_id: room.id,
    memberId: resolvedId,
    memberName: resolvedName,
    ...broadcastMeta,
  });
  io.to(room.id).emit("group_updated", {
    room_id: room.id,
    ...broadcastMeta,
  });

  return { ok: true, meta };
}

async function executeSetGroupAdminRole(
  room,
  callerAdminId,
  callerSender,
  rawTargetId,
  rawTargetName,
  promote
) {
  if (!room || !room.is_group) {
    return { status: 404, error: "Group not found." };
  }
  if (!isRoomAdmin(room, callerAdminId, callerSender)) {
    return { status: 403, error: "Only a group admin can manage admin roles." };
  }

  const cleanTargetId = normalizeMemberId(rawTargetId || "");
  const cleanTargetName = normalizeSender(rawTargetName || "");
  if (!cleanTargetId && !cleanTargetName) {
    return { status: 400, error: "Target member not specified." };
  }

  const members = parseMembersList(room.members);
  const targetMember = members.find(
    (m) =>
      (cleanTargetId && m.id.toLowerCase() === cleanTargetId.toLowerCase()) ||
      (cleanTargetName && m.name.toLowerCase() === cleanTargetName.toLowerCase())
  );
  if (!targetMember) {
    return { status: 404, error: "Member not found in this group." };
  }

  const primaryAdmin = (resolveRoomAdminId(room) || "").toLowerCase();
  const creatorId = normalizeMemberId(room.creator_id || "").toLowerCase();
  const targetIdNorm = targetMember.id.toLowerCase();
  const targetNameNorm = targetMember.name.toLowerCase();

  if (!promote) {
    if (
      (primaryAdmin && (targetIdNorm === primaryAdmin || targetNameNorm === primaryAdmin)) ||
      (creatorId && (targetIdNorm === creatorId || targetNameNorm === creatorId))
    ) {
      return { status: 403, error: "Cannot demote the group creator or primary admin." };
    }
  }

  const currentAdminIds = parseAdminIdsList(room.admin_ids);
  let nextAdminIds;
  if (promote) {
    const alreadyAdmin = currentAdminIds.some(
      (a) => a.toLowerCase() === targetIdNorm || a.toLowerCase() === targetNameNorm
    );
    nextAdminIds = alreadyAdmin ? currentAdminIds : [...currentAdminIds, targetMember.id];
  } else {
    nextAdminIds = currentAdminIds.filter(
      (a) => a.toLowerCase() !== targetIdNorm && a.toLowerCase() !== targetNameNorm
    );
  }

  const updatedRes = await pool.query(
    `UPDATE rooms SET admin_ids = $2 WHERE id = $1 RETURNING ${ROOM_SELECT_COLS}`,
    [room.id, JSON.stringify(nextAdminIds)]
  );
  const updatedRoom = updatedRes.rows[0];
  const meta = serializeGroupMeta(updatedRoom, callerAdminId, callerSender);
  const broadcastMeta = serializeGroupMeta(updatedRoom, "", "", false);

  io.to(room.id).emit("group_updated", {
    room_id: room.id,
    ...broadcastMeta,
  });

  return { ok: true, meta };
}

async function executeRemoveGroupMember(
  room,
  callerAdminId,
  callerSender,
  rawTargetId,
  rawTargetName
) {
  if (!room || !room.is_group) {
    return { status: 404, error: "Group not found." };
  }
  const adminId = resolveRoomAdminId(room);
  if (!adminId || !isRoomAdmin(room, callerAdminId, callerSender)) {
    return { status: 403, error: "Only the group admin can remove members." };
  }

  const members = parseMembersList(room.members);
  const banned = parseBannedList(room.banned_members);

  const cleanTargetId = normalizeMemberId(rawTargetId || "");
  const cleanTargetName = normalizeSender(rawTargetName || "");
  const matchKeyId = cleanTargetId.toLowerCase();
  const matchKeyName = cleanTargetName.toLowerCase();

  const matchedMember = members.find(
    (m) =>
      (matchKeyId && (m.id.toLowerCase() === matchKeyId || m.name.toLowerCase() === matchKeyId)) ||
      (matchKeyName && (m.name.toLowerCase() === matchKeyName || m.id.toLowerCase() === matchKeyName))
  );

  const resolvedId = matchedMember?.id || cleanTargetId || cleanTargetName;
  const resolvedName = matchedMember?.name || cleanTargetName || cleanTargetId;

  if (!resolvedId && !resolvedName) {
    return { status: 400, error: "Target member not specified." };
  }
  if (
    resolvedId.toLowerCase() === adminId.toLowerCase() ||
    resolvedName.toLowerCase() === adminId.toLowerCase() ||
    (callerAdminId && resolvedId.toLowerCase() === callerAdminId.toLowerCase()) ||
    (callerSender && resolvedName.toLowerCase() === callerSender.toLowerCase())
  ) {
    return { status: 400, error: "The group admin cannot remove themselves." };
  }

  const nextMembers = members.filter(
    (m) =>
      m.id.toLowerCase() !== resolvedId.toLowerCase() &&
      m.name.toLowerCase() !== resolvedName.toLowerCase()
  );

  const alreadyBanned = banned.some(
    (b) =>
      b.id.toLowerCase() === resolvedId.toLowerCase() ||
      b.name.toLowerCase() === resolvedName.toLowerCase()
  );
  const nextBanned = alreadyBanned
    ? banned
    : [...banned, { id: resolvedId, name: resolvedName, banned_at: Date.now() }];

  const updatedRes = await pool.query(
    `UPDATE rooms SET members = $2, banned_members = $3 WHERE id = $1 RETURNING ${ROOM_SELECT_COLS}`,
    [room.id, JSON.stringify(nextMembers), JSON.stringify(nextBanned)]
  );
  const updatedRoom = updatedRes.rows[0];
  // Mark removed member as 'removed' in user_rooms so they cannot rejoin with the old code unless re-invited
  await setUserRoomsStatusForMember(updatedRoom.code_hash, resolvedId, resolvedName, "removed");
  const meta = serializeGroupMeta(updatedRoom, callerAdminId, callerSender);
  const broadcastMeta = serializeGroupMeta(updatedRoom, "", "", false);

  // Evict & disconnect all active sockets for the removed member in this room
  const roomSockets = await io.in(room.id).fetchSockets();
  for (const s of roomSockets) {
    const sUserId = String(s.data.userId || "").toLowerCase();
    const sSender = String(s.data.sender || "").toLowerCase();
    const sFeedUserId = String(s.data.feedUserId || "").toLowerCase();
    const isTarget =
      (resolvedId && (sUserId === resolvedId.toLowerCase() || sSender === resolvedId.toLowerCase() || sFeedUserId === resolvedId.toLowerCase())) ||
      (resolvedName && (sSender === resolvedName.toLowerCase() || sUserId === resolvedName.toLowerCase()));
    if (isTarget) {
      if (s.data.feedUserId && updatedRoom.code_hash) {
        await setUserRoomsStatusForMember(
          updatedRoom.code_hash,
          s.data.feedUserId,
          "",
          "removed"
        );
      }
      s.leave(room.id);
      removeSocketPresence(room.id, s.id);
      s.data.roomId = null;
      s.emit("group_removed", {
        room_id: room.id,
        groupName: updatedRoom.group_name,
        reason: "You have been removed from this group by the admin.",
      });
      setTimeout(() => {
        try {
          s.disconnect(true);
        } catch (_) {}
      }, 200);
    }
  }

  const presence = getPresenceSnapshot(room.id);
  io.to(room.id).emit("group_member_removed", {
    room_id: room.id,
    memberId: resolvedId,
    memberName: resolvedName,
    ...broadcastMeta,
  });
  io.to(room.id).emit("group_updated", {
    room_id: room.id,
    ...broadcastMeta,
  });
  io.to(room.id).emit("presence_update", presence);

  return { ok: true, meta };
}

async function executeDeleteGroup(room, callerAdminId, callerSender = "") {
  if (!room || !room.is_group) {
    return { status: 404, error: "Group not found." };
  }
  if (!isRoomAdmin(room, callerAdminId, callerSender)) {
    return { status: 403, error: "Only the group admin can delete this group." };
  }

  const client = await pool.connect();
  let mediaKeys = [];
  try {
    await client.query("BEGIN");
    const msgMedia = await client.query(
      `SELECT media_key FROM messages WHERE room_id = $1 AND media_key IS NOT NULL`,
      [room.id]
    );
    const stickerMedia = await client.query(
      `SELECT media_key FROM stickers WHERE room_id = $1 AND media_key IS NOT NULL`,
      [room.id]
    );
    mediaKeys = [
      ...msgMedia.rows.map((r) => r.media_key),
      ...stickerMedia.rows.map((r) => r.media_key),
    ];

    // Permanently delete the group row (cascades messages, notes/pins, and stickers atomically)
    await client.query(`DELETE FROM rooms WHERE id = $1`, [room.id]);
    if (room.code_hash) {
      await client.query(`DELETE FROM user_rooms WHERE LOWER(room_code) = LOWER($1)`, [room.code_hash]);
    }
    await client.query("COMMIT");
  } catch (err) {
    await client.query("ROLLBACK").catch(() => {});
    throw err;
  } finally {
    client.release();
  }

  for (const key of mediaKeys) deleteR2ObjectSafe(key);

  // Notify and disconnect all connected members in this group
  const roomSockets = await io.in(room.id).fetchSockets();
  for (const s of roomSockets) {
    s.leave(room.id);
    removeSocketPresence(room.id, s.id);
    s.data.roomId = null;
    s.emit("group_deleted", {
      room_id: room.id,
      groupName: room.group_name,
      reason: "This group was permanently deleted by the admin.",
    });
    setTimeout(() => {
      try {
        s.disconnect(true);
      } catch (_) {}
    }, 200);
  }
  roomPresence.delete(room.id);

  return { ok: true };
}

async function executeLeaveGroup(room, userId, sender, activeSocket) {
  if (!room || !room.is_group) {
    return { status: 404, error: "Group not found." };
  }

  const cleanId = normalizeMemberId(userId || "") || sender;
  const cleanName = normalizeSender(sender || "") || cleanId;
  const members = parseMembersList(room.members);
  const nextMembers = members.filter(
    (m) =>
      m.id.toLowerCase() !== cleanId.toLowerCase() &&
      m.name.toLowerCase() !== cleanName.toLowerCase()
  );

  const updatedRes = await pool.query(
    `UPDATE rooms SET members = $2 WHERE id = $1 RETURNING ${ROOM_SELECT_COLS}`,
    [room.id, JSON.stringify(nextMembers)]
  );
  const updatedRoom = updatedRes.rows[0];
  await setUserRoomsStatusForMember(updatedRoom.code_hash, cleanId, cleanName, "left");
  const meta = serializeGroupMeta(updatedRoom, cleanId, cleanName);
  const broadcastMeta = serializeGroupMeta(updatedRoom, "", "", false);

  if (activeSocket) {
    activeSocket.leave(room.id);
    removeSocketPresence(room.id, activeSocket.id);
    activeSocket.to(room.id).emit("typing", { sender: cleanName, isTyping: false });
    activeSocket.data.roomId = null;
  } else {
    const roomSockets = await io.in(room.id).fetchSockets();
    for (const s of roomSockets) {
      const sUserId = String(s.data.userId || "").toLowerCase();
      const sSender = String(s.data.sender || "").toLowerCase();
      if (sUserId === cleanId.toLowerCase() || sSender === cleanName.toLowerCase()) {
        s.leave(room.id);
        removeSocketPresence(room.id, s.id);
        s.data.roomId = null;
      }
    }
  }

  const presence = getPresenceSnapshot(room.id);
  io.to(room.id).emit("group_member_left", {
    room_id: room.id,
    memberId: cleanId,
    memberName: cleanName,
    ...broadcastMeta,
  });
  io.to(room.id).emit("group_updated", {
    room_id: room.id,
    ...broadcastMeta,
  });
  io.to(room.id).emit("presence_update", presence);

  return { ok: true, meta };
}

// ---------- Socket.IO Real-Time Room Events (Isolated Per Room, Multi-Member & Groups) ----------
io.on("connection", (socket) => {
  socket.data.roomId = null;
  socket.data.sender = null;
  socket.data.memberName = null;
  socket.data.userId = null;

  socket.on("create_room", async (payload, ack) => {
    try {
      const codeHash = extractRoomKey(payload, null);
      if (!isValidHash(codeHash)) {
        if (typeof ack === "function") ack({ error: "Invalid secret code hash.", status: 400 });
        return;
      }

      const created = await createOneOnOneRoomStrict(codeHash);
      if (created.conflict) {
        if (typeof ack === "function") {
          ack({
            error: DUPLICATE_ROOM_CODE_ERROR,
            code: "ROOM_EXISTS",
            status: 409,
          });
        }
        return;
      }

      const room = created.room;
      const sockToken = extractAuthTokenFromSocket(socket, payload);
      if (sockToken) {
        const authUser = await resolveFeedUserByToken(sockToken).catch(() => null);
        if (authUser) {
          socket.data.feedUserId = authUser.id;
          await linkUserToRoom(authUser.id, room.code_hash).catch(() => {});
        }
      }
      if (typeof ack === "function") {
        ack({ ok: true, room_id: room.id, ...serializeGroupMeta(room) });
      }
    } catch (err) {
      console.error("create_room error:", err);
      if (typeof ack === "function") ack({ error: "Unable to create room." });
    }
  });

  socket.on("create_group", async (payload, ack) => {
    try {
      const codeHash = extractRoomKey(payload, null);
      const groupName = normalizeGroupName(payload?.groupName || payload?.group_name || "");
      const creatorId = normalizeMemberId(
        payload?.adminId ||
          payload?.admin_id ||
          payload?.creatorId ||
          payload?.creator_id ||
          payload?.userId ||
          payload?.sender ||
          ""
      );
      const creatorName = normalizeSender(
        payload?.sender || payload?.creatorName || payload?.memberName || creatorId
      );
      if (!isValidHash(codeHash) || !groupName || !creatorId || !creatorName) {
        if (typeof ack === "function") ack({ error: "Invalid group creation payload.", status: 400 });
        return;
      }

      const existing = await findRoomByHash(codeHash);
      if (existing) {
        if (typeof ack === "function") {
          ack({
            error: DUPLICATE_ROOM_CODE_ERROR,
            code: "ROOM_EXISTS",
            status: 409,
          });
        }
        return;
      }

      const newId = crypto.randomUUID();
      const initialMembers = [{ id: creatorId, name: creatorName, joined_at: Date.now() }];
      let inserted;
      try {
        inserted = await pool.query(
          `INSERT INTO rooms (id, code_hash, is_group, group_name, creator_id, admin_id, members, banned_members)
           VALUES ($1, $2, TRUE, $3, $4, $4, $5, '[]'::jsonb)
           RETURNING ${ROOM_SELECT_COLS}`,
          [newId, codeHash, groupName, creatorId, JSON.stringify(initialMembers)]
        );
      } catch (insertErr) {
        if (insertErr && insertErr.code === "23505") {
          if (typeof ack === "function") {
            ack({
              error: DUPLICATE_ROOM_CODE_ERROR,
              code: "ROOM_EXISTS",
              status: 409,
            });
          }
          return;
        }
        throw insertErr;
      }
      const room = inserted.rows[0];
      const sockToken = extractAuthTokenFromSocket(socket, payload);
      if (sockToken) {
        const authUser = await resolveFeedUserByToken(sockToken).catch(() => null);
        if (authUser) {
          socket.data.feedUserId = authUser.id;
          await linkUserToRoom(authUser.id, room.code_hash).catch(() => {});
        }
      }
      if (typeof ack === "function") {
        ack({ ok: true, room_id: room.id, ...serializeGroupMeta(room, creatorId, creatorName) });
      }
    } catch (err) {
      console.error("create_group error:", err);
      if (typeof ack === "function") ack({ error: "Unable to create group." });
    }
  });

  socket.on("join_room", async (payload, ack) => {
    try {
      const codeHash = extractRoomKey(payload, null);
      const sender = normalizeSender(payload?.sender || payload?.memberName);
      const memberName = normalizeSender(payload?.memberName || sender) || sender;
      const userId = normalizeMemberId(payload?.userId || payload?.memberId || payload?.creatorId || "") || sender;
      const requireExisting = Boolean(payload?.isGroup || payload?.requireExisting);

      if (!isValidHash(codeHash) || !sender) {
        if (typeof ack === "function") ack({ error: "Invalid room join." });
        return;
      }

      let room = requireExisting
        ? await findRoomByHash(codeHash)
        : await getOrCreateRoom(codeHash);

      if (!room) {
        if (typeof ack === "function") {
          ack({ error: "Group does not exist or has been deleted.", code: "GROUP_NOT_FOUND" });
        }
        return;
      }

      if (room.is_group && isMemberBanned(room, userId, sender)) {
        if (typeof ack === "function") {
          ack({ error: "You have been removed from this group.", code: "BANNED" });
        }
        return;
      }

      // Auto-link room in user_rooms when socket carries a Feed profile auth token
      const sockToken = extractAuthTokenFromSocket(socket, payload);
      if (sockToken) {
        const authUser = await resolveFeedUserByToken(sockToken).catch(() => null);
        if (authUser) {
          socket.data.feedUserId = authUser.id;
          if (
            room.is_group &&
            (isMemberBanned(room, authUser.id, authUser.handle) ||
              isMemberBanned(room, authUser.id, authUser.display_name))
          ) {
            if (typeof ack === "function") {
              ack({ error: "You have been removed from this group.", code: "BANNED", status: 403 });
            }
            return;
          }
          const link = await linkUserToRoom(authUser.id, room.code_hash);
          if (link.blocked) {
            if (typeof ack === "function") {
              ack({ error: "You have been removed from this group.", code: "BANNED", status: 403 });
            }
            return;
          }
        }
      }

      // Leave previous room cleanly if switching rooms (e.g., after Change Secret Code)
      if (socket.data.roomId) {
        const prevRoomId = socket.data.roomId;
        const prevSender = socket.data.sender;
        socket.leave(prevRoomId);
        removeSocketPresence(prevRoomId, socket.id);
        socket.to(prevRoomId).emit("typing", {
          sender: prevSender,
          isTyping: false,
        });
        const prevPresence = getPresenceSnapshot(prevRoomId);
        io.to(prevRoomId).emit("presence_update", prevPresence);
      }

      // Track member in group metadata if this is a group room
      let groupMembersChanged = false;
      if (room.is_group) {
        const upserted = upsertGroupMember(room, userId, memberName);
        if (upserted.changed) {
          groupMembersChanged = true;
          const updatedRes = await pool.query(
            `UPDATE rooms SET members = $2 WHERE id = $1 RETURNING ${ROOM_SELECT_COLS}`,
            [room.id, JSON.stringify(upserted.members)]
          );
          room = updatedRes.rows[0];
        }
      }

      socket.data.roomId = room.id;
      socket.data.sender = sender;
      socket.data.memberName = memberName;
      socket.data.userId = userId;
      socket.join(room.id);
      addSocketPresence(room.id, socket.id, sender, memberName, userId);

      const now = Date.now();
      const nextLastSeen = { ...(room.last_seen || {}), [sender]: now };
      await pool.query(`UPDATE rooms SET last_seen = $2 WHERE id = $1`, [
        room.id,
        JSON.stringify(nextLastSeen),
      ]);

      const presencePayload = {
        ...getPresenceSnapshot(room.id),
        last_seen: nextLastSeen,
      };
      io.to(room.id).emit("presence_update", presencePayload);

      if (groupMembersChanged) {
        io.to(room.id).emit("group_updated", {
          room_id: room.id,
          ...serializeGroupMeta(room, "", "", false),
        });
      }

      if (typeof ack === "function") {
        ack({
          ok: true,
          room_id: room.id,
          ...presencePayload,
          ...serializeGroupMeta(room, userId, sender),
        });
      }
    } catch (err) {
      console.error("join_room error:", err);
      if (typeof ack === "function") ack({ error: "Unable to join room." });
    }
  });

  socket.on("add_member", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const callerAdminId = normalizeMemberId(socket.data.userId || "");
      const callerSender = normalizeSender(socket.data.sender || "");
      const targetId = normalizeMemberId(
        payload?.targetId || payload?.targetUserId || payload?.memberId || ""
      );
      const targetName = normalizeSender(
        payload?.targetName || payload?.memberName || payload?.name || ""
      );
      if (!roomId || (!callerAdminId && !callerSender) || (!targetId && !targetName)) {
        if (typeof ack === "function") ack({ error: "Invalid add_member request.", status: 400 });
        return;
      }

      const room = await findRoomById(roomId);
      const result = await executeAddGroupMember(room, callerAdminId, callerSender, targetId, targetName);
      if (result.error) {
        if (typeof ack === "function") ack({ error: result.error, status: result.status || 400 });
        return;
      }
      if (typeof ack === "function") ack({ ok: true, ...result.meta });
    } catch (err) {
      console.error("add_member error:", err);
      if (typeof ack === "function") ack({ error: "Unable to add member." });
    }
  });

  socket.on("remove_member", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const callerAdminId = normalizeMemberId(socket.data.userId || "");
      const callerSender = normalizeSender(socket.data.sender || "");
      const targetId = normalizeMemberId(
        payload?.targetId || payload?.targetUserId || payload?.memberId || ""
      );
      const targetName = normalizeSender(
        payload?.targetName || payload?.memberName || payload?.targetMember || ""
      );
      if (!roomId || (!callerAdminId && !callerSender) || (!targetId && !targetName)) {
        if (typeof ack === "function") ack({ error: "Invalid remove_member request.", status: 400 });
        return;
      }

      const room = await findRoomById(roomId);
      const result = await executeRemoveGroupMember(room, callerAdminId, callerSender, targetId, targetName);
      if (result.error) {
        if (typeof ack === "function") ack({ error: result.error, status: result.status || 400 });
        return;
      }
      if (typeof ack === "function") ack({ ok: true, ...result.meta });
    } catch (err) {
      console.error("remove_member error:", err);
      if (typeof ack === "function") ack({ error: "Unable to remove member." });
    }
  });

  socket.on("delete_group", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const callerAdminId = normalizeMemberId(socket.data.userId || "");
      const callerSender = normalizeSender(socket.data.sender || "");
      if (!roomId || (!callerAdminId && !callerSender)) {
        if (typeof ack === "function") ack({ error: "Invalid delete_group request.", status: 400 });
        return;
      }

      const room = await findRoomById(roomId);
      const result = await executeDeleteGroup(room, callerAdminId, callerSender);
      if (result.error) {
        if (typeof ack === "function") ack({ error: result.error, status: result.status || 400 });
        return;
      }
      if (typeof ack === "function") ack({ ok: true });
    } catch (err) {
      console.error("delete_group error:", err);
      if (typeof ack === "function") ack({ error: "Unable to delete group." });
    }
  });

  socket.on("leave_group", async (_payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const userId = socket.data.userId || socket.data.sender;
      const sender = socket.data.sender;
      if (!roomId || !sender) {
        if (typeof ack === "function") ack({ error: "Not in a group." });
        return;
      }

      const room = await findRoomById(roomId);
      if (!room || !room.is_group) {
        // Gracefully leave room even if called on a non-group room
        socket.leave(roomId);
        removeSocketPresence(roomId, socket.id);
        socket.data.roomId = null;
        if (typeof ack === "function") ack({ ok: true });
        return;
      }

      const result = await executeLeaveGroup(room, userId, sender, socket);
      if (result.error) {
        if (typeof ack === "function") ack({ error: result.error });
        return;
      }
      if (typeof ack === "function") ack({ ok: true });
    } catch (err) {
      console.error("leave_group error:", err);
      if (typeof ack === "function") ack({ error: "Unable to leave group." });
    }
  });

  socket.on("send_message", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const sender = socket.data.sender;
      if (!roomId || !isValidSender(sender)) {
        if (typeof ack === "function") ack({ error: "Not in a room." });
        return;
      }

      const {
        type = "text",
        ciphertext = "",
        iv = "",
        media_key = null,
        mime_type = null,
        duration = null,
        game = null,
        game_state = null,
      } = payload || {};

      if (!VALID_TYPES.has(type)) {
        if (typeof ack === "function") ack({ error: "Invalid message type." });
        return;
      }

      const cleanMediaKey =
        media_key && mediaKeyBelongsToRoom(media_key, roomId)
          ? media_key
          : null;

      const msgId = crypto.randomUUID();
      const inserted = await pool.query(
        `INSERT INTO messages (
           id, room_id, sender, type, ciphertext, iv,
           media_key, mime_type, duration, game, game_state
         ) VALUES (
           $1, $2, $3, $4, $5, $6,
           $7, $8, $9, $10, $11
         ) RETURNING *`,
        [
          msgId,
          roomId,
          sender,
          type,
          String(ciphertext || ""),
          String(iv || ""),
          cleanMediaKey,
          mime_type ? String(mime_type).slice(0, 128) : null,
          typeof duration === "number"
            ? Math.max(0, Math.min(type === "voice" ? 25 : 3600, Math.round(duration)))
            : null,
          VALID_GAMES.has(game) ? game : null,
          game_state && typeof game_state === "object"
            ? JSON.stringify(game_state)
            : null,
        ]
      );

      const message = serializeMessage(inserted.rows[0]);
      io.to(roomId).emit("send_message", message);
      if (typeof ack === "function") ack({ ok: true, message });
    } catch (err) {
      console.error("send_message error:", err);
      if (typeof ack === "function") ack({ error: "Failed to send message." });
    }
  });

  socket.on("edit_message", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const sender = socket.data.sender;
      const { id, ciphertext, iv } = payload || {};
      if (
        !roomId ||
        !isValidSender(sender) ||
        !UUID_RE.test(id || "") ||
        typeof ciphertext !== "string" ||
        typeof iv !== "string"
      ) {
        if (typeof ack === "function") ack({ error: "Invalid edit request." });
        return;
      }

      const updated = await pool.query(
        `UPDATE messages
         SET ciphertext = $4, iv = $5, edited_at = NOW()
         WHERE id = $1 AND room_id = $2 AND sender = $3
         RETURNING *`,
        [id, roomId, sender, ciphertext, iv]
      );
      if (updated.rows.length === 0) {
        if (typeof ack === "function") ack({ error: "Message not found." });
        return;
      }

      const message = serializeMessage(updated.rows[0]);
      io.to(roomId).emit("edit_message", message);
      if (typeof ack === "function") ack({ ok: true, message });
    } catch (err) {
      console.error("edit_message error:", err);
      if (typeof ack === "function") ack({ error: "Failed to edit message." });
    }
  });

  socket.on("unsend_message", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const sender = socket.data.sender;
      const { id } = payload || {};
      if (!roomId || !isValidSender(sender) || !UUID_RE.test(id || "")) {
        if (typeof ack === "function") ack({ error: "Invalid unsend request." });
        return;
      }

      const deleted = await pool.query(
        `DELETE FROM messages
         WHERE id = $1 AND room_id = $2 AND sender = $3
         RETURNING id, media_key`,
        [id, roomId, sender]
      );
      if (deleted.rows.length === 0) {
        if (typeof ack === "function") ack({ error: "Message not found." });
        return;
      }

      if (deleted.rows[0].media_key) {
        deleteR2ObjectSafe(deleted.rows[0].media_key);
      }

      io.to(roomId).emit("unsend_message", { id });
      if (typeof ack === "function") ack({ ok: true });
    } catch (err) {
      console.error("unsend_message error:", err);
      if (typeof ack === "function") ack({ error: "Failed to unsend message." });
    }
  });

  socket.on("reaction_update", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const sender = socket.data.sender;
      const { id, reaction } = payload || {};
      if (!roomId || !isValidSender(sender) || !UUID_RE.test(id || "")) {
        if (typeof ack === "function") ack({ error: "Invalid reaction." });
        return;
      }

      const existing = await pool.query(
        `SELECT reactions FROM messages WHERE id = $1 AND room_id = $2`,
        [id, roomId]
      );
      if (existing.rows.length === 0) {
        if (typeof ack === "function") ack({ error: "Message not found." });
        return;
      }

      const nextReactions = { ...(existing.rows[0].reactions || {}) };
      if (reaction && VALID_REACTIONS.has(reaction)) {
        nextReactions[sender] = reaction;
      } else {
        delete nextReactions[sender];
      }

      await pool.query(
        `UPDATE messages SET reactions = $3 WHERE id = $1 AND room_id = $2`,
        [id, roomId, JSON.stringify(nextReactions)]
      );

      io.to(roomId).emit("reaction_update", { id, reactions: nextReactions });
      if (typeof ack === "function") ack({ ok: true, reactions: nextReactions });
    } catch (err) {
      console.error("reaction_update error:", err);
      if (typeof ack === "function") ack({ error: "Failed to update reaction." });
    }
  });

  socket.on("game_update", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const { id, state } = payload || {};
      if (
        !roomId ||
        !UUID_RE.test(id || "") ||
        !state ||
        typeof state !== "object"
      ) {
        if (typeof ack === "function") ack({ error: "Invalid game update." });
        return;
      }

      const updated = await pool.query(
        `UPDATE messages
         SET game_state = $3
         WHERE id = $1 AND room_id = $2 AND type = 'game'
         RETURNING id, game_state`,
        [id, roomId, JSON.stringify(state)]
      );
      if (updated.rows.length === 0) {
        if (typeof ack === "function") ack({ error: "Game not found." });
        return;
      }

      io.to(roomId).emit("game_update", {
        id,
        game_state: updated.rows[0].game_state,
      });
      if (typeof ack === "function") ack({ ok: true });
    } catch (err) {
      console.error("game_update error:", err);
      if (typeof ack === "function") ack({ error: "Failed to update game." });
    }
  });

  socket.on("typing", (payload) => {
    const roomId = socket.data.roomId;
    const sender = socket.data.sender;
    if (!roomId || !isValidSender(sender)) return;
    socket.to(roomId).emit("typing", {
      sender,
      isTyping: Boolean(payload && payload.isTyping),
    });
  });

  socket.on("delivered", (payload) => {
    const roomId = socket.data.roomId;
    const sender = socket.data.sender;
    if (!roomId || !isValidSender(sender)) return;
    const ts = Number(payload && payload.ts) || Date.now();
    const messageId = payload && UUID_RE.test(payload.id || "") ? payload.id : null;
    socket.to(roomId).emit("delivered", {
      sender,
      id: messageId,
      ts,
    });
  });

  socket.on("mood_update", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const sender = socket.data.sender;
      if (!roomId || !isValidSender(sender)) {
        if (typeof ack === "function") ack({ error: "Not in a room." });
        return;
      }
      const { ciphertext = null, iv = null } = payload || {};
      const roomRes = await pool.query(`SELECT moods FROM rooms WHERE id = $1`, [roomId]);
      if (roomRes.rows.length === 0) {
        if (typeof ack === "function") ack({ error: "Room not found." });
        return;
      }
      const nextMoods = { ...(roomRes.rows[0].moods || {}) };
      if (ciphertext && iv) {
        nextMoods[sender] = { ciphertext: String(ciphertext), iv: String(iv) };
      } else {
        delete nextMoods[sender];
      }
      await pool.query(`UPDATE rooms SET moods = $2 WHERE id = $1`, [
        roomId,
        JSON.stringify(nextMoods),
      ]);
      io.to(roomId).emit("mood_updated", { moods: nextMoods });
      if (typeof ack === "function") ack({ ok: true, moods: nextMoods });
    } catch (err) {
      console.error("mood_update error:", err);
      if (typeof ack === "function") ack({ error: "Unable to update mood." });
    }
  });

  socket.on("pin_message", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const sender = socket.data.sender;
      const { ciphertext, iv } = payload || {};
      if (
        !roomId ||
        !isValidSender(sender) ||
        typeof ciphertext !== "string" ||
        typeof iv !== "string" ||
        !ciphertext ||
        !iv
      ) {
        if (typeof ack === "function") ack({ error: "Invalid pin payload." });
        return;
      }
      const noteId = crypto.randomUUID();
      const inserted = await pool.query(
        `INSERT INTO notes (id, room_id, ciphertext, iv, done, by_sender)
         VALUES ($1, $2, $3, $4, FALSE, $5)
         RETURNING *`,
        [noteId, roomId, ciphertext, iv, sender]
      );
      const note = serializeNote(inserted.rows[0]);
      io.to(roomId).emit("note_created", note);
      if (typeof ack === "function") ack({ ok: true, note });
    } catch (err) {
      console.error("pin_message error:", err);
      if (typeof ack === "function") ack({ error: "Unable to pin message." });
    }
  });

  socket.on("unpin_message", async (payload, ack) => {
    try {
      const roomId = socket.data.roomId;
      const sender = socket.data.sender;
      const { id } = payload || {};
      if (!roomId || !isValidSender(sender) || !UUID_RE.test(id || "")) {
        if (typeof ack === "function") ack({ error: "Invalid unpin request." });
        return;
      }
      await pool.query(`DELETE FROM notes WHERE id = $1 AND room_id = $2`, [
        id,
        roomId,
      ]);
      io.to(roomId).emit("note_deleted", { id });
      if (typeof ack === "function") ack({ ok: true });
    } catch (err) {
      console.error("unpin_message error:", err);
      if (typeof ack === "function") ack({ error: "Unable to unpin message." });
    }
  });

  socket.on("seen", async (payload) => {
    try {
      const roomId = socket.data.roomId;
      const sender = socket.data.sender;
      const ts = Number(payload && payload.ts);
      if (!roomId || !isValidSender(sender) || !Number.isFinite(ts) || ts <= 0) {
        return;
      }

      const roomRes = await pool.query(
        `SELECT receipts FROM rooms WHERE id = $1`,
        [roomId]
      );
      if (roomRes.rows.length === 0) return;

      const nextReceipts = { ...(roomRes.rows[0].receipts || {}), [sender]: ts };
      await pool.query(`UPDATE rooms SET receipts = $2 WHERE id = $1`, [
        roomId,
        JSON.stringify(nextReceipts),
      ]);

      await pool.query(
        `UPDATE messages
         SET seen_at = COALESCE(seen_at, NOW())
         WHERE room_id = $1 AND sender <> $2 AND created_at <= to_timestamp($3 / 1000.0)`,
        [roomId, sender, ts]
      );

      io.to(roomId).emit("seen", { sender, ts, receipts: nextReceipts });
    } catch (err) {
      console.error("seen error:", err);
    }
  });

  socket.on("purr_shake", () => {
    const roomId = socket.data.roomId;
    const sender = socket.data.sender;
    if (!roomId || !isValidSender(sender)) return;
    socket.to(roomId).emit("purr_shake", {
      by: sender,
      at: Date.now(),
    });
  });

  socket.on("disconnect", async () => {
    const roomId = socket.data.roomId;
    const sender = socket.data.sender;
    if (!roomId || !isValidSender(sender)) return;

    removeSocketPresence(roomId, socket.id);
    const presence = getPresenceSnapshot(roomId);
    socket.to(roomId).emit("typing", { sender, isTyping: false });

    try {
      const roomRes = await pool.query(
        `SELECT last_seen FROM rooms WHERE id = $1`,
        [roomId]
      );
      const nextLastSeen = {
        ...((roomRes.rows[0] && roomRes.rows[0].last_seen) || {}),
        [sender]: Date.now(),
      };
      await pool.query(`UPDATE rooms SET last_seen = $2 WHERE id = $1`, [
        roomId,
        JSON.stringify(nextLastSeen),
      ]);
      io.to(roomId).emit("presence_update", {
        ...presence,
        last_seen: nextLastSeen,
      });
    } catch (_) {
      io.to(roomId).emit("presence_update", presence);
    }
  });
});

// ---------- Startup ----------
async function start() {
  if (process.env.DATABASE_URL) {
    await initDb();
    console.log("PostgreSQL tables ready.");
    await cleanupEmptyOneOnOneRooms();
    const cleanupTimer = setInterval(() => {
      cleanupEmptyOneOnOneRooms();
    }, EMPTY_ROOM_CLEANUP_INTERVAL_MS);
    if (typeof cleanupTimer.unref === "function") {
      cleanupTimer.unref();
    }
  } else {
    console.warn(
      "WARNING: DATABASE_URL is not set. Set DATABASE_URL before accepting room requests."
    );
  }

  server.listen(PORT, () => {
    console.log(`Purrs server listening on port ${PORT} (R2: ${hasR2 ? "enabled" : "disabled"})`);
    if (hasR2) {
      console.log(
        `R2 storage ready — endpoint hostname: ${r2EndpointHost}, bucket: ${r2Bucket}`
      );
    } else if (
      process.env.R2_ENDPOINT ||
      process.env.R2_ACCOUNT_ID ||
      process.env.R2_BUCKET_NAME ||
      process.env.R2_BUCKET
    ) {
      console.warn(
        `WARNING: R2 partially configured (endpoint hostname: ${r2EndpointHost || "missing/invalid"}, bucket set: ${Boolean(r2Bucket)}, keys set: ${Boolean(r2AccessKeyId && r2SecretAccessKey)})`
      );
    }
  });
}

start().catch((err) => {
  console.error("Failed to start server:", err);
  process.exit(1);
});
