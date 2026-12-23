package io.github.first_uninteresting_username.ahoy.call

import android.annotation.SuppressLint
import android.content.Intent
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallEndpoint
import android.telecom.InCallService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class AhoyInCallService : InCallService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notifications: CallNotifications
    private var proximity: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        CallCenter.attach(this)
        notifications = CallNotifications(this)
        val power = getSystemService(PowerManager::class.java)
        if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximity = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "ahoy:proximity")
                .apply { setReferenceCounted(false) }
        }
        scope.launch { CallCenter.calls.collect(notifications::show) }
        scope.launch { combine(CallCenter.calls, CallCenter.audio, ::atEar).collect(::holdProximity) }
    }

    override fun onDestroy() {
        scope.cancel()
        holdProximity(false)
        notifications.clear()
        CallCenter.detach(this)
        super.onDestroy()
    }

    /** The screen should go dark against an ear, but not while the phone rings in a pocket. */
    private fun atEar(calls: List<CallSnapshot>, audio: AudioState) =
        audio.current?.endpointType == CallEndpoint.TYPE_EARPIECE &&
            calls.none { it.phase == CallPhase.RINGING || it.phase == CallPhase.CHOOSE_SIM } &&
            calls.any { it.phase == CallPhase.ACTIVE || it.phase == CallPhase.DIALING }

    private fun holdProximity(hold: Boolean) {
        val lock = proximity ?: return
        if (hold && !lock.isHeld) {
            @SuppressLint("WakelockTimeout", "Wakelock") // Released when the call ends or the route changes.
            lock.acquire()
        } else if (!hold && lock.isHeld) {
            lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
        }
    }

    override fun onCallAdded(call: Call) {
        CallCenter.add(this, scope, call)
        // Incoming calls open the screen through the notification's full-screen intent instead.
        if (call.details.callDirection != Call.Details.DIRECTION_INCOMING) openCallScreen()
    }

    override fun onCallRemoved(call: Call) = CallCenter.remove(call)

    override fun onBringToForeground(showDialpad: Boolean) = openCallScreen()

    private fun openCallScreen() =
        startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    override fun onCanAddCallChanged(canAddCall: Boolean) {
        CallCenter.canAddCall.value = canAddCall
    }

    override fun onMuteStateChanged(isMuted: Boolean) = CallCenter.updateAudio { it.copy(muted = isMuted) }

    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) =
        CallCenter.updateAudio { it.copy(current = callEndpoint) }

    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) =
        CallCenter.updateAudio { it.copy(available = availableEndpoints) }
}
