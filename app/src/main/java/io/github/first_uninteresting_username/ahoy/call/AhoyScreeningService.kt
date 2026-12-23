package io.github.first_uninteresting_username.ahoy.call

import android.Manifest
import android.content.Context
import android.provider.CallLog.Calls
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.data.granted
import io.github.first_uninteresting_username.ahoy.logic.ScreenAction
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class AhoyScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        // Telecom waits a few seconds for the answer and blocks this thread's callers meanwhile.
        thread(name = "screening") {
            val action = runCatching { decide(details) }
                .onFailure { Log.w("Ahoy", "Screening failed, letting the call through", it) }
                .getOrDefault(ScreenAction.ALLOW)
            val response = CallResponse.Builder()
                .setSilenceCall(action == ScreenAction.SILENCE)
                .setDisallowCall(action == ScreenAction.DECLINE)
                .setRejectCall(action == ScreenAction.DECLINE)
                .build() // Declined calls still reach the call log and the missed-call notification.
            respondToCall(details, response)
        }
    }

    private fun decide(details: Call.Details): ScreenAction {
        val rules = app.prefs.settings.value.screening
        if (details.callDirection != Call.Details.DIRECTION_INCOMING || !rules.active) return ScreenAction.ALLOW
        val number = details.handle?.schemeSpecificPart
            ?.takeIf { details.handlePresentation == TelecomManager.PRESENTATION_ALLOWED }
        val isContact = when {
            number.isNullOrEmpty() -> false
            !app.contacts.readable() -> null
            else -> app.contacts.lookup(number) != null
        }
        return rules.decide(number, isContact, recentEmergencyCall(this))
    }
}

private val EMERGENCY_WINDOW = TimeUnit.HOURS.toMillis(24)

private fun recentEmergencyCall(context: Context): Boolean {
    val since = System.currentTimeMillis() - EMERGENCY_WINDOW
    if (context.app.prefs.lastEmergencyCall > since) return true
    // The system's own dialer places emergency calls, so check the log as well.
    if (!context.granted(Manifest.permission.READ_CALL_LOG)) return false
    val called = context.contentResolver.query(
        Calls.CONTENT_URI, arrayOf(Calls.NUMBER), "${Calls.TYPE} = ${Calls.OUTGOING_TYPE} AND ${Calls.DATE} > ?",
        arrayOf("$since"), null,
    )?.use { c -> buildSet { while (c.moveToNext()) c.getString(0)?.let(::add) } }.orEmpty()
    return called.any { isEmergencyNumber(context, it) }
}

fun isEmergencyNumber(context: Context, number: String): Boolean = runCatching {
    context.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number)
}.getOrDefault(false)
