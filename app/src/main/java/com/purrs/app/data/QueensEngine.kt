package com.purrs.app.data

import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

data class QueensBoard(
    val seed: Long,
    val size: Int,
    val regions: IntArray, // size * size, values in 0 until size
    val solutionCols: IntArray, // length = size, solutionCols[r] = column of crown in row r
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QueensBoard) return false
        return seed == other.seed && size == other.size && regions.contentEquals(other.regions)
    }

    override fun hashCode(): Int {
        var result = seed.hashCode()
        result = 31 * result + size
        result = 31 * result + regions.contentHashCode()
        return result
    }
}

/**
 * Deterministic 6x6 Queens colored-region puzzle engine.
 * Rules:
 * - Exactly 1 crown per row, 1 per column, and 1 per colored region.
 * - No two crowns may touch horizontally, vertically, or diagonally.
 * Every generated board is contiguous and verified solvable (preferring unique solutions).
 * Lazy-used only when a Queens board is opened.
 */
object QueensEngine {
    const val DEFAULT_SIZE = 6

    private val ORTHO_DIRS: Array<IntArray> by lazy {
        arrayOf(
            intArrayOf(-1, 0),
            intArrayOf(1, 0),
            intArrayOf(0, -1),
            intArrayOf(0, 1),
        )
    }

    private val DIAG_DIRS: Array<IntArray> by lazy {
        arrayOf(
            intArrayOf(-1, -1),
            intArrayOf(-1, 1),
            intArrayOf(1, -1),
            intArrayOf(1, 1),
        )
    }

    fun fallbackBoard(seed: Long = 1001L): QueensBoard {
        val safeCols = intArrayOf(1, 3, 5, 0, 2, 4)
        val safeRegions = IntArray(DEFAULT_SIZE * DEFAULT_SIZE) { idx -> idx / DEFAULT_SIZE }
        return QueensBoard(
            seed = seed,
            size = DEFAULT_SIZE,
            regions = safeRegions,
            solutionCols = safeCols,
        )
    }

    fun generateBoard(seed: Long, size: Int = DEFAULT_SIZE): QueensBoard {
        return try {
            val n = size.coerceIn(6, 7)
            val rng = Random(seed)
            var fallback: QueensBoard? = null

            for (attempt in 0 until 160) {
                val cols = generateQueenPlacement(rng, n) ?: continue
                val regions = growContiguousRegions(rng, cols, n)
                val solCount = countSolutions(regions, n, limit = 2)
                if (solCount == 1) {
                    return QueensBoard(seed = seed, size = n, regions = regions, solutionCols = cols)
                }
                if (fallback == null && solCount >= 1) {
                    fallback = QueensBoard(seed = seed, size = n, regions = regions, solutionCols = cols)
                }
            }
            if (fallback != null) return fallback

            // Guaranteed deterministic fallback board (verified valid)
            val safeCols = intArrayOf(1, 3, 5, 0, 2, 4)
            val safeRegions = growContiguousRegions(Random(42L), safeCols, DEFAULT_SIZE)
            QueensBoard(seed = seed, size = DEFAULT_SIZE, regions = safeRegions, solutionCols = safeCols)
        } catch (_: Throwable) {
            fallbackBoard(seed)
        }
    }

    /**
     * Computes every cell automatically excluded (X) by the currently placed crowns
     * when Easy Mode is enabled: same row, same column, same colored region, and
     * the 4 diagonally adjacent cells (excluding crown cells themselves).
     */
    fun computeAutoExcluded(board: QueensBoard, crowns: Set<Int>): Set<Int> {
        return try {
            if (crowns.isEmpty()) return emptySet()
            val n = board.size
            val total = n * n
            if (board.regions.size < total) return emptySet()
            val excluded = HashSet<Int>(total)
            for (idx in crowns) {
                if (idx !in 0 until total) continue
                val r = idx / n
                val c = idx % n
                val reg = board.regions[idx]

                // Same row & same column
                for (k in 0 until n) {
                    excluded.add(r * n + k)
                    excluded.add(k * n + c)
                }
                // Same colored region
                for (cell in 0 until total) {
                    if (board.regions[cell] == reg) {
                        excluded.add(cell)
                    }
                }
                // 4 diagonally adjacent cells
                for (d in DIAG_DIRS) {
                    val nr = r + d[0]
                    val nc = c + d[1]
                    if (nr in 0 until n && nc in 0 until n) {
                        excluded.add(nr * n + nc)
                    }
                }
            }
            excluded.removeAll(crowns)
            excluded
        } catch (_: Throwable) {
            emptySet()
        }
    }

    /**
     * Returns all crown cell indices that violate any Queens rule
     * (duplicate row, duplicate column, duplicate colored region, or touching another crown).
     */
    fun computeConflicts(board: QueensBoard, crowns: Set<Int>): Set<Int> {
        return try {
            if (crowns.size < 2) return emptySet()
            val n = board.size
            val total = n * n
            if (board.regions.size < total) return emptySet()
            val list = crowns.filter { it in 0 until total }
            val conflicts = HashSet<Int>()

            for (i in list.indices) {
                val a = list[i]
                val ra = a / n
                val ca = a % n
                val regA = board.regions[a]
                for (j in i + 1 until list.size) {
                    val b = list[j]
                    val rb = b / n
                    val cb = b % n
                    val regB = board.regions[b]
                    val sameRow = ra == rb
                    val sameCol = ca == cb
                    val sameReg = regA == regB
                    val touching = abs(ra - rb) <= 1 && abs(ca - cb) <= 1
                    if (sameRow || sameCol || sameReg || touching) {
                        conflicts.add(a)
                        conflicts.add(b)
                    }
                }
            }
            conflicts
        } catch (_: Throwable) {
            emptySet()
        }
    }

    fun isSolved(board: QueensBoard, crowns: Set<Int>): Boolean {
        return try {
            if (crowns.size != board.size) return false
            computeConflicts(board, crowns).isEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    fun formatSolveTime(elapsedMs: Long): String {
        return try {
            val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
            val mins = totalSec / 60L
            val secs = totalSec % 60L
            String.format(Locale.US, "%d:%02d", mins, secs)
        } catch (_: Throwable) {
            "0:00"
        }
    }

    private fun generateQueenPlacement(rng: Random, n: Int): IntArray? {
        val cols = IntArray(n) { -1 }
        val usedCol = BooleanArray(n)

        fun backtrack(row: Int): Boolean {
            if (row == n) return true
            val order = (0 until n).toMutableList().apply { shuffle(rng) }
            for (c in order) {
                if (usedCol[c]) continue
                if (row > 0 && abs(c - cols[row - 1]) <= 1) continue
                cols[row] = c
                usedCol[c] = true
                if (backtrack(row + 1)) return true
                usedCol[c] = false
                cols[row] = -1
            }
            return false
        }

        return if (backtrack(0)) cols else null
    }

    private fun growContiguousRegions(rng: Random, cols: IntArray, n: Int): IntArray {
        val total = n * n
        val reg = IntArray(total) { -1 }
        val sizes = IntArray(n) { 1 }
        val caps = if (n == 6) {
            intArrayOf(2, 2, 4, 6, 10, 12)
        } else {
            intArrayOf(2, 3, 5, 7, 9, 11, 12)
        }
        // Shuffle caps
        for (i in caps.lastIndex downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = caps[i]
            caps[i] = caps[j]
            caps[j] = tmp
        }

        val frontiers = Array(n) { ArrayList<Int>() }
        for (r in 0 until n) {
            val c = cols[r]
            val idx = r * n + c
            reg[idx] = r
            for (d in ORTHO_DIRS) {
                val nr = r + d[0]
                val nc = c + d[1]
                if (nr in 0 until n && nc in 0 until n) {
                    frontiers[r].add(nr * n + nc)
                }
            }
        }

        var assigned = n
        while (assigned < total) {
            val cappedActive = ArrayList<Int>()
            val anyActive = ArrayList<Int>()
            for (k in 0 until n) {
                val hasOpen = frontiers[k].any { reg[it] == -1 }
                if (hasOpen) {
                    anyActive.add(k)
                    if (sizes[k] < caps[k]) cappedActive.add(k)
                }
            }

            val pool = if (cappedActive.isNotEmpty()) cappedActive else anyActive
            if (pool.isEmpty()) {
                for (idx in 0 until total) {
                    if (reg[idx] != -1) continue
                    val r = idx / n
                    val c = idx % n
                    for (d in ORTHO_DIRS) {
                        val nr = r + d[0]
                        val nc = c + d[1]
                        if (nr in 0 until n && nc in 0 until n && reg[nr * n + nc] != -1) {
                            reg[idx] = reg[nr * n + nc]
                            assigned++
                            break
                        }
                    }
                }
                continue
            }

            val k = pool[rng.nextInt(pool.size)]
            val candidates = frontiers[k].filter { reg[it] == -1 }
            val pick = candidates[rng.nextInt(candidates.size)]
            reg[pick] = k
            sizes[k]++
            assigned++
            val pr = pick / n
            val pc = pick % n
            for (d in ORTHO_DIRS) {
                val nr = pr + d[0]
                val nc = pc + d[1]
                if (nr in 0 until n && nc in 0 until n && reg[nr * n + nc] == -1) {
                    frontiers[k].add(nr * n + nc)
                }
            }
        }

        return reg
    }

    private fun countSolutions(regions: IntArray, n: Int, limit: Int): Int {
        var solutions = 0
        val usedCol = BooleanArray(n)
        val usedReg = BooleanArray(n)
        val prevCol = IntArray(n) { -10 }

        fun backtrack(row: Int) {
            if (solutions >= limit) return
            if (row == n) {
                solutions++
                return
            }
            for (c in 0 until n) {
                if (usedCol[c]) continue
                if (row > 0 && abs(c - prevCol[row - 1]) <= 1) continue
                val rg = regions[row * n + c]
                if (usedReg[rg]) continue
                usedCol[c] = true
                usedReg[rg] = true
                prevCol[row] = c
                backtrack(row + 1)
                usedCol[c] = false
                usedReg[rg] = false
            }
        }

        backtrack(0)
        return solutions
    }
}
