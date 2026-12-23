package io.github.first_uninteresting_username.ahoy.logic

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class CallKind { INCOMING, OUTGOING, MISSED, REJECTED, BLOCKED, VOICEMAIL }

data class LoggedCall(
    val id: Long,
    /** Empty when the caller's number was hidden. */
    val number: String,
    val cachedName: String?,
    val kind: CallKind,
    val time: Long,
    val seconds: Long,
)

/** Back-to-back calls with the same number on the same day, newest first. */
data class CallGroup(val calls: List<LoggedCall>, val day: LocalDate) {
    val latest get() = calls.first()
}

fun groupCalls(calls: List<LoggedCall>, zone: ZoneId = ZoneId.systemDefault()): List<CallGroup> {
    val groups = mutableListOf<CallGroup>()
    for (call in calls) {
        val day = Instant.ofEpochMilli(call.time).atZone(zone).toLocalDate()
        val last = groups.lastOrNull()
        if (last != null && last.day == day && numberKey(last.latest.number) == numberKey(call.number)) {
            groups[groups.lastIndex] = last.copy(calls = last.calls + call)
        } else {
            groups += CallGroup(listOf(call), day)
        }
    }
    return groups
}
