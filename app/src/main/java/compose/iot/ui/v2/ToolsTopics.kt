package compose.iot.ui.v2

import compose.iot.core.LogEntry

/** Matches a validated MQTT filter, including empty levels and the special $ namespace. */
internal fun matchesTopic(
    filter: String,
    topic: String,
): Boolean {
    if (filter.isEmpty()) return true
    if (topic.startsWith('$') && !filter.startsWith('$')) return false
    var f = 0
    var t = 0
    while (true) {
        if (filter.getOrNull(f) == '#') return true
        val filterEnd = filter.indexOf('/', f).let { if (it < 0) filter.length else it }
        val topicEnd = topic.indexOf('/', t).let { if (it < 0) topic.length else it }
        val length = filterEnd - f
        if (filter.getOrNull(f) != '+' && (length != topicEnd - t || !filter.regionMatches(f, topic, t, length))) return false
        if (filterEnd == filter.length) return topicEnd == topic.length
        f = filterEnd + 1
        if (topicEnd == topic.length) return filter.getOrNull(f) == '#'
        t = topicEnd + 1
    }
}

internal class TopicNode(
    val path: String,
) {
    var received = 0
    var exact = 0
}

/** Only expand one level at a time, so even deeply nested topics cannot overflow the stack. */
internal fun receivedTopics(
    entries: List<LogEntry>,
    parent: String?,
): List<TopicNode> {
    val prefix = if (parent == null) "" else "$parent/"
    val children = sortedMapOf<String, TopicNode>()
    for (entry in entries) {
        val topic = entry.topic
        if (entry.kind != "收到" || !topic.startsWith(prefix)) continue
        val end = topic.indexOf('/', prefix.length)
        val path = if (end < 0) topic else topic.substring(0, end)
        val node = children.getOrPut(path) { TopicNode(path) }
        node.received++
        if (end < 0) node.exact++
    }
    return children.values.toList()
}
