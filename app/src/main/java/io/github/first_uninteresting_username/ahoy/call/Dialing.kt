package io.github.first_uninteresting_username.ahoy.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.widget.Toast
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.data.granted
import io.github.first_uninteresting_username.ahoy.data.isDefaultDialer
import java.util.Locale

fun formatNumber(number: String): String =
    PhoneNumberUtils.formatNumber(number, Locale.getDefault().country) ?: number

@SuppressLint("MissingPermission") // Checked through canCall.
object Dialing {
    fun canCall(context: Context) = isDefaultDialer(context) || context.granted(Manifest.permission.CALL_PHONE)

    fun call(context: Context, number: String) {
        if (number.isBlank()) return
        if (!canCall(context)) {
            toast(context, "Make Ahoy your phone app in Settings to place calls")
            return
        }
        if (isEmergencyNumber(context, number)) context.app.prefs.lastEmergencyCall = System.currentTimeMillis()
        place(context, Uri.fromParts(PhoneAccount.SCHEME_TEL, number, null))
    }

    fun voicemail(context: Context) {
        val telecom = context.getSystemService(TelecomManager::class.java)
        val number = runCatching {
            telecom.getVoiceMailNumber(telecom.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL))
        }.getOrNull()
        if (number.isNullOrEmpty()) toast(context, "No voicemail number on this SIM")
        else place(context, Uri.fromParts(PhoneAccount.SCHEME_VOICEMAIL, "", null))
    }

    private fun place(context: Context, uri: Uri) {
        runCatching { context.getSystemService(TelecomManager::class.java).placeCall(uri, Bundle()) }
            .onFailure { toast(context, "Can't place this call") }
    }

    /** Runs codes that act as soon as they're typed. Returns true if [input] was one. */
    fun handleCode(context: Context, input: String): Boolean = when {
        input == "*#06#" -> {
            // Only system apps may read the IMEI, but Settings shows it.
            toast(context, "The IMEI is listed under About phone")
            context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }
        input.length > 8 && input.startsWith("*#*#") && input.endsWith("#*#*") -> runCatching {
            context.getSystemService(TelephonyManager::class.java)
                .sendDialerSpecialCode(input.substring(4, input.length - 4))
        }.isSuccess
        // PIN and PUK changes.
        (input.startsWith("**04") || input.startsWith("**05")) && input.endsWith("#") -> runCatching {
            context.getSystemService(TelecomManager::class.java).handleMmi(input)
        }.getOrDefault(false)
        else -> false
    }

    fun message(context: Context, number: String) =
        open(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)))

    fun open(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { toast(context, "No app can open this") }
    }

    private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}
