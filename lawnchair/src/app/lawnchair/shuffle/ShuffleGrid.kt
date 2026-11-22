/*
 * Copyright 2026, Lawnchair
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package app.lawnchair.shuffle

import com.android.launcher3.WorkspaceLayoutManager.FIRST_SCREEN_ID
import com.android.launcher3.util.GridOccupancy
import kotlin.random.Random

/**
 * Placement rules for restoring a layout. They mirror
 * [com.android.launcher3.model.LoaderCursor.checkItemPlacement], because the loader deletes items
 * that break them.
 */
class ShuffleGrid(
    val columns: Int,
    val rows: Int,
    /** Leading columns of the first row on the first screen, reserved for the search container. */
    val reservedColumns: Int,
) {

    data class Placement(
        val id: Int,
        val screenId: Int,
        val cellX: Int,
        val cellY: Int,
        val spanX: Int = 1,
        val spanY: Int = 1,
        /** Lower values win when two restored items want the same cells. */
        val priority: Int = 0,
    )

    data class Cell(val screenId: Int, val cellX: Int, val cellY: Int)

    /**
     * Returns the subset of [saved] that can go back to its saved position. Items in [current] that
     * are not restored stay where they are and block their cells.
     */
    fun acceptRestorable(saved: List<Placement>, current: List<Placement>): List<Placement> {
        val currentIds = current.mapTo(HashSet()) { it.id }
        val candidates = saved.filter { it.id in currentIds }.sortedBy { it.priority }
        val candidateIds = candidates.mapTo(HashSet()) { it.id }
        val skipped = HashSet<Int>()

        // A skipped item stays where it is, which can block an item accepted earlier. Repeat until
        // no new item is skipped.
        while (true) {
            val grids = HashMap<Int, GridOccupancy>()
            fun gridFor(screenId: Int) = grids.getOrPut(screenId) { newOccupancy(screenId) }
            current.filter { it.id !in candidateIds || it.id in skipped }
                .forEach { gridFor(it.screenId).mark(it) }

            val accepted = mutableListOf<Placement>()
            var newlySkipped = false
            for (item in candidates) {
                if (item.id in skipped) continue
                val grid = gridFor(item.screenId)
                if (grid.isRegionVacant(item.cellX, item.cellY, item.spanX, item.spanY)) {
                    grid.mark(item)
                    accepted += item
                } else {
                    skipped += item.id
                    newlySkipped = true
                }
            }
            if (!newlySkipped) return accepted
        }
    }

    private fun newOccupancy(screenId: Int) = GridOccupancy(columns, rows).apply {
        if (screenId == FIRST_SCREEN_ID && reservedColumns > 0) markCells(0, 0, reservedColumns, 1, true)
    }

    private fun GridOccupancy.mark(item: Placement) = markCells(item.cellX, item.cellY, item.spanX, item.spanY, true)

    companion object {
        fun reservedColumns(numSearchColumns: Int, smartspaceEnabled: Boolean): Int = if (smartspaceEnabled) numSearchColumns else 0

        /**
         * Returns [cells] reordered so that no cell stays at its index (Sattolo's algorithm). Icons
         * only trade cells that icons already use, so every result is a valid layout.
         */
        fun permute(cells: List<Cell>, random: Random = Random.Default): List<Cell> {
            val result = cells.toMutableList()
            for (i in result.lastIndex downTo 1) {
                val j = random.nextInt(i)
                result[i] = result[j].also { result[j] = result[i] }
            }
            return result
        }
    }
}
