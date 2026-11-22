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

import android.content.ContentValues
import android.content.Context
import android.util.Log
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherModel
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.shortcuts.ShortcutKey
import com.android.launcher3.util.Executors

/** Moves each loose app icon on the home screen to the cell of another one. */
class ShuffleManager(
    private val context: Context,
    private val model: LauncherModel,
) {

    /** What [undo] needs to reverse one shuffle. */
    class Shuffled(val previous: List<ShuffleGrid.Placement>, val createdRestorePoint: Boolean)

    fun shuffleNow(
        onShuffled: (Shuffled) -> Unit,
        onNothingToShuffle: () -> Unit,
        onFailure: () -> Unit,
    ) {
        val autoSave = PreferenceManager2.getInstance(context).shuffleAutoSaveLayout.firstCached()
        model.loadAsync { dataModel ->
            val shuffled = if (dataModel == null) {
                null
            } else {
                runCatching { shuffle(dataModel, autoSave) }.onFailure { Log.e(TAG, "Shuffle failed", it) }.getOrNull()
            }
            // The reload after the write closes floating views such as the snackbar, so report back
            // after the loader task that it queued on this executor.
            Executors.MODEL_EXECUTOR.post {
                Executors.MAIN_EXECUTOR.execute {
                    when {
                        shuffled == null -> onFailure()
                        shuffled.previous.isEmpty() -> onNothingToShuffle()
                        else -> onShuffled(shuffled)
                    }
                }
            }
        }
    }

    /**
     * Moves the icons back. If every icon goes back and the shuffle saved the automatic restore
     * point, Undo removes it, so that the next shuffle saves the layout as it is then. After a
     * partial Undo the restore point stays.
     */
    fun undo(shuffled: Shuffled, onPartial: () -> Unit, onFailure: () -> Unit) {
        model.loadAsync { dataModel ->
            val result = if (dataModel == null) {
                null
            } else {
                runCatching { restorePositions(context, model, dataModel, shuffled.previous) }
                    .onFailure { Log.e(TAG, "Undo failed", it) }
                    .getOrNull()
            }
            when {
                result == null -> Executors.MAIN_EXECUTOR.execute(onFailure)
                result.skipped > 0 -> Executors.MAIN_EXECUTOR.execute(onPartial)
                shuffled.createdRestorePoint -> LayoutSnapshotManager(context, model).deleteAutoSnapshot()
            }
        }
    }

    /** Runs on the model thread. Returns an empty [Shuffled] if fewer than 2 icons can move. */
    private fun shuffle(dataModel: BgDataModel, autoSave: Boolean): Shuffled {
        val pinned = ShufflePins.pinnedKeys(context)
        val previous = synchronized(dataModel) { dataModel.desktopItems() }
            .filter { ShufflePins.isMovable(it) && ShufflePins.pinKey(it) !in pinned }
            .map { it.toPlacement() }
        if (previous.size < 2) return Shuffled(emptyList(), createdRestorePoint = false)

        val snapshots = LayoutSnapshotManager(context, model)
        val createdRestorePoint = autoSave && snapshots.saveAutoSnapshotIfNeeded(dataModel)
        val cells = ShuffleGrid.permute(previous.map { ShuffleGrid.Cell(it.screenId, it.cellX, it.cellY) })
        try {
            model.writePositions(
                previous.zip(cells) { item, cell -> item.copy(screenId = cell.screenId, cellX = cell.cellX, cellY = cell.cellY) },
            )
        } catch (e: Exception) {
            if (createdRestorePoint) snapshots.deleteAutoSnapshot()
            throw e
        }
        return Shuffled(previous, createdRestorePoint)
    }

    private companion object {
        const val TAG = "ShuffleManager"
    }
}

internal fun BgDataModel.desktopItems(): List<ItemInfo> = itemsIdMap.filter { it.container == Favorites.CONTAINER_DESKTOP }

internal fun ItemInfo.toPlacement(priority: Int = 0) = ShuffleGrid.Placement(id, screenId, cellX, cellY, spanX, spanY, priority)

/**
 * Identifies what an item is, so that a restore point never moves a different item that reuses an
 * ID, for example after a backup is restored. A folder title is left out, because folders can be
 * renamed, also by auto-labeling.
 */
internal fun ItemInfo.identityKey(): String {
    val what = when {
        itemType == Favorites.ITEM_TYPE_DEEP_SHORTCUT -> ShortcutKey.fromItemInfo(this).toString()
        itemType == Favorites.ITEM_TYPE_FOLDER || itemType == Favorites.ITEM_TYPE_APP_PAIR -> ""
        this is LauncherAppWidgetInfo -> "${providerName?.flattenToShortString()}#$appWidgetId"
        else -> targetComponent?.flattenToShortString()
    }
    return "$itemType/$what/${user.hashCode()}"
}

/** [skipped] counts items that still exist but stayed where they are. */
internal class RestoreResult(val moved: Int, val skipped: Int)

/**
 * Moves the items in [saved] back to their saved cells where the placement rules allow it. An item
 * whose [identityKeys] entry does not match the current item is left out, and is not counted.
 */
internal fun restorePositions(
    context: Context,
    model: LauncherModel,
    dataModel: BgDataModel,
    saved: List<ShuffleGrid.Placement>,
    identityKeys: Map<Int, String> = emptyMap(),
): RestoreResult {
    val currentItems = synchronized(dataModel) { dataModel.desktopItems() }
    val current = currentItems.map { it.toPlacement(it.restorePriority()) }
    val currentById = current.associateBy { it.id }
    val keyById = currentItems.associate { it.id to it.identityKey() }
    val existing = saved.filter { it.id in currentById }
    // Only the position is restored, so check it with the item's current span.
    val candidates = existing
        .filter { identityKeys[it.id] == null || identityKeys[it.id] == keyById[it.id] }
        .map { item -> currentById.getValue(item.id).let { item.copy(spanX = it.spanX, spanY = it.spanY, priority = it.priority) } }
    val accepted = shuffleGrid(context).acceptRestorable(candidates, current)
    if (accepted.isNotEmpty()) model.writePositions(accepted)
    return RestoreResult(moved = accepted.size, skipped = candidates.size - accepted.size)
}

/** Widgets go first, then folders and app pairs, so that an overlap skips an icon. */
private fun ItemInfo.restorePriority(): Int = when (itemType) {
    Favorites.ITEM_TYPE_APPWIDGET, Favorites.ITEM_TYPE_CUSTOM_APPWIDGET -> 0
    Favorites.ITEM_TYPE_FOLDER, Favorites.ITEM_TYPE_APP_PAIR -> 1
    else -> 2
}

private fun LauncherModel.writePositions(items: List<ShuffleGrid.Placement>) {
    val db = modelDbController
    db.newTransaction().use { transaction ->
        for (item in items) {
            val values = ContentValues().apply {
                put(Favorites.SCREEN, item.screenId)
                put(Favorites.CELLX, item.cellX)
                put(Favorites.CELLY, item.cellY)
            }
            db.update(values, "${Favorites._ID} = ?", arrayOf(item.id.toString()))
        }
        transaction.commit()
    }
    forceReload()
}

private fun shuffleGrid(context: Context): ShuffleGrid {
    val idp = InvariantDeviceProfile.INSTANCE.get(context)
    val smartspace = PreferenceManager2.getInstance(context).enableSmartspace.firstCached()
    return ShuffleGrid(idp.numColumns, idp.numRows, ShuffleGrid.reservedColumns(idp.numSearchContainerColumns, smartspace))
}
