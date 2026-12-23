package io.github.first_uninteresting_username.ahoy.data

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers.COLUMN_ID
import android.provider.BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER
import android.provider.BlockedNumberContract.BlockedNumbers.CONTENT_URI
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The system-wide block list. Only the default phone app can use it; Telecom enforces it for calls. */
class BlockedNumbers(private val context: Context, scope: CoroutineScope) {
    private val resolver = context.contentResolver
    private val flow = ProviderFlow(
        context, scope, CONTENT_URI, canRead = ::available, empty = emptyList(), load = ::load,
    )
    val numbers = flow.state
    fun refresh() = flow.refresh()

    fun available() = isDefaultDialer(context) && BlockedNumberContract.canCurrentUserBlockNumbers(context)

    private fun load(): List<String> =
        resolver.query(CONTENT_URI, arrayOf(COLUMN_ORIGINAL_NUMBER), null, null, "$COLUMN_ID DESC")?.use { c ->
            buildList { while (c.moveToNext()) c.getString(0)?.let(::add) }
        }.orEmpty()

    fun contains(number: String, blocked: List<String>) =
        blocked.any { it == number || PhoneNumberUtils.areSamePhoneNumber(it, number, countryIso(context)) }

    suspend fun block(number: String) = withContext(Dispatchers.IO) {
        runCatching {
            resolver.insert(CONTENT_URI, ContentValues().apply { put(COLUMN_ORIGINAL_NUMBER, number) })
        }.isSuccess.also { refresh() }
    }

    suspend fun unblock(number: String) = withContext(Dispatchers.IO) {
        runCatching { BlockedNumberContract.unblock(context, number) }.isSuccess.also { refresh() }
    }
}

fun isDefaultDialer(context: Context) =
    context.getSystemService(TelecomManager::class.java).defaultDialerPackage == context.packageName
