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

import org.json.JSONArray
import org.json.JSONObject

/**
 * A saved home screen layout. Item IDs only match within one grid database, so [gridKey] holds the
 * database file and [identityKeys] what each item was.
 */
data class LayoutSnapshot(
    val origin: String,
    val gridKey: String,
    val items: List<ShuffleGrid.Placement>,
    val identityKeys: Map<Int, String> = emptyMap(),
) {

    fun toJson(): String {
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("screen", it.screenId)
                    .put("cellX", it.cellX)
                    .put("cellY", it.cellY)
                    .put("spanX", it.spanX)
                    .put("spanY", it.spanY)
                    .putOpt("key", identityKeys[it.id]),
            )
        }
        return JSONObject()
            .put("version", VERSION)
            .put("origin", origin)
            .put("grid", gridKey)
            .put("items", array)
            .toString()
    }

    companion object {
        const val ORIGIN_MANUAL = "manual"
        const val ORIGIN_AUTO = "auto"
        private const val VERSION = 2

        fun fromJson(json: String): LayoutSnapshot {
            val obj = JSONObject(json)
            val array = obj.getJSONArray("items")
            val identityKeys = HashMap<Int, String>()
            val items = List(array.length()) { i ->
                val item = array.getJSONObject(i)
                if (item.has("key")) identityKeys[item.getInt("id")] = item.getString("key")
                ShuffleGrid.Placement(
                    id = item.getInt("id"),
                    screenId = item.getInt("screen"),
                    cellX = item.getInt("cellX"),
                    cellY = item.getInt("cellY"),
                    spanX = item.getInt("spanX"),
                    spanY = item.getInt("spanY"),
                )
            }
            return LayoutSnapshot(obj.getString("origin"), obj.getString("grid"), items, identityKeys)
        }

        /**
         * Whether to save a restore point before a shuffle. An existing one is kept, so that it
         * holds the layout from before the first shuffle, unless it is an automatic one for another
         * grid.
         */
        fun needsAutoSave(existing: LayoutSnapshot?, gridKey: String): Boolean = existing == null || (existing.origin == ORIGIN_AUTO && existing.gridKey != gridKey)
    }
}
