package io.github.first_uninteresting_username.ahoy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import io.github.first_uninteresting_username.ahoy.EditContact
import io.github.first_uninteresting_username.ahoy.PickContact
import io.github.first_uninteresting_username.ahoy.R
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.call.Dialing
import io.github.first_uninteresting_username.ahoy.call.formatNumber
import io.github.first_uninteresting_username.ahoy.data.ContactDetails
import io.github.first_uninteresting_username.ahoy.data.DataRow
import io.github.first_uninteresting_username.ahoy.data.Field
import io.github.first_uninteresting_username.ahoy.logic.CallKind
import io.github.first_uninteresting_username.ahoy.logic.LoggedCall
import java.time.LocalDate
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/** Null [details] with [loaded] set means the contact no longer exists. */
private class Loaded(val details: ContactDetails?, val loaded: Boolean)

@Composable
fun ContactScreen(id: Long, onBack: () -> Unit, open: (NavKey) -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val book by app.contacts.book.collectAsState()
    val calls by app.history.calls.collectAsState()
    val blocked by app.blocked.numbers.collectAsState()
    // The book reloads on every provider change, so it doubles as the signal to reload this contact.
    val state by produceState(Loaded(null, false), id, book) { value = Loaded(app.contacts.details(id), true) }
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val details = state.details
    val contact = details?.contact

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (contact == null) return@TopAppBar
                    IconToggleButton(
                        checked = contact.starred,
                        onCheckedChange = { app.scope.launch { report(context, app.contacts.star(id, it)) } },
                    ) {
                        Icon(
                            painterResource(if (contact.starred) R.drawable.ic_star else R.drawable.ic_star_o),
                            if (contact.starred) "Remove from favourites" else "Add to favourites",
                            tint = if (contact.starred) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { open(EditContact(id)) }, shapes = IconButtonDefaults.shapes()) {
                        Symbol(R.drawable.ic_edit, "Edit")
                    }
                    IconButton(onClick = { menu = true }, shapes = IconButtonDefaults.shapes()) {
                        Symbol(R.drawable.ic_more_vert_o, "More")
                    }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        MenuItem("Share", R.drawable.ic_share_o) {
                            menu = false
                            val card = Intent(Intent.ACTION_SEND).setType(ContactsContract.Contacts.CONTENT_VCARD_TYPE)
                                .putExtra(Intent.EXTRA_STREAM, app.contacts.vcardUri(contact))
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            Dialing.open(context, Intent.createChooser(card, null))
                        }
                        val list = blocked
                        if (list != null && app.blocked.available() && contact.numbers.isNotEmpty()) {
                            val numbers = contact.numbers.map { it.number }
                            val isBlocked = numbers.all { app.blocked.contains(it, list) }
                            MenuItem(if (isBlocked) "Unblock" else "Block", R.drawable.ic_block) {
                                menu = false
                                app.scope.launch {
                                    val changes = numbers.map { if (isBlocked) app.blocked.unblock(it) else app.blocked.block(it) }
                                    report(context, changes.all { it })
                                }
                            }
                        }
                        MenuItem("Delete", R.drawable.ic_delete) {
                            menu = false
                            deleting = true
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (details == null || contact == null) {
            if (state.loaded) {
                EmptyState(R.drawable.ic_person, "Contact not found", "It may have been deleted or merged.", Modifier.padding(padding))
            }
            return@Scaffold
        }
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item {
                val company = details.rows.firstOrNull { it.field == Field.COMPANY }?.value
                Header(contact.name, company, details.fullPhoto ?: contact.photo)
            }
            item {
                val email = details.rows.firstOrNull { it.field == Field.EMAIL }?.value
                Actions(contact.numbers.firstOrNull()?.number, email)
            }
            for (field in Field.entries.filter { it != Field.COMPANY }) {
                val rows = details.rows.filter { it.field == field }.distinctBy { it.value }
                if (rows.isEmpty()) continue
                item { SectionTitle(field.title) }
                itemsIndexed(rows) { index, row -> FieldRow(row, index, rows.size) }
            }
            val own = calls.orEmpty().filter { it.number.isNotEmpty() && book?.find(it.number)?.id == id }
            history(own.take(20))
        }
    }

    if (deleting && contact != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            icon = { Symbol(R.drawable.ic_delete) },
            title = { Text("Delete ${contact.name}?") },
            text = { Text("This removes the contact from this phone and any account it syncs with.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    app.scope.launch { report(context, app.contacts.delete(contact)) }
                    onBack()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun MenuItem(text: String, @DrawableRes icon: Int, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(text) }, leadingIcon = { Symbol(icon) }, onClick = onClick)

fun report(context: Context, succeeded: Boolean) {
    if (!succeeded) Toast.makeText(context, "That didn't work. Check Ahoy's permissions.", Toast.LENGTH_LONG).show()
}

@Composable
private fun Header(name: String, subtitle: String?, photo: String?) = Column(
    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Avatar(name, photo, 176.dp)
    Text(
        name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.displaySmallEmphasized,
        textAlign = TextAlign.Center,
    )
    if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Actions(number: String?, email: String?) {
    val context = LocalContext.current
    if (number == null && email == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (number != null) {
            Button(
                onClick = { Dialing.call(context, number) }, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(2f).height(64.dp),
            ) {
                Symbol(R.drawable.ic_call)
                Text("Call", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMediumEmphasized)
            }
            FilledTonalIconButton(
                onClick = { Dialing.message(context, number) }, shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.weight(1f).height(64.dp),
            ) { Symbol(R.drawable.ic_chat, "Message") }
        }
        if (email != null) {
            FilledTonalIconButton(
                onClick = { Dialing.open(context, mailTo(email)) }, shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.weight(1f).height(64.dp),
            ) { Symbol(R.drawable.ic_mail, "Email") }
        }
    }
}

private fun mailTo(address: String) = Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null))

@Composable
private fun FieldRow(row: DataRow, index: Int, count: Int) {
    val context = LocalContext.current
    val icon = when (row.field) {
        Field.PHONE -> R.drawable.ic_call
        Field.EMAIL -> R.drawable.ic_mail
        Field.ADDRESS -> R.drawable.ic_location_on_o
        Field.COMPANY -> R.drawable.ic_business_o
        Field.WEBSITE -> R.drawable.ic_public_o
        Field.BIRTHDAY -> R.drawable.ic_cake_o
        Field.NOTE -> R.drawable.ic_notes_o
    }
    val shown = when (row.field) {
        Field.PHONE -> formatNumber(row.value)
        Field.BIRTHDAY -> formatBirthday(row.value)
        else -> row.value
    }
    val onClick: (() -> Unit)? = when (row.field) {
        Field.PHONE -> ({ Dialing.call(context, row.value) })
        Field.EMAIL -> ({ Dialing.open(context, mailTo(row.value)) })
        Field.ADDRESS -> ({ Dialing.open(context, Intent(Intent.ACTION_VIEW, "geo:0,0?q=${Uri.encode(row.value)}".toUri())) })
        Field.WEBSITE -> ({
            val url = if ("://" in row.value) row.value else "https://${row.value}"
            Dialing.open(context, Intent(Intent.ACTION_VIEW, url.toUri()))
        })
        else -> null
    }
    GroupItem(
        index, count, shown,
        supporting = if (row.field.types.isEmpty()) null else row.field.typeLabel(context, row.type, row.label),
        leading = { Symbol(icon) },
        trailing = if (row.field != Field.PHONE) null else {
            { IconButton(onClick = { Dialing.message(context, row.value) }) { Symbol(R.drawable.ic_chat, "Message") } }
        },
        onLongClickLabel = "Copy",
        onLongClick = { copy(context, row.value) },
        onClick = onClick ?: { copy(context, row.value) },
    )
}

/** Android 13+ confirms the copy itself. */
private fun copy(context: Context, text: String) =
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))

fun formatBirthday(value: String): String = runCatching {
    if (value.startsWith("--")) MonthDay.parse(value).format(DateTimeFormatter.ofPattern("d MMMM"))
    else LocalDate.parse(value).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
}.getOrDefault(value)

private fun LazyListScope.history(calls: List<LoggedCall>) {
    if (calls.isEmpty()) return
    item { SectionTitle("Recent calls") }
    itemsIndexed(calls, key = { _, call -> "call ${call.id}" }) { index, call ->
        val context = LocalContext.current
        GroupItem(
            index, calls.size, "${dayTitle(dayOf(call.time))}, ${timeOfDay(context, call.time)}",
            supporting = if (call.seconds > 0) "${kindLabel(call.kind)} · ${duration(call.seconds)}" else kindLabel(call.kind),
            leading = {
                Icon(
                    painterResource(
                        when (call.kind) {
                            CallKind.OUTGOING -> R.drawable.ic_call_made_o
                            CallKind.MISSED -> R.drawable.ic_call_missed_o
                            CallKind.REJECTED, CallKind.BLOCKED -> R.drawable.ic_block
                            CallKind.VOICEMAIL -> R.drawable.ic_voicemail
                            CallKind.INCOMING -> R.drawable.ic_call_received_o
                        },
                    ),
                    null,
                    tint = if (call.kind == CallKind.MISSED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

/** A caller who isn't in contacts. An empty [number] collects all calls with a hidden number. */
@Composable
fun NumberScreen(number: String, onBack: () -> Unit, open: (NavKey) -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val calls by app.history.calls.collectAsState()
    val blocked by app.blocked.numbers.collectAsState()
    val own = calls.orEmpty().filter { it.number == number }
    Scaffold(topBar = { TopAppBar(title = {}, navigationIcon = { BackButton(onBack) }) }) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            item {
                val name = own.firstNotNullOfOrNull { it.cachedName }
                Header(name ?: callTitle(number), if (name != null) callTitle(number) else null, null)
            }
            val actions = buildList<Triple<String, Int, () -> Unit>> {
                if (number.isNotEmpty()) {
                    add(Triple("Create new contact", R.drawable.ic_person_add) { open(EditContact(phone = number)) })
                    add(Triple("Add to a contact", R.drawable.ic_person) { open(PickContact(phone = number)) })
                    val list = blocked
                    if (list != null && app.blocked.available()) {
                        val isBlocked = app.blocked.contains(number, list)
                        add(Triple(if (isBlocked) "Unblock number" else "Block number", R.drawable.ic_block) {
                            app.scope.launch { report(context, if (isBlocked) app.blocked.unblock(number) else app.blocked.block(number)) }
                        })
                    }
                }
                if (own.isNotEmpty()) {
                    add(Triple("Delete from history", R.drawable.ic_delete) {
                        app.scope.launch { report(context, app.history.delete(own.map { it.id })) }
                        onBack()
                    })
                }
            }
            if (number.isNotEmpty()) item { Actions(number, null) }
            item { androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp)) }
            itemsIndexed(actions) { index, (title, icon, action) ->
                GroupItem(index, actions.size, title, leading = { Symbol(icon) }, onClick = action)
            }
            history(own.take(50))
        }
    }
}

@Composable
fun PickContactScreen(onBack: () -> Unit, onPick: (Long) -> Unit) {
    val book by LocalContext.current.app.contacts.book.collectAsState()
    Scaffold(
        topBar = { TopAppBar(title = { Text("Choose a contact") }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(Modifier.padding(padding)) { ContactList(sortedContacts(book).orEmpty()) { onPick(it.id) } }
    }
}
