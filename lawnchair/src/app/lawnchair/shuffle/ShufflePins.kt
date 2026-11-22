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
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.ui.popup.LauncherOptionsPopup
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.shortcuts.ShortcutKey
import com.android.launcher3.util.ComponentKey

/** Apps the user keeps in place, so that shuffle never moves them. */
object ShufflePins {

    /** Loose 1x1 app icons and deep shortcuts are the only items that shuffle moves. */
    fun isMovable(item: ItemInfo): Boolean = (item.itemType == Favorites.ITEM_TYPE_APPLICATION || item.itemType == Favorites.ITEM_TYPE_DEEP_SHORTCUT) &&
        item.spanX == 1 &&
        item.spanY == 1

    /** A deep shortcut is kept on its own, apart from its app's icon and other shortcuts. */
    fun pinKey(item: ItemInfo): String? = if (item.itemType == Favorites.ITEM_TYPE_DEEP_SHORTCUT) {
        ShortcutKey.fromItemInfo(item).toString()
    } else {
        item.targetComponent?.let { ComponentKey(it, item.user).toString() }
    }

    fun pinnedKeys(context: Context): Set<String> = PreferenceManager2.getInstance(context).shufflePinnedApps.firstCached()

    /** Shuffle is on when it is in the home screen menu. "Keep in place" is offered only then. */
    fun isShuffleEnabled(context: Context): Boolean = LauncherOptionsPopup.isShuffleEnabled(PreferenceManager2.getInstance(context).launcherPopupOrder.firstCached())

    fun isPinned(context: Context, item: ItemInfo): Boolean {
        val key = pinKey(item) ?: return false
        return key in pinnedKeys(context)
    }

    suspend fun togglePinned(context: Context, item: ItemInfo) {
        val key = pinKey(item) ?: return
        val pinned = PreferenceManager2.getInstance(context).shufflePinnedApps
        val current = pinned.firstCached()
        pinned.set(if (key in current) current - key else current + key)
    }
}
