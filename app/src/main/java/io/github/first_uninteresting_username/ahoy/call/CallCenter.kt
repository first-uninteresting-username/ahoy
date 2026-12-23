package io.github.first_uninteresting_username.ahoy.call

import android.annotation.SuppressLint
import android.content.Context
import android.os.OutcomeReceiver
import android.telecom.Call
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.data.Contact
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CallPhase { RINGING, CHOOSE_SIM, DIALING, ACTIVE, HELD, ENDED }

/** An immutable picture of one [Call], replaced whenever Telecom reports a change. */
data class CallSnapshot(
    val call: Call,
    val phase: CallPhase,
    /** Empty when the number is hidden. */
    val number: String,
    val callerName: String?,
    val contact: Contact?,
    val connectedAt: Long,
    val conferenceSize: Int,
    val endReason: String?,
    val canHold: Boolean,
    val canMerge: Boolean,
    val canReplyByText: Boolean,
    val sims: List<PhoneAccountHandle>,
    val postDial: String?,
) {
    val title: String
        get() = when {
            conferenceSize > 0 -> "Conference call"
            contact != null -> contact.name
            callerName != null -> callerName
            number.isNotEmpty() -> formatNumber(number)
            else -> "Private number"
        }
}

data class AudioState(
    val muted: Boolean = false,
    val current: CallEndpoint? = null,
    val available: List<CallEndpoint> = emptyList(),
)

/** The calls Telecom has given us. Shared by the service, the call screen and the notification. */
@SuppressLint("StaticFieldLeak") // The service detaches itself in onDestroy.
object CallCenter {
    private val _calls = MutableStateFlow<List<CallSnapshot>>(emptyList())
    val calls: StateFlow<List<CallSnapshot>> = _calls.asStateFlow()

    /** The most recently ended call, so the call screen can say how it ended. */
    private val _ended = MutableStateFlow<CallSnapshot?>(null)
    val ended: StateFlow<CallSnapshot?> = _ended.asStateFlow()

    val audio = MutableStateFlow(AudioState())
    val canAddCall = MutableStateFlow(true)

    private var service: InCallService? = null
    private val contacts = mutableMapOf<Call, Contact?>()
    private val postDial = mutableMapOf<Call, String>()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) = refresh()
        override fun onDetailsChanged(call: Call, details: Call.Details) = refresh()
        override fun onParentChanged(call: Call, parent: Call?) = refresh()
        override fun onChildrenChanged(call: Call, children: List<Call>) = refresh()
        override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: List<Call>) = refresh()
        override fun onPostDialWait(call: Call, remainingPostDialSequence: String) {
            postDial[call] = remainingPostDialSequence
            refresh()
        }
    }

    fun attach(service: InCallService) {
        this.service = service
    }

    fun detach(service: InCallService) {
        if (this.service !== service) return
        this.service = null
        contacts.keys.forEach { it.unregisterCallback(callback) }
        contacts.clear()
        postDial.clear()
        _calls.value = emptyList()
        audio.value = AudioState()
    }

    fun add(context: Context, scope: CoroutineScope, call: Call) {
        contacts[call] = null
        call.registerCallback(callback)
        _ended.value = null
        refresh()
        val number = numberOf(call)
        if (number.isNotEmpty()) {
            scope.launch {
                val contact = withContext(Dispatchers.IO) { runCatching { context.app.contacts.lookup(number) }.getOrNull() }
                if (call in contacts) {
                    contacts[call] = contact
                    refresh()
                }
            }
        }
    }

    fun remove(call: Call) {
        call.unregisterCallback(callback)
        if (call in contacts && call.parent == null) _ended.value = snapshot(call).copy(phase = CallPhase.ENDED)
        contacts -= call
        postDial -= call
        refresh()
    }

    private fun refresh() {
        // Members of a conference are shown through their parent.
        _calls.value = contacts.keys.filter { it.parent == null }.map(::snapshot)
    }

    private fun numberOf(call: Call): String {
        val details = call.details ?: return ""
        if (details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED) return ""
        return details.handle?.schemeSpecificPart.orEmpty()
    }

    private fun snapshot(call: Call): CallSnapshot {
        val details = call.details
        val phase = when (details.state) {
            Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING -> CallPhase.RINGING
            Call.STATE_SELECT_PHONE_ACCOUNT -> CallPhase.CHOOSE_SIM
            Call.STATE_ACTIVE -> CallPhase.ACTIVE
            Call.STATE_HOLDING -> CallPhase.HELD
            Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> CallPhase.ENDED
            else -> CallPhase.DIALING
        }
        return CallSnapshot(
            call = call,
            phase = phase,
            number = numberOf(call),
            callerName = details.callerDisplayName?.takeIf {
                it.isNotBlank() && details.callerDisplayNamePresentation == TelecomManager.PRESENTATION_ALLOWED
            },
            contact = contacts[call],
            connectedAt = details.connectTimeMillis,
            conferenceSize = if (details.hasProperty(Call.Details.PROPERTY_CONFERENCE)) maxOf(call.children.size, 1) else 0,
            endReason = details.disconnectCause?.label?.toString()?.takeIf { it.isNotBlank() },
            canHold = details.can(Call.Details.CAPABILITY_HOLD),
            canMerge = details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) || call.conferenceableCalls.isNotEmpty(),
            canReplyByText = details.can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT),
            sims = if (phase == CallPhase.CHOOSE_SIM) simsFor(details) else emptyList(),
            postDial = postDial[call],
        )
    }

    @Suppress("DEPRECATION") // The suggestion extra replacing this one isn't sent by every Telecom version.
    private fun simsFor(details: Call.Details): List<PhoneAccountHandle> =
        listOfNotNull(details.intentExtras, details.extras).firstNotNullOfOrNull {
            it.getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS, PhoneAccountHandle::class.java)
        }.orEmpty()

    fun answer() {
        _calls.value.firstOrNull { it.phase == CallPhase.RINGING }?.call?.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun decline(message: String? = null) {
        _calls.value.firstOrNull { it.phase == CallPhase.RINGING }?.call?.reject(message != null, message)
    }

    /** Hangs up the call in the foreground, or a held one if that's all there is. */
    fun hangUp() {
        val open = _calls.value.filter { it.phase != CallPhase.RINGING && it.phase != CallPhase.ENDED }
        (open.firstOrNull { it.phase != CallPhase.HELD } ?: open.firstOrNull())?.call?.disconnect()
    }

    fun merge(snapshot: CallSnapshot) {
        val other = snapshot.call.conferenceableCalls.firstOrNull()
        if (other != null) snapshot.call.conference(other) else snapshot.call.mergeConference()
    }

    fun continuePostDial(call: Call, proceed: Boolean) {
        postDial -= call
        call.postDialContinue(proceed)
        refresh()
    }

    fun setMuted(muted: Boolean) = service?.setMuted(muted)

    fun route(endpoint: CallEndpoint) {
        val service = service ?: return
        service.requestCallEndpointChange(
            endpoint, service.mainExecutor,
            object : OutcomeReceiver<Void, CallEndpointException> {
                override fun onResult(result: Void?) = Unit
                override fun onError(error: CallEndpointException) = Unit // The UI keeps showing the real route.
            },
        )
    }

    fun updateAudio(change: (AudioState) -> AudioState) = audio.update(change)
}
