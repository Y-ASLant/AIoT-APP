package compose.iot.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Old workspaces and v1 exports may contain a retired protocol. Never map it to a live endpoint. */
internal class RetiredSources(
    val document: JsonObject,
    val sourceIds: Set<String>,
    val pointIds: Set<String>,
)

internal fun removeRetiredSources(text: String): RetiredSources? {
    if ("\"DEMO\"" !in text) return null
    val root = Json.parseToJsonElement(text).jsonObject
    val removedSources = mutableSetOf<String>()
    val removedDevices = mutableSetOf<String>()
    val removedPoints = mutableSetOf<String>()

    fun JsonObject.field(key: String) = requireNotNull(get(key)).jsonPrimitive.content

    fun retain(
        key: String,
        removed: MutableSet<String>,
        discard: (JsonObject) -> Boolean,
    ): JsonArray =
        JsonArray(
            root[key]?.jsonArray.orEmpty().filterNot { entry ->
                val item = entry.jsonObject
                if (!discard(item)) return@filterNot false
                removed.add(item.field("id"))
                true
            },
        )

    val sources = retain("sources", removedSources) { it.field("protocol") == "DEMO" }
    if (removedSources.isEmpty()) return null
    val devices = retain("devices", removedDevices) { it.field("sourceId") in removedSources }
    val points = retain("points", removedPoints) { it.field("deviceId") in removedDevices }
    val boards =
        requireNotNull(root["boards"]).jsonArray.mapNotNull { entry ->
            val board = entry.jsonObject
            val tiles = board["tiles"]?.jsonArray.orEmpty()
            val kept = tiles.filterNot { it.jsonObject.field("pointId") in removedPoints }
            when {
                kept.size == tiles.size -> board
                kept.isEmpty() -> null
                else -> JsonObject(board + ("tiles" to JsonArray(kept)))
            }
        }
    val rules = root["rules"]?.jsonArray.orEmpty().filterNot { it.jsonObject.field("pointId") in removedPoints }
    val document =
        JsonObject(
            root +
                mapOf(
                    "sources" to sources,
                    "devices" to devices,
                    "points" to points,
                    "boards" to JsonArray(boards),
                    "rules" to JsonArray(rules),
                ),
        )
    return RetiredSources(document, removedSources, removedPoints)
}
