/*
 * Copyright 2026, Lawnchair
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package app.lawnchair.shuffle

import app.lawnchair.shuffle.ShuffleGrid.Cell
import app.lawnchair.shuffle.ShuffleGrid.Placement
import com.google.common.truth.Truth.assertThat
import kotlin.random.Random
import org.junit.Test

class ShuffleGridTest {

    private val grid = ShuffleGrid(columns = 4, rows = 5, reservedColumns = 4)

    @Test
    fun permute_movesEveryIconToAnotherUsedCell() {
        val cells = listOf(Cell(0, 0, 1), Cell(0, 3, 4), Cell(1, 2, 0), Cell(1, 1, 1), Cell(1, 3, 3))

        repeat(100) { seed ->
            val result = ShuffleGrid.permute(cells, Random(seed))

            assertThat(result).containsExactlyElementsIn(cells)
            cells.indices.forEach { assertThat(result[it]).isNotEqualTo(cells[it]) }
        }
    }

    @Test
    fun permute_twoCellsAlwaysSwap() {
        val cells = listOf(Cell(0, 0, 1), Cell(0, 1, 1))

        assertThat(ShuffleGrid.permute(cells, Random(1))).containsExactly(Cell(0, 1, 1), Cell(0, 0, 1)).inOrder()
    }

    @Test
    fun permute_singleCellStays() {
        val cells = listOf(Cell(0, 2, 2))

        assertThat(ShuffleGrid.permute(cells)).isEqualTo(cells)
    }

    @Test
    fun permute_sameSeedGivesSameResult() {
        val cells = (0 until 8).map { Cell(0, it % 4, 1 + it / 4) }

        assertThat(ShuffleGrid.permute(cells, Random(42))).isEqualTo(ShuffleGrid.permute(cells, Random(42)))
    }

    @Test
    fun acceptRestorable_restoresEverythingThatFits() {
        val current = listOf(icon(1, 0, 1), icon(2, 1, 1))
        val saved = listOf(icon(1, 2, 3), icon(2, 3, 3))

        assertThat(grid.acceptRestorable(saved, current)).containsExactlyElementsIn(saved)
    }

    @Test
    fun acceptRestorable_skipsItemsThatNoLongerExist() {
        val current = listOf(icon(1, 0, 1))
        val saved = listOf(icon(1, 2, 3), icon(99, 3, 3))

        assertThat(grid.acceptRestorable(saved, current).map { it.id }).containsExactly(1)
    }

    @Test
    fun acceptRestorable_searchContainerOnlyBlocksTheFirstScreen() {
        val current = listOf(icon(1, 0, 1, screen = 1))
        val saved = listOf(icon(1, 0, 0, screen = 1))

        assertThat(grid.acceptRestorable(saved, current)).containsExactlyElementsIn(saved)
    }

    @Test
    fun acceptRestorable_noSearchContainerWhenSmartspaceDisabled() {
        val noSearch = ShuffleGrid(columns = 4, rows = 5, reservedColumns = ShuffleGrid.reservedColumns(4, smartspaceEnabled = false))
        val saved = listOf(icon(1, 0, 0))

        assertThat(noSearch.acceptRestorable(saved, listOf(icon(1, 0, 1)))).containsExactlyElementsIn(saved)
    }

    @Test
    fun acceptRestorable_skipsOutOfBoundsAndSearchContainerCells() {
        val current = listOf(icon(1, 0, 1), icon(2, 1, 1), icon(3, 2, 1))
        // Saved on a bigger grid, and under the search container.
        val saved = listOf(icon(1, 4, 1), icon(2, 0, 5), icon(3, 1, 0))

        assertThat(grid.acceptRestorable(saved, current)).isEmpty()
    }

    @Test
    fun acceptRestorable_itemsAddedAfterSaveBlockTheirCells() {
        val newIcon = icon(5, 2, 2)
        val current = listOf(icon(1, 0, 1), newIcon)
        val saved = listOf(icon(1, 2, 2))

        assertThat(grid.acceptRestorable(saved, current)).isEmpty()
    }

    @Test
    fun acceptRestorable_anchorsWinOverIcons() {
        val widget = Placement(id = 1, screenId = 0, cellX = 0, cellY = 3, spanX = 2, spanY = 2, priority = 0)
        val icon = icon(2, 3, 1).copy(priority = 2)
        val current = listOf(widget, icon)
        // Both saved into an overlapping region: the widget must win.
        val savedWidget = widget.copy(cellY = 1)
        val savedIcon = icon.copy(cellX = 1, cellY = 2)

        val accepted = grid.acceptRestorable(listOf(savedIcon, savedWidget), current)

        assertThat(accepted).containsExactly(savedWidget)
    }

    @Test
    fun acceptRestorable_skippedItemKeepsBlockingItsCurrentCell() {
        // Icon 1 cannot go back because icon 3 (not saved) sits on its saved cell, so icon 1 stays
        // at (1,1). Icon 2 was saved at (1,1), so it must also be skipped.
        val current = listOf(icon(1, 1, 1), icon(2, 3, 4), icon(3, 0, 2))
        val saved = listOf(icon(1, 0, 2), icon(2, 1, 1))

        assertThat(grid.acceptRestorable(saved, current)).isEmpty()
    }

    @Test
    fun acceptRestorable_iconsCanSwapPlaces() {
        val current = listOf(icon(1, 0, 1), icon(2, 1, 1))
        val saved = listOf(icon(1, 1, 1), icon(2, 0, 1))

        assertThat(grid.acceptRestorable(saved, current)).containsExactlyElementsIn(saved)
    }

    private fun icon(id: Int, x: Int, y: Int, screen: Int = 0) = Placement(id, screen, x, y)
}
