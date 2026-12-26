package compose.iot.core.transfer

import compose.iot.core.Board
import compose.iot.core.Source
import compose.iot.core.Workspace
import compose.iot.core.newId
import compose.iot.core.validateEndpoint

internal data class Binding(
    val existingId: String? = null,
    val address: String = "",
)

internal fun SourceSpec.bindingIssue(
    binding: Binding,
    local: List<Source>,
): String? {
    if (binding.existingId != null) {
        return if (local.any { it.id == binding.existingId && it.protocol == protocol }) null else "请重新选择同协议的数据源"
    }
    val address = binding.address.trim()
    if (address.isEmpty()) return "请填写地址或绑定已有数据源"
    if (address.length > 1024) return "服务器地址过长"
    return validateEndpoint(protocol, address)
}

internal data class ImportPlan(
    val before: Workspace,
    val after: Workspace,
    val conflicts: List<String>,
    val replaceEmptyHome: Boolean,
    val restorePolicy: Boolean,
)

private class Names {
    private val used = hashMapOf<String, MutableSet<String>>()

    private val suffixes = hashMapOf<Pair<String, String>, Int>()

    fun reserve(
        scope: String,
        name: String,
    ) = used.getOrPut(scope) { hashSetOf() }.add(name)

    fun add(
        scope: String,
        name: String,
    ): String {
        if (reserve(scope, name)) return name
        val prefix = name.take(240).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }
        val key = scope to prefix
        var n = suffixes[key] ?: 1
        var candidate: String
        do {
            candidate = prefix + if (n == 1) "（导入）" else "（导入 $n）"
            n++
        } while (!reserve(scope, candidate))
        suffixes[key] = n
        return candidate
    }
}

/** Produce the exact immutable result to show before confirmation. Never update an existing object by imported ID. */
internal fun planImport(
    base: Workspace,
    file: TransferFile,
    bindings: Map<String, Binding>,
): ImportPlan {
    val conflicts = mutableListOf<String>()
    val names = Names()
    val endpoints = hashSetOf<String>()
    val topics = hashSetOf<Pair<String, String>>()
    val baseDevices = base.devices.associateBy { it.id }
    val pristine =
        base.sources.isEmpty() && base.devices.isEmpty() && base.points.isEmpty() && base.rules.isEmpty() &&
            (base.boards.isEmpty() || base.boards.singleOrNull()?.let { it.name == "首页" && it.tiles.isEmpty() } == true)
    for (source in base.sources) {
        names.reserve("source", source.name)
        origin(source.url)?.let { endpoints.add(it) }
    }
    for (device in base.devices) {
        names.reserve("device:${device.sourceId}", device.name)
    }
    for (point in base.points) {
        baseDevices[point.deviceId]?.let { topics.add(it.sourceId to point.topic) }
    }
    // IDs are always remapped; only show collisions that affect the user's names or connections.
    if (!pristine) base.boards.forEach { names.reserve("board", it.name) }

    fun uniqueName(
        scope: String,
        kind: String,
        original: String,
    ): String {
        val name = names.add(scope, original)
        if (name != original) conflicts.add("$kind「$original」同名，改为「$name」")
        return name
    }

    val sources = mutableListOf<Source>()
    val bound = hashSetOf<String>()
    val sourceIds =
        file.sources.associate { spec ->
            val binding = bindings[spec.id] ?: Binding(address = spec.url)
            spec.bindingIssue(binding, base.sources)?.let { throw TransferIssue("「${spec.name}」$it") }
            val id =
                if (binding.existingId != null) {
                    val existing = base.sources.first { it.id == binding.existingId }
                    bound.add(spec.id)
                    val label = if (spec.name == existing.name) "复用「${existing.name}」" else "「${spec.name}」绑定到「${existing.name}」"
                    conflicts.add("$label，保留本机连接与凭据")
                    existing.id
                } else {
                    val source = spec.newSource(binding.address.trim())
                    origin(source.url)?.let { if (!endpoints.add(it)) conflicts.add("数据源「${spec.name}」地址重复，仍新增为独立停用源") }
                    sources.add(source.copy(name = uniqueName("source", "数据源", spec.name)))
                    source.id
                }
            spec.id to id
        }
    val deviceIds = hashMapOf<String, String>()
    val deviceSources = hashMapOf<String, String>()
    val devices =
        file.devices.map { device ->
            val sourceId = sourceIds.getValue(device.sourceId)
            val id = newId()
            deviceIds[device.id] = id
            deviceSources[device.id] = device.sourceId
            device.copy(
                id = id,
                sourceId = sourceId,
                name = uniqueName("device:$sourceId", "设备", device.name),
                enabled = device.enabled && device.sourceId !in bound,
            )
        }
    val pointIds = hashMapOf<String, String>()
    val boundPoints = hashSetOf<String>()
    val points =
        file.points.map { point ->
            val source = deviceSources.getValue(point.deviceId)
            if (source in bound) {
                boundPoints.add(point.id)
                if (sourceIds.getValue(source) to point.topic in topics) {
                    conflicts.add("数据点「${point.name}」与本机共用 ${point.topic}，不合并读数或历史")
                }
            }
            val id = newId()
            pointIds[point.id] = id
            val deviceId = deviceIds.getValue(point.deviceId)
            point.copy(id = id, deviceId = deviceId, name = uniqueName("point:$deviceId", "数据点", point.name))
        }
    val boards =
        file.boards.map { board ->
            val tiles =
                board.tiles.map { tile ->
                    tile.copy(id = newId(), pointId = if (tile.pointId.isEmpty()) "" else pointIds.getValue(tile.pointId))
                }
            Board(name = uniqueName("board", "面板", board.name), tiles = tiles)
        }
    val rules =
        file.rules.map { rule ->
            rule.copy(id = newId(), pointId = pointIds.getValue(rule.pointId), enabled = rule.enabled && rule.pointId !in boundPoints)
        }
    val defaults = Workspace(boards = emptyList())
    val policy = file.policy?.takeIf { pristine && base.historyDays == defaults.historyDays && base.historyLimit == defaults.historyLimit }
    if (file.policy != null && policy == null && (file.policy.days != base.historyDays || file.policy.limit != base.historyLimit)) {
        conflicts.add("历史保留策略不同，保留本机 ${base.historyDays} 天、每点 ${base.historyLimit} 条")
    }
    val after =
        base.copy(
            sources = base.sources + sources,
            devices = base.devices + devices,
            points = base.points + points,
            boards = if (pristine) boards else base.boards + boards,
            rules = base.rules + rules,
            historyDays = policy?.days ?: base.historyDays,
            historyLimit = policy?.limit ?: base.historyLimit,
        )
    return ImportPlan(base, after, conflicts, replaceEmptyHome = pristine && base.boards.isNotEmpty(), restorePolicy = policy != null)
}
