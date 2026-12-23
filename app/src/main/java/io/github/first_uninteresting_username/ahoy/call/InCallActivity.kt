package io.github.first_uninteresting_username.ahoy.call

import android.content.Intent
import android.os.Bundle
import android.telecom.CallEndpoint
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import io.github.first_uninteresting_username.ahoy.MainActivity
import io.github.first_uninteresting_username.ahoy.R
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.ui.AppTheme
import io.github.first_uninteresting_username.ahoy.ui.Avatar
import io.github.first_uninteresting_username.ahoy.ui.DialKeys
import io.github.first_uninteresting_username.ahoy.ui.Symbol
import io.github.first_uninteresting_username.ahoy.ui.avatarPolygon
import io.github.first_uninteresting_username.ahoy.ui.duration
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class InCallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    CallScreen(onFinished = ::finishAndRemoveTask)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        if (intent.action == ACTION_ANSWER) CallCenter.answer()
    }

    companion object {
        const val ACTION_ANSWER = "answer"
    }
}

@Composable
private fun CallScreen(onFinished: () -> Unit) {
    val calls by CallCenter.calls.collectAsState()
    val ended by CallCenter.ended.collectAsState()
    val ringing = calls.firstOrNull { it.phase == CallPhase.RINGING }
    val open = calls.filter { it.phase != CallPhase.RINGING }
    val main = ringing ?: open.minByOrNull { it.phase.ordinal } ?: ended
    val other = calls.firstOrNull { it.call !== main?.call }

    if (calls.isEmpty()) {
        LaunchedEffect(Unit) {
            delay(if (ended == null) 0 else 1500) // Long enough to read why the call ended.
            onFinished()
        }
    }
    if (main == null) return
    var keypad by remember(main.call) { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (other != null) OtherCall(other, canSwap = main.phase == CallPhase.ACTIVE && other.phase == CallPhase.HELD)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { Caller(main, compact = keypad) }
        when (main.phase) {
            CallPhase.RINGING -> IncomingControls(main)
            CallPhase.CHOOSE_SIM -> SimChooser(main)
            CallPhase.ENDED -> Spacer(Modifier.height(96.dp))
            else -> OngoingControls(main, keypad, onKeypad = { keypad = it })
        }
    }

    main.postDial?.let { digits ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Send these tones?") },
            text = { Text(digits) },
            confirmButton = { TextButton(onClick = { CallCenter.continuePostDial(main.call, true) }) { Text("Send") } },
            dismissButton = { TextButton(onClick = { CallCenter.continuePostDial(main.call, false) }) { Text("Cancel") } },
        )
    }
}

/** Two Material shapes, blended by [progress]. */
private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress)
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}

@Composable
private fun Caller(call: CallSnapshot, compact: Boolean) {
    val waiting = call.phase == CallPhase.RINGING || call.phase == CallPhase.DIALING
    val pulse = if (!waiting) 0f else {
        val transition = rememberInfiniteTransition()
        val value by transition.animateFloat(
            0f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        )
        value
    }
    val turn = if (!waiting) 0f else {
        val value by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(16_000, easing = LinearEasing)))
        value
    }
    val morph = remember(call.title) { Morph(avatarPolygon(call.title).normalized(), MaterialShapes.Cookie12Sided.normalized()) }
    val shape = MorphShape(morph, pulse)

    // The keypad needs the room.
    if (!compact) Box(contentAlignment = Alignment.Center, modifier = Modifier.size(248.dp)) {
        // The halo turns; the face inside stays upright.
        Box(
            Modifier.size(208.dp).graphicsLayer {
                rotationZ = turn
                scaleX = 1f + 0.16f * pulse
                scaleY = scaleX
            }.clip(shape).background(MaterialTheme.colorScheme.primary.copy(alpha = if (waiting) 0.25f else 0f)),
        )
        Avatar(call.title, call.contact?.photo, 192.dp, shape = shape)
    }
    Text(
        call.title, Modifier.padding(top = 24.dp), style = MaterialTheme.typography.displaySmallEmphasized,
        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    if (call.contact != null && call.phase != CallPhase.ACTIVE) {
        Text(formatNumber(call.number), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(
        when (call.phase) {
            CallPhase.RINGING -> "Incoming call"
            CallPhase.CHOOSE_SIM -> "Choose a SIM"
            CallPhase.DIALING -> "Calling"
            CallPhase.ACTIVE -> elapsed(call.connectedAt)
            CallPhase.HELD -> "On hold"
            CallPhase.ENDED -> call.endReason ?: "Call ended"
        },
        // A ticking clock would interrupt a screen reader every second.
        Modifier.padding(top = 4.dp).semantics { if (call.phase != CallPhase.ACTIVE) liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun elapsed(since: Long): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000 - (now - since).mod(1000L))
        }
    }
    return if (since <= 0) "Connected" else duration(((now - since) / 1000).coerceAtLeast(0))
}

@Composable
private fun OtherCall(call: CallSnapshot, canSwap: Boolean) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(call.title, call.contact?.photo, 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(call.title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (call.phase == CallPhase.HELD) "On hold" else "Current call", style = MaterialTheme.typography.bodySmall)
            }
            // Resuming one call makes Telecom hold the other.
            if (canSwap) Button(onClick = { call.call.unhold() }, shapes = ButtonDefaults.shapes()) { Text("Swap") }
        }
    }
}

@Composable
private fun IncomingControls(call: CallSnapshot) {
    val replies = LocalContext.current.app.prefs.settings.collectAsState().value.replies
    var replying by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (call.canReplyByText && replies.isNotEmpty()) {
            FilledTonalButton(onClick = { replying = true }, shapes = ButtonDefaults.shapes()) {
                Symbol(R.drawable.ic_chat)
                Text("Reply with a text", Modifier.padding(start = 8.dp))
            }
        }
        AnswerSlider()
    }
    if (replying) {
        ModalBottomSheet(onDismissRequest = { replying = false }) {
            Column(Modifier.padding(16.dp)) {
                replies.forEachIndexed { index, text ->
                    io.github.first_uninteresting_username.ahoy.ui.GroupItem(index, replies.size, text) {
                        replying = false
                        CallCenter.decline(text)
                    }
                }
            }
        }
    }
}

/** Slide right to answer or left to decline, so a pocket can't do either by accident. */
@Composable
private fun AnswerSlider() {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val offset = remember { Animatable(0f) }
    val spring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier.widthIn(max = 480.dp).fillMaxWidth().height(96.dp).clip(CircleShape).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val travel = with(LocalDensity.current) { (maxWidth / 2 - 48.dp).toPx() }
        val progress = (offset.value / travel).coerceIn(-1f, 1f)
        Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Decline", color = colors.error, style = MaterialTheme.typography.titleMediumEmphasized)
            Text("Answer", color = colors.primary, style = MaterialTheme.typography.titleMediumEmphasized)
        }
        val container = if (progress < -0.2f) colors.error else colors.primary
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .size(80.dp)
                .draggable(
                    rememberDraggableState { delta -> scope.launch { offset.snapTo((offset.value + delta).coerceIn(-travel, travel)) } },
                    Orientation.Horizontal,
                    onDragStopped = {
                        if (abs(offset.value) > travel * 0.7f) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            if (offset.value > 0) CallCenter.answer() else CallCenter.decline()
                        }
                        offset.animateTo(0f, spring)
                    },
                )
                .semantics {
                    contentDescription = "Incoming call"
                    customActions = listOf(
                        CustomAccessibilityAction("Answer") { CallCenter.answer(); true },
                        CustomAccessibilityAction("Decline") { CallCenter.decline(); true },
                    )
                }
                // After draggable: inside the rotated layer, a drag's direction would turn with the icon.
                .graphicsLayer { rotationZ = if (progress < 0) 135f * -progress else 0f }
                .clip(CircleShape)
                .background(container),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_call), null, Modifier.size(36.dp), tint = if (progress < -0.2f) colors.onError else colors.onPrimary)
        }
    }
}

@Composable
private fun SimChooser(call: CallSnapshot) {
    val telecom = LocalContext.current.getSystemService(TelecomManager::class.java)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        call.sims.forEach { handle ->
            val label = remember(handle) { runCatching { telecom.getPhoneAccount(handle)?.label?.toString() }.getOrNull() ?: "SIM" }
            FilledTonalButton(
                onClick = { call.call.phoneAccountSelected(handle, false) },
                shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(64.dp),
            ) {
                Symbol(R.drawable.ic_sim_card_o)
                Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMediumEmphasized)
            }
        }
        EndCallButton()
    }
}

@Composable
private fun EndCallButton() = Button(
    onClick = CallCenter::hangUp,
    shapes = ButtonDefaults.shapes(),
    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
    modifier = Modifier.fillMaxWidth().height(80.dp),
) { Symbol(R.drawable.ic_call_end, "End call", Modifier.size(36.dp)) }

@Composable
private fun OngoingControls(call: CallSnapshot, keypad: Boolean, onKeypad: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audio by CallCenter.audio.collectAsState()
    val canAdd by CallCenter.canAddCall.collectAsState()

    Column(Modifier.widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AnimatedVisibility(keypad) {
            DialKeys(tones = false) { key ->
                // The network needs the tone held briefly to recognize it.
                scope.launch {
                    call.call.playDtmfTone(key)
                    delay(150)
                    call.call.stopDtmfTone()
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Control("Mute", R.drawable.ic_mic_off, audio.muted, Modifier.weight(1f)) { CallCenter.setMuted(it) }
            Control("Keypad", R.drawable.ic_dialpad, keypad, Modifier.weight(1f), onChange = onKeypad)
            AudioControl(audio, Modifier.weight(1f))
        }
        AnimatedVisibility(!keypad) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Control("Hold", R.drawable.ic_pause, call.phase == CallPhase.HELD, Modifier.weight(1f), call.canHold) {
                    if (it) call.call.hold() else call.call.unhold()
                }
                if (call.canMerge) {
                    Control("Merge", R.drawable.ic_call_merge, false, Modifier.weight(1f)) { CallCenter.merge(call) }
                }
                Control("Add call", R.drawable.ic_add_call, false, Modifier.weight(1f), canAdd) {
                    context.startActivity(Intent(Intent.ACTION_DIAL).setClass(context, MainActivity::class.java))
                }
            }
        }
        EndCallButton()
    }
}

/** A labeled toggle whose shape changes when it's on. */
@Composable
private fun Control(
    label: String, @DrawableRes icon: Int, checked: Boolean, modifier: Modifier, enabled: Boolean = true, onChange: (Boolean) -> Unit,
) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    FilledIconToggleButton(
        checked, onChange, shapes = IconButtonDefaults.toggleableShapes(), enabled = enabled,
        colors = IconButtonDefaults.filledIconToggleButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            checkedContainerColor = MaterialTheme.colorScheme.primary,
            checkedContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = Modifier.fillMaxWidth().height(72.dp),
    ) { Symbol(icon, label, Modifier.size(28.dp)) }
    Text(label, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

@DrawableRes
private fun endpointIcon(type: Int?) = when (type) {
    CallEndpoint.TYPE_BLUETOOTH -> R.drawable.ic_bluetooth
    CallEndpoint.TYPE_WIRED_HEADSET -> R.drawable.ic_headphones
    CallEndpoint.TYPE_EARPIECE -> R.drawable.ic_hearing_o
    else -> R.drawable.ic_volume_up
}

/** A speaker toggle, or a list of outputs when there are more than two. */
@Composable
private fun AudioControl(audio: AudioState, modifier: Modifier) {
    var choosing by remember { mutableStateOf(false) }
    val current = audio.current?.endpointType
    val speaker = audio.available.firstOrNull { it.endpointType == CallEndpoint.TYPE_SPEAKER }
    val quiet = audio.available.firstOrNull { it.endpointType != CallEndpoint.TYPE_SPEAKER }
    if (audio.available.size <= 2) {
        Control("Speaker", R.drawable.ic_volume_up, current == CallEndpoint.TYPE_SPEAKER, modifier, speaker != null && quiet != null) { on ->
            (if (on) speaker else quiet)?.let(CallCenter::route)
        }
        return
    }
    Box(modifier) {
        Control("Audio", endpointIcon(current), current != CallEndpoint.TYPE_EARPIECE, Modifier.fillMaxWidth()) { choosing = true }
        DropdownMenu(choosing, onDismissRequest = { choosing = false }) {
            audio.available.forEach { endpoint ->
                DropdownMenuItem(
                    text = { Text(endpoint.endpointName.toString()) },
                    leadingIcon = { Symbol(endpointIcon(endpoint.endpointType)) },
                    trailingIcon = { if (endpoint.identifier == audio.current?.identifier) Symbol(R.drawable.ic_check_o, "In use") },
                    onClick = {
                        choosing = false
                        CallCenter.route(endpoint)
                    },
                )
            }
        }
    }
}
