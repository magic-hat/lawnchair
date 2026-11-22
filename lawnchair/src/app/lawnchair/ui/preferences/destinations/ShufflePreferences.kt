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

package app.lawnchair.ui.preferences.destinations

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.lawnchair.preferences.getAdapter
import app.lawnchair.preferences2.preferenceManager2
import app.lawnchair.shuffle.LayoutSnapshot
import app.lawnchair.shuffle.LayoutSnapshotManager
import app.lawnchair.ui.popup.LauncherOptionPopupItem
import app.lawnchair.ui.popup.LauncherOptionsPopup
import app.lawnchair.ui.popup.toLauncherOptions
import app.lawnchair.ui.popup.toOptionOrderString
import app.lawnchair.ui.preferences.components.controls.ClickablePreference
import app.lawnchair.ui.preferences.components.controls.SwitchPreference
import app.lawnchair.ui.preferences.components.layout.ExpandAndShrink
import app.lawnchair.ui.preferences.components.layout.PreferenceGroup
import com.android.launcher3.LauncherAppState
import com.android.launcher3.R

@Composable
fun ShufflePreferenceGroup(
    modifier: Modifier = Modifier,
) {
    val prefs = preferenceManager2()
    val context = LocalContext.current
    val popupOrder = prefs.launcherPopupOrder.getAdapter()
    val enabled = LauncherOptionsPopup.isShuffleEnabled(popupOrder.state.value)
    val locked = prefs.lockHomeScreen.getAdapter().state.value
    val snapshots = { LayoutSnapshotManager(context, LauncherAppState.getInstance(context).model) }
    PreferenceGroup(
        heading = stringResource(id = R.string.shuffle_label),
        modifier = modifier,
    ) {
        SwitchPreference(
            checked = enabled,
            onCheckedChange = { popupOrder.onChange(withShuffle(popupOrder.state.value, it)) },
            label = stringResource(id = R.string.shuffle_enable_label),
            description = stringResource(id = R.string.shuffle_enable_description),
        )
        ExpandAndShrink(visible = enabled) {
            SwitchPreference(
                adapter = prefs.shuffleAutoSaveLayout.getAdapter(),
                label = stringResource(id = R.string.shuffle_auto_save_label),
                description = stringResource(id = R.string.shuffle_auto_save_description),
            )
        }
        ExpandAndShrink(visible = enabled) {
            ClickablePreference(
                label = stringResource(id = R.string.shuffle_save_layout_label),
                confirmationText = stringResource(id = R.string.shuffle_save_layout_confirm),
                onClick = {
                    snapshots().saveSnapshot(
                        LayoutSnapshot.ORIGIN_MANUAL,
                        onSuccess = { context.toast(R.string.shuffle_save_layout_complete) },
                        onFailure = { context.toast(R.string.shuffle_save_layout_failed) },
                    )
                },
            )
        }
        ExpandAndShrink(visible = enabled) {
            ClickablePreference(
                label = stringResource(id = R.string.shuffle_restore_layout_label),
                subtitle = if (locked) stringResource(id = R.string.home_screen_locked) else null,
                confirmationText = if (locked) null else stringResource(id = R.string.shuffle_restore_layout_confirm),
                onClick = {
                    if (locked) return@ClickablePreference
                    snapshots().restoreSnapshot(
                        onSuccess = { context.toast(R.string.shuffle_restore_layout_complete) },
                        onPartial = { context.toast(R.string.shuffle_restore_layout_partial) },
                        onMissing = { context.toast(R.string.shuffle_restore_layout_no_snapshot) },
                        onOtherGrid = { context.toast(R.string.shuffle_restore_layout_other_grid) },
                        onFailure = { context.toast(R.string.shuffle_restore_layout_failed) },
                    )
                },
            )
        }
    }
}

/** Adds the entry if the saved order does not have it yet. */
private fun withShuffle(popupOrder: String, show: Boolean): String {
    val options = popupOrder.toLauncherOptions()
    val updated = if (options.any { it.identifier == "shuffle" }) {
        options.map { if (it.identifier == "shuffle") it.copy(isEnabled = show) else it }
    } else {
        options + LauncherOptionPopupItem("shuffle", show)
    }
    return updated.toOptionOrderString()
}

private fun Context.toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
