package com.purrs.app.data

import java.util.Locale
import kotlin.random.Random

data class TangoBoard(
    val seed: Long,
    val size: Int, // 6
    val givens: IntArray, // size * size: 0 = empty, 1 = Sun, 2 = Moon
    val solution: IntArray, // size * size: 1 = Sun, 2 = Moon
    val hSigns: IntArray, // size * (size - 1): 0 = none, 1 = '=', 2 = '×'
    val vSigns: IntArray, // (size - 1) * size: 0 = none, 1 = '=', 2 = '×'
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TangoBoard) return false
        return seed == other.seed &&
            size == other.size &&
            givens.contentEquals(other.givens) &&
            hSigns.contentEquals(other.hSigns) &&
            vSigns.contentEquals(other.vSigns)
    }

    override fun hashCode(): Int {
        var result = seed.hashCode()
        result = 31 * result + size
        result = 31 * result + givens.contentHashCode()
        result = 31 * result + hSigns.contentHashCode()
        result = 31 * result + vSigns.contentHashCode()
        return result
    }
}

data class TangoConflictResult(
    val conflictCells: Set<Int> = emptySet(),
    val conflictHSigns: Set<Int> = emptySet(),
    val conflictVSigns: Set<Int> = emptySet(),
    val hint: String? = null,
)

/**
 * Deterministic 6x6 Tango (Sun & Moon) logic puzzle engine.
 * Rules:
 * - Each row and column has exactly 3 Suns and 3 Moons.
 * - Never 3 identical symbols consecutively horizontally or vertically.
 * - '=' means adjacent cells must match; '×' means adjacent cells must be opposite.
 * Strictly lazy-used only when a Tango board is opened.
 */
object TangoEngine {
    const val SIZE = 6
    const val EMPTY = 0
    const val SUN = 1
    const val MOON = 2

    const val SIGN_NONE = 0
    const val SIGN_EQ = 1
    const val SIGN_DIFF = 2

    // All 14 valid 6-cell rows with 3 Suns (1), 3 Moons (2), and no 3 consecutive identical values.
    private val VALID_ROWS: List<IntArray> by lazy {
        val rows = ArrayList<IntArray>(14)
        for (mask in 0 until 64) {
            if (Integer.bitCount(mask) != 3) continue
            val row = IntArray(SIZE) { c -> if (((mask shr c) and 1) == 1) SUN else MOON }
            var hasTriple = false
            for (c in 0 until SIZE - 2) {
                if (row[c] == row[c + 1] && row[c + 1] == row[c + 2]) {
                    hasTriple = true
                    break
                }
            }
            if (!hasTriple) rows.add(row)
        }
        rows
    }

    fun fallbackBoard(seed: Long = 2001L): TangoBoard {
        // Verified valid 6x6 Tango solution
        val sol = intArrayOf(
            1, 1, 2, 1, 2, 2,
            2, 2, 1, 2, 1, 1,
            1, 2, 1, 2, 2, 1,
            2, 1, 2, 1, 1, 2,
            1, 2, 2, 1, 2, 1,
            2, 1, 1, 2, 1, 2,
        )
        val givens = IntArray(SIZE * SIZE) { EMPTY }
        val givenIndices = intArrayOf(0, 2, 7, 11, 14, 19, 22, 27, 30, 35)
        for (i in givenIndices) givens[i] = sol[i]
        val hSigns = IntArray(SIZE * (SIZE - 1)) { SIGN_NONE }
        val vSigns = IntArray((SIZE - 1) * SIZE) { SIGN_NONE }
        hSigns[0 * 5 + 0] = SIGN_EQ
        hSigns[2 * 5 + 3] = SIGN_EQ
        hSigns[4 * 5 + 1] = SIGN_EQ
        vSigns[1 * 6 + 2] = SIGN_EQ
        vSigns[2 * 6 + 5] = SIGN_DIFF
        vSigns[4 * 6 + 3] = SIGN_DIFF
        return TangoBoard(
            seed = seed,
            size = SIZE,
            givens = givens,
            solution = sol,
            hSigns = hSigns,
            vSigns = vSigns,
        )
    }

    fun generateBoard(seed: Long): TangoBoard {
        return try {
            val rng = Random(seed)
            val sol = generateValidSolution(rng) ?: return fallbackBoard(seed)

            val givens = IntArray(SIZE * SIZE) { EMPTY }
            val hSigns = IntArray(SIZE * (SIZE - 1)) { SIGN_NONE }
            val vSigns = IntArray((SIZE - 1) * SIZE) { SIGN_NONE }

            // Start with 7 spread-out locked givens and 8 edge constraints
            val cellOrder = (0 until SIZE * SIZE).toMutableList().apply { shuffle(rng) }
            val initialGivens = 7
            for (i in 0 until initialGivens) {
                val idx = cellOrder[i]
                givens[idx] = sol[idx]
            }

            // Collect all possible edge constraints (horizontal + vertical)
            val allEdges = ArrayList<Pair<Boolean, Int>>(SIZE * (SIZE - 1) * 2)
            for (r in 0 until SIZE) {
                for (c in 0 until SIZE - 1) allEdges.add(true to (r * (SIZE - 1) + c))
            }
            for (r in 0 until SIZE - 1) {
                for (c in 0 until SIZE) allEdges.add(false to (r * SIZE + c))
            }
            allEdges.shuffle(rng)

            var edgeCursor = 0
            val initialEdges = 8
            while (edgeCursor < allEdges.size && edgeCursor < initialEdges) {
                val (isHoriz, eIdx) = allEdges[edgeCursor++]
                applyEdgeFromSolution(isHoriz, eIdx, sol, hSigns, vSigns)
            }

            // Ensure unique solvability by adding a few extra clues if needed
            var cellCursor = initialGivens
            var attempts = 0
            while (attempts < 18) {
                val count = countSolutions(givens, hSigns, vSigns, limit = 2)
                if (count == 1) break
                if (attempts % 2 == 0 && edgeCursor < allEdges.size) {
                    val (isHoriz, eIdx) = allEdges[edgeCursor++]
                    applyEdgeFromSolution(isHoriz, eIdx, sol, hSigns, vSigns)
                } else if (cellCursor < cellOrder.size) {
                    val idx = cellOrder[cellCursor++]
                    givens[idx] = sol[idx]
                } else {
                    break
                }
                attempts++
            }

            TangoBoard(
                seed = seed,
                size = SIZE,
                givens = givens,
                solution = sol,
                hSigns = hSigns,
                vSigns = vSigns,
            )
        } catch (_: Throwable) {
            fallbackBoard(seed)
        }
    }

    fun computeConflicts(board: TangoBoard, cells: IntArray): TangoConflictResult {
        return try {
            val n = board.size
            if (cells.size < n * n) return TangoConflictResult()
            val badCells = HashSet<Int>()
            val badH = HashSet<Int>()
            val badV = HashSet<Int>()
            var hint: String? = null

            // Check rows: max 3 of each & no 3 consecutive
            for (r in 0 until n) {
                var suns = 0
                var moons = 0
                for (c in 0 until n) {
                    val v = cells[r * n + c]
                    if (v == SUN) suns++
                    else if (v == MOON) moons++
                }
                if (suns > 3) {
                    for (c in 0 until n) if (cells[r * n + c] == SUN) badCells.add(r * n + c)
                    if (hint == null) hint = "Each row needs 3 suns and 3 moons."
                }
                if (moons > 3) {
                    for (c in 0 until n) if (cells[r * n + c] == MOON) badCells.add(r * n + c)
                    if (hint == null) hint = "Each row needs 3 suns and 3 moons."
                }
                for (c in 0 until n - 2) {
                    val a = cells[r * n + c]
                    if (a != EMPTY && a == cells[r * n + c + 1] && a == cells[r * n + c + 2]) {
                        badCells.add(r * n + c)
                        badCells.add(r * n + c + 1)
                        badCells.add(r * n + c + 2)
                        if (hint == null) hint = "No 3 matching icons in a row."
                    }
                }
            }

            // Check columns: max 3 of each & no 3 consecutive
            for (c in 0 until n) {
                var suns = 0
                var moons = 0
                for (r in 0 until n) {
                    val v = cells[r * n + c]
                    if (v == SUN) suns++
                    else if (v == MOON) moons++
                }
                if (suns > 3) {
                    for (r in 0 until n) if (cells[r * n + c] == SUN) badCells.add(r * n + c)
                    if (hint == null) hint = "Each column needs 3 suns and 3 moons."
                }
                if (moons > 3) {
                    for (r in 0 until n) if (cells[r * n + c] == MOON) badCells.add(r * n + c)
                    if (hint == null) hint = "Each column needs 3 suns and 3 moons."
                }
                for (r in 0 until n - 2) {
                    val a = cells[r * n + c]
                    if (a != EMPTY && a == cells[(r + 1) * n + c] && a == cells[(r + 2) * n + c]) {
                        badCells.add(r * n + c)
                        badCells.add((r + 1) * n + c)
                        badCells.add((r + 2) * n + c)
                        if (hint == null) hint = "No 3 matching icons in a column."
                    }
                }
            }

            // Check horizontal '=' and '×' signs
            for (r in 0 until n) {
                for (c in 0 until n - 1) {
                    val eIdx = r * (n - 1) + c
                    val sign = board.hSigns.getOrElse(eIdx) { SIGN_NONE }
                    if (sign == SIGN_NONE) continue
                    val a = cells[r * n + c]
                    val b = cells[r * n + c + 1]
                    if (a != EMPTY && b != EMPTY) {
                        val violated = (sign == SIGN_EQ && a != b) || (sign == SIGN_DIFF && a == b)
                        if (violated) {
                            badH.add(eIdx)
                            badCells.add(r * n + c)
                            badCells.add(r * n + c + 1)
                            if (hint == null) {
                                hint = if (sign == SIGN_EQ) "'=' cells must match." else "'×' cells must be opposite."
                            }
                        }
                    }
                }
            }

            // Check vertical '=' and '×' signs
            for (r in 0 until n - 1) {
                for (c in 0 until n) {
                    val eIdx = r * n + c
                    val sign = board.vSigns.getOrElse(eIdx) { SIGN_NONE }
                    if (sign == SIGN_NONE) continue
                    val a = cells[r * n + c]
                    val b = cells[(r + 1) * n + c]
                    if (a != EMPTY && b != EMPTY) {
                        val violated = (sign == SIGN_EQ && a != b) || (sign == SIGN_DIFF && a == b)
                        if (violated) {
                            badV.add(eIdx)
                            badCells.add(r * n + c)
                            badCells.add((r + 1) * n + c)
                            if (hint == null) {
                                hint = if (sign == SIGN_EQ) "'=' cells must match." else "'×' cells must be opposite."
                            }
                        }
                    }
                }
            }

            TangoConflictResult(
                conflictCells = badCells,
                conflictHSigns = badH,
                conflictVSigns = badV,
                hint = hint,
            )
        } catch (_: Throwable) {
            TangoConflictResult()
        }
    }

    fun isSolved(board: TangoBoard, cells: IntArray): Boolean {
        return try {
            val n = board.size
            if (cells.size != n * n) return false
            for (i in 0 until n * n) {
                if (cells[i] != SUN && cells[i] != MOON) return false
            }
            val conflicts = computeConflicts(board, cells)
            conflicts.conflictCells.isEmpty() &&
                conflicts.conflictHSigns.isEmpty() &&
                conflicts.conflictVSigns.isEmpty()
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

    private fun applyEdgeFromSolution(
        isHoriz: Boolean,
        eIdx: Int,
        sol: IntArray,
        hSigns: IntArray,
        vSigns: IntArray,
    ) {
        if (isHoriz) {
            val r = eIdx / (SIZE - 1)
            val c = eIdx % (SIZE - 1)
            val same = sol[r * SIZE + c] == sol[r * SIZE + c + 1]
            hSigns[eIdx] = if (same) SIGN_EQ else SIGN_DIFF
        } else {
            val r = eIdx / SIZE
            val c = eIdx % SIZE
            val same = sol[r * SIZE + c] == sol[(r + 1) * SIZE + c]
            vSigns[eIdx] = if (same) SIGN_EQ else SIGN_DIFF
        }
    }

    private fun generateValidSolution(rng: Random): IntArray? {
        val grid = IntArray(SIZE * SIZE) { EMPTY }
        val colSuns = IntArray(SIZE)
        val colMoons = IntArray(SIZE)
        val rows = VALID_ROWS

        fun backtrack(r: Int): Boolean {
            if (r == SIZE) return true
            val order = rows.indices.toMutableList().apply { shuffle(rng) }
            for (ri in order) {
                val cand = rows[ri]
                var ok = true
                for (c in 0 until SIZE) {
                    val v = cand[c]
                    if (v == SUN && colSuns[c] >= 3) {
                        ok = false
                        break
                    }
                    if (v == MOON && colMoons[c] >= 3) {
                        ok = false
                        break
                    }
                    if (r >= 2 && grid[(r - 1) * SIZE + c] == v && grid[(r - 2) * SIZE + c] == v) {
                        ok = false
                        break
                    }
                }
                if (!ok) continue

                for (c in 0 until SIZE) {
                    val v = cand[c]
                    grid[r * SIZE + c] = v
                    if (v == SUN) colSuns[c]++ else colMoons[c]++
                }
                if (backtrack(r + 1)) return true
                for (c in 0 until SIZE) {
                    val v = cand[c]
                    grid[r * SIZE + c] = EMPTY
                    if (v == SUN) colSuns[c]-- else colMoons[c]--
                }
            }
            return false
        }

        return if (backtrack(0)) grid else null
    }

    private fun countSolutions(
        givens: IntArray,
        hSigns: IntArray,
        vSigns: IntArray,
        limit: Int,
        maxNodes: Int = 5000,
    ): Int {
        val grid = givens.copyOf()
        var solutions = 0
        var nodes = 0

        fun isValidAt(r: Int, c: Int, v: Int): Boolean {
            // Row count & triple
            var rCount = 0
            for (k in 0 until SIZE) {
                if (grid[r * SIZE + k] == v) rCount++
            }
            if (rCount > 3) return false
            for (k in 0 until SIZE - 2) {
                val a = grid[r * SIZE + k]
                if (a != EMPTY && a == grid[r * SIZE + k + 1] && a == grid[r * SIZE + k + 2]) return false
            }

            // Column count & triple
            var cCount = 0
            for (k in 0 until SIZE) {
                if (grid[k * SIZE + c] == v) cCount++
            }
            if (cCount > 3) return false
            for (k in 0 until SIZE - 2) {
                val a = grid[k * SIZE + c]
                if (a != EMPTY && a == grid[(k + 1) * SIZE + c] && a == grid[(k + 2) * SIZE + c]) return false
            }

            // Horizontal edges
            if (c > 0) {
                val s = hSigns[r * (SIZE - 1) + (c - 1)]
                val left = grid[r * SIZE + (c - 1)]
                if (s != SIGN_NONE && left != EMPTY) {
                    if (s == SIGN_EQ && left != v) return false
                    if (s == SIGN_DIFF && left == v) return false
                }
            }
            if (c < SIZE - 1) {
                val s = hSigns[r * (SIZE - 1) + c]
                val right = grid[r * SIZE + (c + 1)]
                if (s != SIGN_NONE && right != EMPTY) {
                    if (s == SIGN_EQ && right != v) return false
                    if (s == SIGN_DIFF && right == v) return false
                }
            }

            // Vertical edges
            if (r > 0) {
                val s = vSigns[(r - 1) * SIZE + c]
                val up = grid[(r - 1) * SIZE + c]
                if (s != SIGN_NONE && up != EMPTY) {
                    if (s == SIGN_EQ && up != v) return false
                    if (s == SIGN_DIFF && up == v) return false
                }
            }
            if (r < SIZE - 1) {
                val s = vSigns[r * SIZE + c]
                val down = grid[(r + 1) * SIZE + c]
                if (s != SIGN_NONE && down != EMPTY) {
                    if (s == SIGN_EQ && down != v) return false
                    if (s == SIGN_DIFF && down == v) return false
                }
            }
            return true
        }

        fun solve(idx: Int) {
            if (solutions >= limit || nodes >= maxNodes) return
            nodes++
            var next = idx
            while (next < SIZE * SIZE && grid[next] != EMPTY) next++
            if (next == SIZE * SIZE) {
                solutions++
                return
            }
            val r = next / SIZE
            val c = next % SIZE
            for (v in 1..2) {
                grid[next] = v
                if (isValidAt(r, c, v)) {
                    solve(next + 1)
                }
                grid[next] = EMPTY
                if (solutions >= limit || nodes >= maxNodes) return
            }
        }

        solve(0)
        return solutions
    }
}
