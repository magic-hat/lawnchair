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

import android.content.Context
import android.util.Log
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherModel
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.util.Executors

/** Keeps one restore point of the home screen layout. */
class LayoutSnapshotManager(
    private val context: Context,
    private val model: LauncherModel,
) {

    private val prefs get() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gridKey get() = InvariantDeviceProfile.INSTANCE.get(context).dbFile

    private fun read(): LayoutSnapshot? = prefs.getString(KEY_SNAPSHOT, null)?.let { json ->
        runCatching { LayoutSnapshot.fromJson(json) }.onFailure { Log.w(TAG, "Unreadable restore point", it) }.getOrNull()
    }

    /** Replaces any restore point. */
    fun saveSnapshot(origin: String, onSuccess: () -> Unit, onFailure: () -> Unit) {
        model.loadAsync { dataModel ->
            val saved = dataModel != null && runCatching { write(origin, dataModel) }
                .onFailure { Log.e(TAG, "Saving the layout failed", it) }
                .getOrDefault(false)
            Executors.MAIN_EXECUTOR.execute(if (saved) onSuccess else onFailure)
        }
    }

    /**
     * Runs on the model thread, so that no other save can come between the check and the write.
     * Returns true if it saved the automatic restore point, and throws if the write fails.
     */
    internal fun saveAutoSnapshotIfNeeded(dataModel: BgDataModel): Boolean {
        if (!LayoutSnapshot.needsAutoSave(read(), gridKey)) return false
        check(write(LayoutSnapshot.ORIGIN_AUTO, dataModel)) { "Saving the restore point failed" }
        return true
    }

    private fun write(origin: String, dataModel: BgDataModel): Boolean {
        val items = synchronized(dataModel) { dataModel.desktopItems() }
        val snapshot = LayoutSnapshot(
            origin,
            gridKey,
            items.map { it.toPlacement() },
            items.associate { it.id to it.identityKey() },
        )
        return prefs.edit().putString(KEY_SNAPSHOT, snapshot.toJson()).commit()
    }

    fun deleteAutoSnapshot() {
        if (read()?.origin == LayoutSnapshot.ORIGIN_AUTO) prefs.edit().remove(KEY_SNAPSHOT).apply()
    }

    /**
     * An automatic restore point is used up once fully restored, so the next shuffle saves a new
     * one. If some items cannot go back, it is kept and [onPartial] runs.
     */
    fun restoreSnapshot(
        onSuccess: () -> Unit,
        onPartial: () -> Unit,
        onMissing: () -> Unit,
        onOtherGrid: () -> Unit,
        onFailure: () -> Unit,
    ) {
        val snapshot = read()
        if (snapshot == null) {
            Executors.MAIN_EXECUTOR.execute(onMissing)
            return
        }
        if (snapshot.gridKey != gridKey) {
            Executors.MAIN_EXECUTOR.execute(onOtherGrid)
            return
        }
        model.loadAsync { dataModel ->
            val result = if (dataModel == null) {
                null
            } else {
                runCatching { restorePositions(context, model, dataModel, snapshot.items, snapshot.identityKeys) }
                    .onFailure { Log.e(TAG, "Restoring the layout failed", it) }
                    .getOrNull()
            }
            if (result != null && result.skipped == 0) deleteAutoSnapshot()
            Executors.MAIN_EXECUTOR.execute(
                when {
                    result == null -> onFailure
                    result.skipped > 0 -> onPartial
                    else -> onSuccess
                },
            )
        }
    }

    private companion object {
        const val TAG = "LayoutSnapshotManager"
        const val PREFS_NAME = "shuffle_layout_snapshot"
        const val KEY_SNAPSHOT = "snapshot"
    }
}
