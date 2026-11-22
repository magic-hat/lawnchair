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

import app.lawnchair.shuffle.LayoutSnapshot.Companion.ORIGIN_AUTO
import app.lawnchair.shuffle.LayoutSnapshot.Companion.ORIGIN_MANUAL
import app.lawnchair.shuffle.ShuffleGrid.Placement
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LayoutSnapshotTest {

    private val grid = "launcher_6_4_4.db"

    @Test
    fun json_roundTripKeepsEveryField() {
        val snapshot = LayoutSnapshot(
            ORIGIN_MANUAL,
            grid,
            listOf(Placement(1, 0, 2, 3), Placement(7, 1, 0, 1, spanX = 4, spanY = 2)),
            mapOf(1 to "0/com.example/.Main/0"),
        )

        assertThat(LayoutSnapshot.fromJson(snapshot.toJson())).isEqualTo(snapshot)
    }

    @Test
    fun needsAutoSave_whenThereIsNoRestorePoint() {
        assertThat(LayoutSnapshot.needsAutoSave(null, grid)).isTrue()
    }

    @Test
    fun needsAutoSave_keepsTheAutoRestorePointFromBeforeTheFirstShuffle() {
        val existing = LayoutSnapshot(ORIGIN_AUTO, grid, emptyList())

        assertThat(LayoutSnapshot.needsAutoSave(existing, grid)).isFalse()
    }

    @Test
    fun needsAutoSave_neverReplacesAManualRestorePoint() {
        assertThat(LayoutSnapshot.needsAutoSave(LayoutSnapshot(ORIGIN_MANUAL, grid, emptyList()), grid)).isFalse()
        assertThat(LayoutSnapshot.needsAutoSave(LayoutSnapshot(ORIGIN_MANUAL, "other.db", emptyList()), grid)).isFalse()
    }

    @Test
    fun needsAutoSave_replacesAnAutoRestorePointForAnotherGrid() {
        val existing = LayoutSnapshot(ORIGIN_AUTO, "launcher_5_5_5.db", emptyList())

        assertThat(LayoutSnapshot.needsAutoSave(existing, grid)).isTrue()
    }
}
