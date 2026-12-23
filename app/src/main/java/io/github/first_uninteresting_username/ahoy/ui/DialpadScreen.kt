package io.github.first_uninteresting_username.ahoy.ui

import android.content.ClipboardManager
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import io.github.first_uninteresting_username.ahoy.EditContact
import io.github.first_uninteresting_username.ahoy.PickContact
import io.github.first_uninteresting_username.ahoy.R
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.call.Dialing
import io.github.first_uninteresting_username.ahoy.call.formatNumber
import io.github.first_uninteresting_username.ahoy.data.Contact
import io.github.first_uninteresting_username.ahoy.logic.T9
import io.github.first_uninteresting_username.ahoy.logic.digitsOf

private class Match(val contact: Contact, val number: String, val label: String, val range: IntRange?)

@Composable
fun DialpadScreen(initial: String, onBack: () -> Unit, open: (NavKey) -> Unit) {
    val context = LocalContext.current
    var number by rememberSaveable(initial) { mutableStateOf(initial.filter { it in DIALABLE }) }
    val book by context.app.contacts.book.collectAsState()
    val calls by context.app.history.calls.collectAsState()
    val contacts = sortedContacts(book).orEmpty()
    val matches = remember(number, contacts) { findMatches(contacts, number) }

    fun type(c: Char) {
        val next = number + c
        number = if (Dialing.handleCode(context, next)) "" else next
    }

    Scaffold(topBar = { TopAppBar(title = {}, navigationIcon = { BackButton(onBack) }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
                itemsIndexed(matches, key = { _, m -> "${m.contact.id} ${m.number}" }) { index, match ->
                    MatchRow(match, index, matches.size) { Dialing.call(context, match.number) }
                }
                if (matches.isEmpty() && digitsOf(number).length >= 3) {
                    item {
                        GroupItem(
                            0, 2, "Create new contact", leading = { Symbol(R.drawable.ic_person_add) },
                        ) { open(EditContact(phone = number)) }
                    }
                    item {
                        GroupItem(1, 2, "Add to a contact", leading = { Symbol(R.drawable.ic_person) }) { open(PickContact(phone = number)) }
                    }
                }
            }
            NumberDisplay(number, onChange = { number = it })
            DialKeys(
                Modifier.widthIn(max = 400.dp).padding(horizontal = 24.dp),
                onKey = ::type,
                onLongKey = { key ->
                    when {
                        key == '0' -> number += '+'
                        key == '1' && number.isEmpty() -> Dialing.voicemail(context)
                        else -> type(key)
                    }
                },
            )
            Button(
                onClick = {
                    // An empty dialpad recalls the last number dialed, as phones always have.
                    if (number.isEmpty()) {
                        number = calls?.firstOrNull { it.number.isNotEmpty() && it.kind == io.github.first_uninteresting_username.ahoy.logic.CallKind.OUTGOING }?.number.orEmpty()
                    } else {
                        Dialing.call(context, number)
                    }
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.padding(vertical = 16.dp).height(72.dp).widthIn(min = 160.dp),
            ) { Symbol(R.drawable.ic_call, "Call", Modifier.size(32.dp)) }
        }
    }
}

private const val DIALABLE = "0123456789*#+,;"

private fun findMatches(contacts: List<Contact>, input: String): List<Match> {
    val digits = digitsOf(input)
    if (digits.isEmpty() || input.any { it in "*#" }) return emptyList()
    val byName = contacts.mapNotNull { c ->
        val number = c.numbers.firstOrNull() ?: return@mapNotNull null
        T9.match(c.name, digits)?.let { Match(c, number.number, number.label, it) }
    }
    val byNumber = contacts.flatMap { c ->
        c.numbers.filter { digits in digitsOf(it.number) }.map { Match(c, it.number, it.label, null) }
    }
    return (byName + byNumber).distinctBy { it.contact.id to it.number }.take(20)
}

@Composable
private fun MatchRow(match: Match, index: Int, count: Int, onClick: () -> Unit) {
    val name = buildAnnotatedString {
        append(match.contact.name)
        match.range?.let {
            addStyle(SpanStyle(MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold), it.first, it.last + 1)
        }
    }
    androidx.compose.material3.SegmentedListItem(
        onClick = onClick,
        shapes = androidx.compose.material3.ListItemDefaults.segmentedShapes(index, count),
        colors = androidx.compose.material3.ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.padding(bottom = androidx.compose.material3.ListItemDefaults.SegmentedGap),
        leadingContent = { Avatar(match.contact.name, match.contact.photo, 40.dp) },
        supportingContent = { Text("${match.label} · ${formatNumber(match.number)}") },
        trailingContent = { Symbol(R.drawable.ic_call) },
    ) { Text(name) }
}

@Composable
private fun NumberDisplay(number: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    val shown = if (number.any { it in "*#,;" }) number else formatNumber(number)
    Row(
        Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp))
        Box(
            Modifier.weight(1f).height(64.dp).clip(MaterialTheme.shapes.large).combinedClickable(
                onLongClickLabel = "Paste a number",
                onLongClick = {
                    val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    text.filter { it in DIALABLE }.takeIf { it.isNotEmpty() }?.let(onChange)
                },
                onClick = {},
            ),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                shown, maxLines = 1,
                style = MaterialTheme.typography.displayMediumEmphasized.copy(
                    color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center,
                ),
                autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 44.sp),
            )
        }
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            if (number.isNotEmpty()) {
                Box(
                    Modifier.size(56.dp).clip(MaterialTheme.shapes.large).combinedClickable(
                        role = Role.Button, onLongClickLabel = "Clear", onLongClick = { onChange("") },
                        onClick = { onChange(number.dropLast(1)) },
                    ),
                    contentAlignment = Alignment.Center,
                ) { Symbol(R.drawable.ic_backspace, "Delete digit") }
            }
        }
    }
}

private val keys = listOf(
    '1' to "", '2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO",
    '7' to "PQRS", '8' to "TUV", '9' to "WXYZ", '*' to "", '0' to "+", '#' to "",
)

/** The 12 keys. Each one squares off under the finger and springs back. */
@Composable
fun DialKeys(modifier: Modifier = Modifier, tones: Boolean = true, onLongKey: ((Char) -> Unit)? = null, onKey: (Char) -> Unit) {
    val context = LocalContext.current
    val settings by context.app.prefs.settings.collectAsState()
    val tone = remember { mutableStateOf<ToneGenerator?>(null) }
    val audible = tones && settings.dialpadTones &&
        context.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL
    DisposableEffect(audible) {
        // Creating one fails when the system runs out of audio tracks; the keys still work.
        if (audible) tone.value = runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 60) }.getOrNull()
        onDispose {
            tone.value?.release()
            tone.value = null
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (key, letters) ->
                    DialKey(key, letters, tone.value, Modifier.weight(1f), onLongKey, onKey)
                }
            }
        }
    }
}

@Composable
private fun DialKey(
    key: Char, letters: String, tone: ToneGenerator?, modifier: Modifier,
    onLongKey: ((Char) -> Unit)?, onKey: (Char) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateFloatAsState(if (pressed) 16f else 32f, MaterialTheme.motionScheme.fastSpatialSpec())
    val shape = RoundedCornerShape(corner.coerceAtLeast(0f).dp)
    LaunchedEffect(pressed) {
        if (pressed) {
            haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            tone?.startTone(TONES.indexOf(key), 150)
        }
    }
    val symbol = key == '*' || key == '#'
    Surface(
        modifier.height(64.dp).clip(shape).combinedClickable(
            interactionSource = interaction, indication = ripple(), role = Role.Button,
            onLongClick = onLongKey?.takeIf { key == '0' || key == '1' }?.let { { it(key) } },
            onLongClickLabel = if (key == '0') "Plus" else if (key == '1') "Voicemail" else null,
        ) { onKey(key) }.semantics(mergeDescendants = true) {
            contentDescription = when (key) {
                '*' -> "Star"
                '#' -> "Pound"
                else -> "$key"
            }
        },
        shape = shape,
        color = if (symbol) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier, Arrangement.Center, Alignment.CenterHorizontally) {
            Text("$key", style = MaterialTheme.typography.headlineMediumEmphasized)
            if (key == '1') Symbol(R.drawable.ic_voicemail, null, Modifier.size(14.dp))
            else if (letters.isNotEmpty()) Text(letters, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** ToneGenerator numbers DTMF tones 0-9, then star and pound. */
private const val TONES = "0123456789*#"
