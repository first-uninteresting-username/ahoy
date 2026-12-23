package io.github.first_uninteresting_username.ahoy.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.first_uninteresting_username.ahoy.EditContact
import io.github.first_uninteresting_username.ahoy.R
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.data.ContactAccount
import io.github.first_uninteresting_username.ahoy.data.ContactDraft
import io.github.first_uninteresting_username.ahoy.data.DataRow
import io.github.first_uninteresting_username.ahoy.data.Field
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val draftSaver = Saver<ContactDraft?, String>(
    save = { Json.encodeToString(it) },
    restore = { Json.decodeFromString<ContactDraft?>(it) },
)

@Composable
fun EditScreen(key: EditContact, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(null) }
    var original by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(null) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var accounts by remember { mutableStateOf(emptyList<ContactAccount>()) }
    var saving by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }

    LaunchedEffect(key) {
        accounts = app.contacts.accounts()
        if (draft != null) return@LaunchedEffect
        val start = if (key.id == null) {
            val (given, family) = splitName(key.name)
            ContactDraft(given = given, family = family, account = accounts.firstOrNull() ?: ContactAccount())
        } else {
            val details = app.contacts.details(key.id) ?: return@LaunchedEffect onBack()
            photo = details.fullPhoto
            // Rows owned by read-only accounts, such as messaging apps, can't be edited.
            val writable = details.raws.filter { it.writable }.map { it.id }
            ContactDraft(key.id, details.given, details.family, details.rows.filter { it.rawId in writable })
        }
        original = start
        val extra = listOfNotNull(
            key.phone.takeIf { it.isNotBlank() }?.let { DataRow(Field.PHONE, it, Field.PHONE.types.first()) },
            key.email.takeIf { it.isNotBlank() }?.let { DataRow(Field.EMAIL, it, Field.EMAIL.types.first()) },
        )
        draft = start.copy(rows = start.rows + extra).let {
            if (it.id == null && it.rows.none { r -> r.field == Field.PHONE }) {
                it.copy(rows = it.rows + DataRow(Field.PHONE, "", Field.PHONE.types.first()))
            } else {
                it
            }
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) draft = draft?.copy(newPhoto = uri.toString(), removePhoto = false)
    }

    val current = draft
    val changed = current != null && (current.copy(rows = current.rows.filter { it.value.isNotBlank() || it.id != null }) != original)
    val hasContent = current != null && (current.given.isNotBlank() || current.family.isNotBlank() || current.rows.any { it.value.isNotBlank() })
    val close: () -> Unit = { if (changed) discarding = true else onBack() }
    BackHandler(enabled = changed) { discarding = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (key.id == null) "New contact" else "Edit contact") },
                navigationIcon = { IconButton(onClick = close) { Symbol(R.drawable.ic_close_o, "Close") } },
                actions = {
                    Button(
                        enabled = !saving && changed && hasContent,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.padding(end = 12.dp),
                        onClick = {
                            saving = true
                            // Saving runs in the app's scope so that leaving mid-save can't lose it.
                            app.scope.launch {
                                val id = app.contacts.save(draft!!)
                                scope.launch {
                                    saving = false
                                    if (id != null) onSaved(id)
                                }
                                if (id == null) Toast.makeText(context, "Couldn't save. Check Ahoy's contacts permission.", Toast.LENGTH_LONG).show()
                            }
                        },
                    ) { Text("Save") }
                },
            )
        },
    ) { padding ->
        if (current == null) return@Scaffold
        Column(
            Modifier.padding(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val shownPhoto = current.newPhoto ?: photo.takeIf { !current.removePhoto }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar("${current.given} ${current.family}".trim(), shownPhoto, 128.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    FilledTonalButton(
                        onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(if (shownPhoto == null) "Add photo" else "Change photo") }
                    if (shownPhoto != null) {
                        TextButton(onClick = { draft = current.copy(newPhoto = null, removePhoto = photo != null) }) { Text("Remove") }
                    }
                }
            }
            if (key.id == null && accounts.size > 1) {
                AccountPicker(accounts, current.account) { draft = current.copy(account = it) }
            }
            OutlinedTextField(
                current.given, { draft = current.copy(given = it) }, Modifier.fillMaxWidth(),
                label = { Text("First name") }, singleLine = true, shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words),
            )
            OutlinedTextField(
                current.family, { draft = current.copy(family = it) }, Modifier.fillMaxWidth(),
                label = { Text("Last name") }, singleLine = true, shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words),
            )
            for (field in Field.entries) {
                current.rows.forEachIndexed { index, row ->
                    if (row.field == field) {
                        RowEditor(
                            row,
                            onChange = { new -> draft = current.copy(rows = current.rows.toMutableList().also { it[index] = new }) },
                            onRemove = { draft = current.copy(rows = current.rows.filterIndexed { i, _ -> i != index }) },
                        )
                    }
                }
            }
            SectionTitle("Add")
            androidx.compose.foundation.layout.FlowRow(
                Modifier.padding(bottom = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Field.entries.filter { f -> !f.single || current.rows.none { it.field == f } }.forEach { field ->
                    FilledTonalButton(
                        onClick = { draft = current.copy(rows = current.rows + DataRow(field, "", field.types.firstOrNull() ?: 0)) },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(field.title) }
                }
            }
        }
    }

    if (discarding) {
        AlertDialog(
            onDismissRequest = { discarding = false },
            title = { Text("Discard changes?") },
            confirmButton = { TextButton(onClick = onBack) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discarding = false }) { Text("Keep editing") } },
        )
    }
}

private fun splitName(name: String): Pair<String, String> {
    val trimmed = name.trim()
    val space = trimmed.lastIndexOf(' ')
    return if (space < 0) trimmed to "" else trimmed.substring(0, space) to trimmed.substring(space + 1)
}

private fun accountLabel(account: ContactAccount) = account.name?.takeIf { account.type != null } ?: "This device"

@Composable
private fun AccountPicker(accounts: List<ContactAccount>, selected: ContactAccount, onSelect: (ContactAccount) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text("Save to ${accountLabel(selected)}")
            Symbol(R.drawable.ic_expand_more_o)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            accounts.forEach { account ->
                DropdownMenuItem(text = { Text(accountLabel(account)) }, onClick = { onSelect(account); open = false })
            }
        }
    }
}

@Composable
private fun RowEditor(row: DataRow, onChange: (DataRow) -> Unit, onRemove: () -> Unit) {
    if (row.field == Field.BIRTHDAY) return BirthdayEditor(row, onChange, onRemove)
    val context = LocalContext.current
    var types by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            row.value, { onChange(row.copy(value = it)) }, Modifier.weight(1f),
            label = { Text(row.field.title) },
            singleLine = row.field != Field.NOTE && row.field != Field.ADDRESS,
            shape = MaterialTheme.shapes.large,
            keyboardOptions = when (row.field) {
                Field.PHONE -> KeyboardOptions(keyboardType = KeyboardType.Phone)
                Field.EMAIL -> KeyboardOptions(keyboardType = KeyboardType.Email)
                Field.WEBSITE -> KeyboardOptions(keyboardType = KeyboardType.Uri)
                else -> KeyboardOptions(KeyboardCapitalization.Sentences)
            },
            trailingIcon = if (row.field.types.isEmpty()) null else {
                {
                    TextButton(onClick = { types = true }) {
                        Text(row.field.typeLabel(context, row.type, row.label))
                        Symbol(R.drawable.ic_expand_more_o)
                    }
                    DropdownMenu(types, onDismissRequest = { types = false }) {
                        row.field.types.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(row.field.typeLabel(context, type, null)) },
                                onClick = { onChange(row.copy(type = type, label = null)); types = false },
                            )
                        }
                    }
                }
            },
        )
        IconButton(onClick = onRemove) { Symbol(R.drawable.ic_close_o, "Remove ${row.field.title.lowercase()}") }
    }
}

@Composable
private fun BirthdayEditor(row: DataRow, onChange: (DataRow) -> Unit, onRemove: () -> Unit) {
    var picking by remember { mutableStateOf(row.value.isEmpty()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = { picking = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
            Symbol(R.drawable.ic_cake_o)
            Text(if (row.value.isEmpty()) "Pick a birthday" else formatBirthday(row.value), Modifier.padding(start = 8.dp))
        }
        IconButton(onClick = onRemove) { Symbol(R.drawable.ic_close_o, "Remove birthday") }
    }
    if (picking) {
        val start = runCatching { LocalDate.parse(row.value) }.getOrNull()
        val state = rememberDatePickerState(start?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        onChange(row.copy(value = Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().toString()))
                    }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}
