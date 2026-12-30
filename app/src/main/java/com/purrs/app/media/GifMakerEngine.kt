package com.purrs.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ColorSpace
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

data class GifExpression(
    val id: String,
    val label: String,
    val emoji: String,
)

/**
 * 1-to-1 Kotlin port of Purrs web gif-maker.js:
 * Renders all 12 animated expressions (motion + color filter + particles/overlays)
 * and encodes a real looping GIF89a ByteArray via GifEncoder.
 */
object GifMakerEngine {

    const val PREVIEW_MAX_DIM = 240
    const val EXPORT_MAX_DIM = 280
    const val DEFAULT_FRAME_COUNT = 12
    const val DEFAULT_DELAY_CS = 9
    const val PREVIEW_LOOP_MS = 1150L

    val EXPRESSIONS: List<GifExpression> = listOf(
        GifExpression("shocked", "Shocked", "😱"),
        GifExpression("disappointed", "Disappointed", "😞"),
        GifExpression("happy", "Happy", "😊"),
        GifExpression("love", "Love / Blush", "🥰"),
        GifExpression("judging", "Judging", "🤨"),
        GifExpression("angry", "Angry", "😡"),
        GifExpression("crying", "Crying", "😭"),
        GifExpression("laughing", "Laughing", "😂"),
        GifExpression("confused", "Confused", "🤔"),
        GifExpression("sleepy", "Sleepy", "😴"),
        GifExpression("hyped", "Hyped", "🎉"),
        GifExpression("shy", "Shy", "😳"),
    )

    private val CONFETTI_COLORS = intArrayOf(
        Color.parseColor("#ff5c7a"),
        Color.parseColor("#ffde59"),
        Color.parseColor("#4ade80"),
        Color.parseColor("#38bdf8"),
        Color.parseColor("#a78bfa"),
        Color.parseColor("#ff9500"),
    )

    private val BG_COLOR = Color.parseColor("#181817")

    suspend fun loadSourceBitmap(
        context: Context,
        uri: Uri,
        maxDim: Int = EXPORT_MAX_DIM,
    ): Bitmap = withContext(Dispatchers.IO) {
        ImageProcessor.decodeNormalizedBitmap(
            context = context,
            uri = uri,
            maxDimension = maxDim,
            preserveAlpha = false,
        )
    }

    fun computeTargetDimensions(srcW: Int, srcH: Int, maxDim: Int): Pair<Int, Int> {
        val safeW = max(1, srcW)
        val safeH = max(1, srcH)
        return if (safeW >= safeH) {
            val h = max(64, ((safeH.toFloat() * maxDim) / safeW.toFloat()).roundToInt())
            maxDim to h
        } else {
            val w = max(64, ((safeW.toFloat() * maxDim) / safeH.toFloat()).roundToInt())
            w to maxDim
        }
    }

    suspend fun encodeExpressionGif(
        source: Bitmap,
        exprId: String,
        maxDim: Int = EXPORT_MAX_DIM,
        frameCount: Int = DEFAULT_FRAME_COUNT,
        delayCs: Int = DEFAULT_DELAY_CS,
    ): ByteArray = withContext(Dispatchers.Default) {
        val (w, h) = computeTargetDimensions(source.width, source.height, maxDim)
        val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
        val frameBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888, false, srgb)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            frameBitmap.gainmap = null
        }
        val canvas = Canvas(frameBitmap)

        try {
            val frames = ArrayList<IntArray>(frameCount)
            for (i in 0 until frameCount) {
                val t = i.toFloat() / frameCount.toFloat()
                renderExpressionFrame(canvas, source, w, h, exprId, t)
                val pixels = IntArray(w * h)
                frameBitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                frames.add(pixels)
            }
            GifEncoder.encodeAnimatedGif(frames, w, h, delayCs)
        } finally {
            frameBitmap.recycle()
        }
    }

    fun renderExpressionFrame(
        canvas: Canvas,
        source: Bitmap,
        w: Int,
        h: Int,
        exprId: String,
        t: Float,
    ) {
        val wf = w.toFloat()
        val hf = h.toFloat()
        val tau = (PI * 2.0).toFloat()

        canvas.save()
        canvas.drawColor(BG_COLOR)

        var scale = 1f
        var tx = 0f
        var ty = 0f
        var rotRad = 0f
        var contrast = 1f
        var brightness = 1f
        var saturate = 1f
        var grayscale = 0f

        when (exprId) {
            "shocked" -> {
                val burst = min(1f, t * 3.2f)
                val easeOut = 1f - (1f - burst).toDouble().pow(3.0).toFloat()
                scale = 1.0f + 0.24f * easeOut
                tx = sin(t * tau * 6f) * 4.5f
                ty = cos(t * tau * 5f) * 3f
                brightness = if (t < 0.2f) 1.28f else 1.06f
                contrast = 1.22f
            }
            "disappointed" -> {
                scale = 1.14f - 0.12f * sin(t * PI.toFloat())
                grayscale = 0.75f
                contrast = 0.95f
                brightness = 0.92f
            }
            "happy" -> {
                ty = -abs(sin(t * tau * 2f)) * 12f
                rotRad = sin(t * tau * 2f) * 0.06f
                scale = 1.04f + abs(sin(t * tau * 2f)) * 0.04f
                brightness = 1.1f
                saturate = 1.18f
            }
            "love" -> {
                val beat = max(0f, sin(t * tau * 2f)).toDouble().pow(3.0).toFloat()
                scale = 1.02f + beat * 0.09f
                saturate = 1.16f
                brightness = 1.06f
            }
            "judging" -> {
                val ramp = sin(t * PI.toFloat())
                scale = 1.02f + 0.28f * ramp
                contrast = 1.08f
                saturate = 0.88f
            }
            "angry" -> {
                scale = 1.08f
                tx = sin(t * tau * 8f) * 5f
                ty = cos(t * tau * 7f) * 3.5f
                contrast = 1.18f
                saturate = 1.3f
            }
            "crying" -> {
                scale = 1.06f
                rotRad = sin(t * tau * 4f) * 0.05f
                tx = sin(t * tau * 6f) * 3f
                saturate = 0.7f
                brightness = 0.92f
            }
            "laughing" -> {
                ty = -abs(sin(t * tau * 3f)) * 10f
                rotRad = sin(t * tau * 3f) * 0.09f
                scale = 1.05f + abs(sin(t * tau * 3f)) * 0.05f
                brightness = 1.08f
                saturate = 1.15f
            }
            "confused" -> {
                rotRad = sin(t * tau) * 0.11f
                ty = sin(t * tau * 2f) * 4f
                scale = 1.05f
            }
            "sleepy" -> {
                scale = 1.02f + sin(t * tau) * 0.03f
                rotRad = sin(t * tau) * 0.04f
                brightness = 0.78f + 0.14f * cos(t * tau)
                saturate = 0.85f
            }
            "hyped" -> {
                val pulse = abs(sin(t * tau * 2f))
                scale = 1.02f + pulse * 0.11f
                ty = -pulse * 8f
                brightness = 1.12f
                saturate = 1.24f
            }
            "shy" -> {
                scale = 0.99f + sin(t * tau) * 0.025f
                rotRad = -0.04f + sin(t * tau) * 0.025f
                brightness = 1.04f
                saturate = 1.08f
            }
        }

        // Draw transformed base image with color filter
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val filter = buildColorFilter(contrast, brightness, saturate, grayscale)
        if (filter != null) imgPaint.colorFilter = filter

        canvas.save()
        canvas.translate(wf / 2f + tx, hf / 2f + ty)
        canvas.rotate(radToDeg(rotRad))
        canvas.scale(scale, scale)
        canvas.drawBitmap(
            source,
            Rect(0, 0, source.width, source.height),
            RectF(-wf / 2f, -hf / 2f, wf / 2f, hf / 2f),
            imgPaint,
        )
        canvas.restore()

        // Draw expression-specific animated overlays
        when (exprId) {
            "shocked" -> {
                drawSpeedLines(canvas, wf, hf, t, Color.WHITE, 20, 0.7f)
                val pop = 0.85f + sin(t * tau * 2f) * 0.15f
                drawOutlinedText(
                    canvas = canvas,
                    text = "!",
                    x = wf * 0.82f,
                    y = hf * 0.2f,
                    textSize = (wf * 0.2f * pop),
                    fillColor = Color.parseColor("#ffde59"),
                    strokeColor = BG_COLOR,
                    alpha = 1f,
                    rotRad = 0f,
                )
                drawOutlinedText(
                    canvas = canvas,
                    text = "!",
                    x = wf * 0.18f,
                    y = hf * 0.22f,
                    textSize = (wf * 0.14f * pop),
                    fillColor = Color.parseColor("#ff5c7a"),
                    strokeColor = BG_COLOR,
                    alpha = 0.95f,
                    rotRad = -0.2f,
                )
            }
            "disappointed" -> {
                val tintPaint = Paint().apply { color = Color.argb(46, 84, 130, 175) }
                canvas.drawRect(0f, 0f, wf, hf, tintPaint)
                val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(184, 200, 224, 248)
                    strokeWidth = 2f
                    strokeCap = Paint.Cap.ROUND
                    style = Paint.Style.STROKE
                }
                for (i in 0 until 16) {
                    val x = ((i * 53f + t * 40f) % (wf + 30f)) - 15f
                    val y = ((i * 41f + t * hf * 1.4f) % (hf + 40f)) - 20f
                    canvas.drawLine(x, y, x - 6f, y + 18f, rainPaint)
                }
            }
            "happy" -> {
                val tintPaint = Paint().apply { color = Color.argb(26, 255, 222, 89) }
                canvas.drawRect(0f, 0f, wf, hf, tintPaint)
                val spots = arrayOf(
                    floatArrayOf(0.18f, 0.22f, 13f),
                    floatArrayOf(0.82f, 0.2f, 15f),
                    floatArrayOf(0.15f, 0.72f, 11f),
                    floatArrayOf(0.85f, 0.68f, 12f),
                    floatArrayOf(0.52f, 0.14f, 10f),
                )
                spots.forEachIndexed { i, spot ->
                    val pulse = 0.45f + 0.55f * abs(sin(t * tau + i * 1.2f))
                    drawSparkle(
                        canvas = canvas,
                        x = wf * spot[0],
                        y = hf * spot[1] - pulse * 6f,
                        size = spot[2] * pulse,
                        color = Color.parseColor("#ffde59"),
                        alpha = 0.92f,
                    )
                }
            }
            "love" -> {
                val tintPaint = Paint().apply { color = Color.argb(46, 255, 130, 165) }
                canvas.drawRect(0f, 0f, wf, hf, tintPaint)
                for (i in 0 until 6) {
                    val progress = (t + i / 6f) % 1f
                    val hx = wf * (0.14f + ((i * 37) % 72) / 100f) + sin(progress * tau) * 8f
                    val hy = hf * (0.92f - progress * 0.88f)
                    val alpha = if (progress < 0.15f) progress / 0.15f else 1f - progress * 0.7f
                    drawHeart(
                        canvas = canvas,
                        x = hx,
                        y = hy,
                        size = 12f + (i % 3) * 4f,
                        color = if (i % 2 == 0) Color.parseColor("#ff5c7a") else Color.parseColor("#ffb6c1"),
                        alpha = max(0f, alpha),
                    )
                }
            }
            "judging" -> {
                val outerR = max(1f, wf * 0.72f)
                val innerStop = (wf * 0.22f / outerR).coerceIn(0f, 0.95f)
                val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf / 2f,
                        hf / 2f,
                        outerR,
                        intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(184, 10, 10, 10)),
                        floatArrayOf(0f, innerStop, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, wf, hf, gradPaint)
            }
            "angry" -> {
                val tintPaint = Paint().apply { color = Color.argb(56, 239, 68, 68) }
                canvas.drawRect(0f, 0f, wf, hf, tintPaint)
                for (i in 0 until 4) {
                    val p = (t + i * 0.25f) % 1f
                    val side = if (i % 2 == 0) 0.18f else 0.82f
                    val px = wf * side + (if (i % 2 == 0) -1f else 1f) * p * 16f
                    val py = hf * (0.32f - p * 0.26f)
                    drawComicPuff(canvas, px, py, 9f + p * 6f, (1f - p) * 0.85f)
                }
            }
            "crying" -> {
                val tintPaint = Paint().apply { color = Color.argb(61, 56, 130, 210) }
                canvas.drawRect(0f, 0f, wf, hf, tintPaint)
                val cols = floatArrayOf(0.22f, 0.34f, 0.66f, 0.78f)
                cols.forEachIndexed { i, cx ->
                    for (j in 0 until 2) {
                        val p = (t * 1.4f + i * 0.23f + j * 0.5f) % 1f
                        val tyPos = hf * (0.28f + p * 0.72f)
                        val alpha = if (p < 0.15f) p / 0.15f else 1f - p * 0.5f
                        drawTeardrop(
                            canvas = canvas,
                            x = wf * cx,
                            y = tyPos,
                            size = 8f + (j % 2) * 3f,
                            color = Color.parseColor("#54acee"),
                            alpha = alpha,
                        )
                    }
                }
            }
            "laughing" -> {
                drawSpeedLines(canvas, wf, hf, t, Color.parseColor("#ffde59"), 14, 0.42f)
                for (i in 0 until 4) {
                    val p = (t + i * 0.25f) % 1f
                    val left = i % 2 == 0
                    val lx = wf * (if (left) 0.26f - p * 0.18f else 0.74f + p * 0.18f)
                    val ly = hf * (0.45f - sin(p * PI.toFloat()) * 0.14f + p * 0.12f)
                    drawTeardrop(
                        canvas = canvas,
                        x = lx,
                        y = ly,
                        size = 7f,
                        color = Color.parseColor("#8cceff"),
                        alpha = 1f - p * 0.7f,
                    )
                }
            }
            "confused" -> {
                val qs = arrayOf(
                    floatArrayOf(0.18f, 0.22f, -0.22f, 0.14f),
                    floatArrayOf(0.82f, 0.18f, 0.18f, 0.16f),
                    floatArrayOf(0.52f, 0.14f, 0.05f, 0.12f),
                )
                qs.forEachIndexed { i, q ->
                    val bob = sin(t * tau + i * 1.7f) * 7f
                    drawOutlinedText(
                        canvas = canvas,
                        text = "?",
                        x = wf * q[0],
                        y = hf * q[1] + bob,
                        textSize = wf * q[3],
                        fillColor = Color.WHITE,
                        strokeColor = Color.parseColor("#2c2b28"),
                        alpha = 0.92f,
                        rotRad = q[2] + sin(t * tau + i) * 0.1f,
                    )
                }
            }
            "sleepy" -> {
                val tintPaint = Paint().apply { color = Color.argb(56, 30, 35, 65) }
                canvas.drawRect(0f, 0f, wf, hf, tintPaint)
                val zs = arrayOf("Z", "z", "z")
                zs.forEachIndexed { i, ch ->
                    val p = (t + i / 3f) % 1f
                    val zx = wf * (0.64f + p * 0.22f) + sin(p * tau) * 5f
                    val zy = hf * (0.42f - p * 0.34f)
                    val alpha = if (p < 0.15f) p / 0.15f else 1f - p
                    val sz = wf * (0.08f + p * 0.08f)
                    drawOutlinedText(
                        canvas = canvas,
                        text = ch,
                        x = zx,
                        y = zy,
                        textSize = sz,
                        fillColor = Color.parseColor("#e2e8f0"),
                        strokeColor = Color.parseColor("#1e293b"),
                        alpha = max(0f, alpha),
                        rotRad = 0f,
                    )
                }
            }
            "hyped" -> {
                val confettiPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in 0 until 20) {
                    val p = (t + ((i * 0.17f) % 1f)) % 1f
                    val rawX = i * 47f + sin(p * tau + i) * 18f
                    val cx = ((rawX % wf) + wf) % wf
                    val cy = p * (hf + 24f) - 12f
                    canvas.save()
                    canvas.translate(cx, cy)
                    canvas.rotate(radToDeg(p * tau * 2f + i))
                    confettiPaint.color = CONFETTI_COLORS[i % CONFETTI_COLORS.size]
                    canvas.drawRect(-4f, -2.5f, 4f, 2.5f, confettiPaint)
                    canvas.restore()
                }
            }
            "shy" -> {
                val blushAlpha = (0.16f + 0.14f * sin(t * tau)).coerceIn(0f, 1f)
                val alphaByte = (blushAlpha * 255f).roundToInt().coerceIn(0, 255)
                val blushR = max(4f, wf * 0.18f)
                val blushLPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf * 0.26f,
                        hf * 0.58f,
                        blushR,
                        intArrayOf(Color.argb(alphaByte, 255, 118, 148), Color.argb(0, 255, 118, 148)),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, wf, hf, blushLPaint)

                val blushRPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf * 0.74f,
                        hf * 0.58f,
                        blushR,
                        intArrayOf(Color.argb(alphaByte, 255, 118, 148), Color.argb(0, 255, 118, 148)),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, wf, hf, blushRPaint)

                val dropY = hf * (0.16f + t * 0.14f)
                val twitchX = wf * 0.8f + sin(t * tau * 6f) * 1.6f
                drawTeardrop(
                    canvas = canvas,
                    x = twitchX,
                    y = dropY,
                    size = 8f,
                    color = Color.parseColor("#8cceff"),
                    alpha = 1f - t * 0.35f,
                )
            }
        }

        canvas.restore()
    }

    private fun buildColorFilter(
        contrast: Float,
        brightness: Float,
        saturate: Float,
        grayscale: Float,
    ): ColorMatrixColorFilter? {
        if (contrast == 1f && brightness == 1f && saturate == 1f && grayscale == 0f) {
            return null
        }
        val combined = ColorMatrix()
        if (grayscale > 0f) {
            val g = ColorMatrix()
            g.setSaturation((1f - grayscale).coerceIn(0f, 1f))
            combined.postConcat(g)
        }
        if (saturate != 1f) {
            val s = ColorMatrix()
            s.setSaturation(saturate)
            combined.postConcat(s)
        }
        if (contrast != 1f) {
            val translate = (-0.5f * contrast + 0.5f) * 255f
            val c = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
            combined.postConcat(c)
        }
        if (brightness != 1f) {
            val b = ColorMatrix(
                floatArrayOf(
                    brightness, 0f, 0f, 0f, 0f,
                    0f, brightness, 0f, 0f, 0f,
                    0f, 0f, brightness, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
            combined.postConcat(b)
        }
        return ColorMatrixColorFilter(combined)
    }

    private fun drawHeart(canvas: Canvas, x: Float, y: Float, size: Float, color: Int, alpha: Float) {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (a <= 0) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = a
            style = Paint.Style.FILL
        }
        val path = Path().apply {
            moveTo(0f, size * 0.35f)
            cubicTo(-size * 0.5f, -size * 0.25f, -size, size * 0.35f, 0f, size)
            cubicTo(size, size * 0.35f, size * 0.5f, -size * 0.25f, 0f, size * 0.35f)
            close()
        }
        canvas.save()
        canvas.translate(x, y)
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    private fun drawSparkle(canvas: Canvas, x: Float, y: Float, size: Float, color: Int, alpha: Float) {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (a <= 0 || size <= 0.5f) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = a
            style = Paint.Style.FILL
        }
        val path = Path()
        for (i in 0 until 8) {
            val r = if (i % 2 == 0) size else size * 0.28f
            val angle = (i * PI) / 4.0
            val px = (cos(angle) * r).toFloat()
            val py = (sin(angle) * r).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        canvas.save()
        canvas.translate(x, y)
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    private fun drawTeardrop(canvas: Canvas, x: Float, y: Float, size: Float, color: Int, alpha: Float) {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (a <= 0) return
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = a
            style = Paint.Style.FILL
        }
        val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            this.alpha = (a * 0.65f).roundToInt()
            style = Paint.Style.FILL
        }
        val path = Path().apply {
            moveTo(0f, -size)
            cubicTo(size * 0.75f, 0f, size * 0.75f, size * 0.85f, 0f, size * 0.85f)
            cubicTo(-size * 0.75f, size * 0.85f, -size * 0.75f, 0f, 0f, -size)
            close()
        }
        canvas.save()
        canvas.translate(x, y)
        canvas.drawPath(path, fillPaint)
        canvas.drawCircle(-size * 0.18f, size * 0.25f, size * 0.16f, specPaint)
        canvas.restore()
    }

    private fun drawComicPuff(canvas: Canvas, x: Float, y: Float, r: Float, alpha: Float) {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (a <= 0) return
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#e2e8f0")
            this.alpha = a
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94a3b8")
            this.alpha = a
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        val path = Path().apply {
            addCircle(x, y, r, Path.Direction.CW)
            addCircle(x + r * 0.8f, y - r * 0.2f, r * 0.75f, Path.Direction.CW)
            addCircle(x - r * 0.7f, y - r * 0.1f, r * 0.7f, Path.Direction.CW)
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawSpeedLines(
        canvas: Canvas,
        w: Float,
        h: Float,
        phase: Float,
        color: Int,
        count: Int,
        alpha: Float,
    ) {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (a <= 0) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = a
            style = Paint.Style.STROKE
        }
        val cx = w / 2f
        val cy = h / 2f
        val outerR = hypot(w.toDouble(), h.toDouble()).toFloat() * 0.62f
        val innerBase = min(w, h) * 0.34f
        val tau = (PI * 2.0).toFloat()
        for (i in 0 until count) {
            val angle = (i.toFloat() / count.toFloat()) * tau + phase * 0.35f
            val jitter = sin(i * 3.7f + phase * tau) * 14f
            val innerR = innerBase + jitter
            paint.strokeWidth = if (i % 3 == 0) 3f else 1.6f
            canvas.drawLine(
                cx + cos(angle) * innerR,
                cy + sin(angle) * innerR,
                cx + cos(angle) * outerR,
                cy + sin(angle) * outerR,
                paint,
            )
        }
    }

    private fun drawOutlinedText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        textSize: Float,
        fillColor: Int,
        strokeColor: Int,
        alpha: Float,
        rotRad: Float,
    ) {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (a <= 0) return
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            this.textSize = max(8f, textSize)
            textAlign = Paint.Align.CENTER
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeJoin = Paint.Join.ROUND
            color = strokeColor
            this.alpha = a
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            this.textSize = max(8f, textSize)
            textAlign = Paint.Align.CENTER
            style = Paint.Style.FILL
            color = fillColor
            this.alpha = a
        }
        val baselineOffset = -(fillPaint.descent() + fillPaint.ascent()) / 2f
        canvas.save()
        canvas.translate(x, y)
        if (rotRad != 0f) {
            canvas.rotate(radToDeg(rotRad))
        }
        canvas.drawText(text, 0f, baselineOffset, strokePaint)
        canvas.drawText(text, 0f, baselineOffset, fillPaint)
        canvas.restore()
    }

    private fun radToDeg(rad: Float): Float = (rad.toDouble() * 180.0 / PI).toFloat()
}
