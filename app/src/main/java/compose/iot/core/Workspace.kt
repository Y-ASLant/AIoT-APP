package compose.iot.core

/** A board owns placement only. Deleting a tile must never remove a point or its samples. */
internal fun Workspace.cleanReferences(): Workspace {
    val sourceIds = sources.mapTo(hashSetOf()) { it.id }
    require(sourceIds.size == sources.size && sourceIds.none { it.isBlank() || it.startsWith('@') })
    val keptDevices = devices.filter { it.sourceId in sourceIds }
    val deviceIds = keptDevices.mapTo(hashSetOf()) { it.id }
    val keptPoints = points.filter { it.deviceId in deviceIds }
    val pointIds = keptPoints.mapTo(hashSetOf()) { it.id }
    require(deviceIds.size == keptDevices.size && pointIds.size == keptPoints.size)
    return copy(
        devices = keptDevices,
        points = keptPoints,
        boards =
            boards.ifEmpty { listOf(Board(name = "首页")) }.map { board ->
                board.copy(tiles = board.tiles.filter { it.control == Control.VIDEO || it.pointId in pointIds })
            },
        rules = rules.filter { it.pointId in pointIds },
    )
}

internal class Routes(
    config: Workspace,
) {
    val sources = config.sources.associateBy { it.id }
    private val devices = config.devices.associateBy { it.id }
    val points = config.points.associateBy { it.id }
    val bySource: Map<String, Map<String, List<Point>>> =
        config.points
            .asSequence()
            .filter { it.enabled && devices[it.deviceId]?.enabled == true }
            .groupBy { devices.getValue(it.deviceId).sourceId }
            .mapValues { (_, points) -> points.groupBy { it.topic } }

    fun enabledSource(point: Point): Source? {
        val device = devices[point.deviceId]?.takeIf { it.enabled && point.enabled } ?: return null
        return sources[device.sourceId]?.takeIf { it.enabled }
    }
}
