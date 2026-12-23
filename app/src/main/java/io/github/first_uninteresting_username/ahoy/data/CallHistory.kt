package io.github.first_uninteresting_username.ahoy.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.provider.CallLog.Calls
import android.telecom.TelecomManager
import android.util.Log
import io.github.first_uninteresting_username.ahoy.logic.CallKind
import io.github.first_uninteresting_username.ahoy.logic.LoggedCall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CallHistory(private val context: Context, scope: CoroutineScope) {
    private val resolver = context.contentResolver
    private val flow = ProviderFlow(
        context, scope, Calls.CONTENT_URI,
        canRead = { context.granted(Manifest.permission.READ_CALL_LOG) },
        empty = emptyList(), load = ::load,
    )
    val calls = flow.state
    fun refresh() = flow.refresh()

    private fun load(): List<LoggedCall> {
        val uri = Calls.CONTENT_URI.buildUpon().appendQueryParameter(Calls.LIMIT_PARAM_KEY, "2000").build()
        val columns = arrayOf(
            Calls._ID, Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE, Calls.DATE, Calls.DURATION,
            Calls.NUMBER_PRESENTATION,
        )
        return resolver.query(uri, columns, null, null, "${Calls.DATE} DESC")?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val shown = c.getInt(6) == Calls.PRESENTATION_ALLOWED
                    add(
                        LoggedCall(
                            id = c.getLong(0),
                            number = c.getString(1).orEmpty().takeIf { shown }.orEmpty(),
                            cachedName = c.getString(2)?.takeIf { it.isNotBlank() },
                            kind = when (c.getInt(3)) {
                                Calls.OUTGOING_TYPE -> CallKind.OUTGOING
                                Calls.MISSED_TYPE -> CallKind.MISSED
                                Calls.REJECTED_TYPE -> CallKind.REJECTED
                                Calls.BLOCKED_TYPE -> CallKind.BLOCKED
                                Calls.VOICEMAIL_TYPE -> CallKind.VOICEMAIL
                                else -> CallKind.INCOMING
                            },
                            time = c.getLong(4),
                            seconds = c.getLong(5),
                        ),
                    )
                }
            }
        }.orEmpty()
    }

    suspend fun delete(ids: List<Long>) = withContext(Dispatchers.IO) {
        runCatching {
            ids.chunked(500).forEach { resolver.delete(Calls.CONTENT_URI, "${Calls._ID} IN (${it.joinToString()})", null) }
        }.isSuccess
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching { resolver.delete(Calls.CONTENT_URI, null, null) }.isSuccess
    }

    /** Clears the missed-call notification once the user has seen the list. */
    suspend fun markSeen() = withContext(Dispatchers.IO) {
        val result = runCatching {
            val seen = ContentValues().apply {
                put(Calls.NEW, 0)
                put(Calls.IS_READ, 1)
            }
            resolver.update(Calls.CONTENT_URI, seen, "${Calls.NEW} = 1 AND ${Calls.TYPE} = ${Calls.MISSED_TYPE}", null)
            clearMissedNotification()
        }
        result.onFailure { Log.w("Ahoy", "Can't mark calls as seen", it) }
        Unit
    }

    @android.annotation.SuppressLint("MissingPermission") // Allowed for the default phone app; caught otherwise.
    private fun clearMissedNotification() =
        context.getSystemService(TelecomManager::class.java).cancelMissedCallsNotification()
}
