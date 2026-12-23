package io.github.first_uninteresting_username.ahoy.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.util.Log
import io.github.first_uninteresting_username.ahoy.R

private const val INCOMING_CHANNEL = "incoming"
private const val ONGOING_CHANNEL = "ongoing"
private const val INCOMING_ID = 1
private const val ONGOING_ID = 2

class CallNotifications(private val service: Service) {
    private val manager = service.getSystemService(NotificationManager::class.java)
    private var foreground = false

    fun show(calls: List<CallSnapshot>) {
        val ringing = calls.firstOrNull { it.phase == CallPhase.RINGING }
        if (ringing != null) manager.notify(INCOMING_ID, incoming(ringing)) else manager.cancel(INCOMING_ID)

        val open = calls.filter { it.phase in setOf(CallPhase.ACTIVE, CallPhase.DIALING, CallPhase.HELD, CallPhase.CHOOSE_SIM) }
        val ongoing = open.minByOrNull { it.phase == CallPhase.HELD }
        if (ongoing != null) {
            showOngoing(ongoing)
        } else if (foreground) {
            service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
            foreground = false
        }
    }

    fun clear() = show(emptyList())

    private fun showOngoing(call: CallSnapshot) {
        val notification = ongoing(call)
        if (foreground) {
            manager.notify(ONGOING_ID, notification)
            return
        }
        // CallStyle requires a foreground service, which also keeps the call alive under memory pressure.
        runCatching {
            service.startForeground(ONGOING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
        }.onSuccess { foreground = true }.onFailure { Log.w("Ahoy", "No ongoing call notification", it) }
    }

    private fun incoming(call: CallSnapshot): Notification = builder(INCOMING_CHANNEL, call)
        .setContentText(if (call.contact != null) formatNumber(call.number) else "Incoming call")
        .setFullScreenIntent(screen(), true)
        .setStyle(Notification.CallStyle.forIncomingCall(person(call), action(CallActionReceiver.DECLINE), screen(answer = true)))
        .build()

    private fun ongoing(call: CallSnapshot): Notification = builder(ONGOING_CHANNEL, call)
        .setContentText(
            when (call.phase) {
                CallPhase.DIALING -> "Calling"
                CallPhase.HELD -> "On hold"
                CallPhase.CHOOSE_SIM -> "Choose a SIM"
                else -> "Ongoing call"
            },
        )
        .apply {
            if (call.phase == CallPhase.ACTIVE && call.connectedAt > 0) {
                setWhen(call.connectedAt).setShowWhen(true).setUsesChronometer(true)
            }
        }
        .setStyle(Notification.CallStyle.forOngoingCall(person(call), action(CallActionReceiver.HANG_UP)))
        .build()

    private fun builder(channel: String, call: CallSnapshot) = Notification.Builder(service, channel)
        .setSmallIcon(R.drawable.ic_call)
        .setContentTitle(call.title)
        .setContentIntent(screen())
        .setCategory(Notification.CATEGORY_CALL)
        .setVisibility(Notification.VISIBILITY_PUBLIC)
        .setOngoing(true)
        .setOnlyAlertOnce(true)

    private fun person(call: CallSnapshot) = Person.Builder()
        .setName(call.title)
        .setImportant(true)
        .setIcon(call.contact?.photo?.let(Icon::createWithContentUri))
        .build()

    private fun screen(answer: Boolean = false): PendingIntent = PendingIntent.getActivity(
        service, if (answer) 1 else 0,
        Intent(service, InCallActivity::class.java)
            .setAction(if (answer) InCallActivity.ACTION_ANSWER else Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(name: String): PendingIntent = PendingIntent.getBroadcast(
        service, 0, Intent(service, CallActionReceiver::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        fun createChannels(context: Context) {
            // Both are silent: Telecom plays the ringtone and vibrates, following Do Not Disturb.
            val incoming = NotificationChannel(INCOMING_CHANNEL, "Incoming calls", NotificationManager.IMPORTANCE_HIGH)
            val ongoing = NotificationChannel(ONGOING_CHANNEL, "Ongoing calls", NotificationManager.IMPORTANCE_DEFAULT)
            for (channel in listOf(incoming, ongoing)) {
                channel.setSound(null, null)
                channel.enableVibration(false)
            }
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannels(listOf(incoming, ongoing))
        }
    }
}

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            DECLINE -> CallCenter.decline()
            HANG_UP -> CallCenter.hangUp()
        }
    }

    companion object {
        const val DECLINE = "decline"
        const val HANG_UP = "hang_up"
    }
}
