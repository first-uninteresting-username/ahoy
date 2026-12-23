package io.github.first_uninteresting_username.ahoy.ui

import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import io.github.first_uninteresting_username.ahoy.AboutKey
import io.github.first_uninteresting_username.ahoy.BlockedKey
import io.github.first_uninteresting_username.ahoy.R
import io.github.first_uninteresting_username.ahoy.RepliesKey
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.call.Dialing
import io.github.first_uninteresting_username.ahoy.call.formatNumber
import io.github.first_uninteresting_username.ahoy.data.isDefaultDialer
import io.github.first_uninteresting_username.ahoy.logic.ScreenAction
import io.github.first_uninteresting_username.ahoy.logic.VCard
import io.github.first_uninteresting_username.ahoy.logic.VContact
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(onBack: () -> Unit, open: (NavKey) -> Unit, onImport: (Uri) -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val settings by app.prefs.settings.collectAsState()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var isDefault by remember { mutableStateOf(isDefaultDialer(context)) }
    var clearing by remember { mutableStateOf(false) }
    val askRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = isDefaultDialer(context)
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onImport) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { uri ->
        if (uri != null) app.scope.launch {
            val count = app.contacts.export(uri)
            toast(context, if (count != null) "Exported $count contacts" else "Couldn't export contacts")
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Settings") }, navigationIcon = { BackButton(onBack) }, scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (!isDefault) {
                GroupItem(
                    0, 1, "Make Ahoy your phone app", supporting = "Needed to place, answer, block and screen calls",
                    leading = { Symbol(R.drawable.ic_call) },
                ) { askRole.launch(roleIntent(context)) }
            } else if (!context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
                GroupItem(
                    0, 1, "Allow full-screen notifications",
                    supporting = "Without this, a locked phone shows incoming calls only as a notification",
                    leading = { Symbol(R.drawable.ic_notifications) },
                ) {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", context.packageName, null))
                    Dialing.open(context, intent)
                }
            }

            SectionTitle("Blocking and screening")
            GroupItem(0, 1, "Blocked numbers", leading = { Symbol(R.drawable.ic_block) }) { open(BlockedKey) }
            val screening = settings.screening
            ActionPicker("Callers not in contacts", screening.unknown, isDefault) { action ->
                app.prefs.update { it.copy(screening = it.screening.copy(unknown = action)) }
            }
            ActionPicker("Hidden numbers", screening.hidden, isDefault) { action ->
                app.prefs.update { it.copy(screening = it.screening.copy(hidden = action)) }
            }
            Text(
                "Silenced and declined calls still appear in Recents. Nothing is screened for 24 hours after you call an emergency number.",
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionTitle("Contacts")
            GroupItem(
                0, 3, "Import from vCard", supporting = "Adds contacts from a .vcf file", leading = { Symbol(R.drawable.ic_download_o) },
            ) { import.launch(arrayOf("text/x-vcard", "text/vcard", "text/directory", "application/octet-stream")) }
            GroupItem(
                1, 3, "Export to vCard", supporting = "Saves every contact to a .vcf file", leading = { Symbol(R.drawable.ic_upload_o) },
            ) { export.launch("contacts-${LocalDate.now()}.vcf") }
            SwitchItem(2, 3, "Last name first", R.drawable.ic_sort_o, settings.sortByLastName) { on ->
                app.prefs.update { it.copy(sortByLastName = on) }
            }

            SectionTitle("Calls")
            SwitchItem(0, 3, "Dialpad tones", R.drawable.ic_dialpad, settings.dialpadTones) { on ->
                app.prefs.update { it.copy(dialpadTones = on) }
            }
            GroupItem(
                1, 3, "Text replies", supporting = "Messages offered when you decline a call", leading = { Symbol(R.drawable.ic_chat) },
            ) { open(RepliesKey) }
            GroupItem(2, 3, "Clear call history", leading = { Symbol(R.drawable.ic_delete) }) { clearing = true }

            SectionTitle("App")
            GroupItem(
                0, 1, "About and licences", Modifier.padding(bottom = 48.dp), leading = { Symbol(R.drawable.ic_info_o) },
            ) { open(AboutKey) }
        }
    }

    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Clear call history?") },
            text = { Text("This deletes every call from the phone's history, for all apps.") },
            confirmButton = {
                TextButton(onClick = {
                    clearing = false
                    app.scope.launch { report(context, app.history.clear()) }
                }) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel") } },
        )
    }
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

fun roleIntent(context: Context): Intent =
    context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_DIALER)

@Composable
private fun SwitchItem(index: Int, count: Int, title: String, icon: Int, checked: Boolean, onChange: (Boolean) -> Unit) = GroupItem(
    index, count, title,
    modifier = Modifier.semantics { role = Role.Switch },
    leading = { Symbol(icon) },
    trailing = { Switch(checked, onCheckedChange = onChange) },
) { onChange(!checked) }

@Composable
private fun ActionPicker(title: String, selected: ScreenAction, enabled: Boolean, onSelect: (ScreenAction) -> Unit) {
    Text(title, Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.bodyLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        ScreenAction.entries.forEachIndexed { index, action ->
            ToggleButton(
                checked = selected == action,
                onCheckedChange = { onSelect(action) },
                enabled = enabled,
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    ScreenAction.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
            ) {
                Text(
                    when (action) {
                        ScreenAction.ALLOW -> "Ring"
                        ScreenAction.SILENCE -> "Silence"
                        ScreenAction.DECLINE -> "Decline"
                    },
                )
            }
        }
    }
}

@Composable
fun BlockedScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val blocked by app.blocked.numbers.collectAsState()
    var adding by remember { mutableStateOf(false) }
    val numbers = blocked.orEmpty()
    Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text("Blocked numbers") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (app.blocked.available()) {
                        IconButton(onClick = { adding = true }) { Symbol(R.drawable.ic_add_o, "Block a number") }
                    }
                },
            )
        },
    ) { padding ->
        when {
            !app.blocked.available() -> EmptyState(
                R.drawable.ic_block, "Blocking is off", "Android only lets the default phone app block numbers.", Modifier.padding(padding),
            )
            numbers.isEmpty() -> EmptyState(
                R.drawable.ic_block, "Nobody is blocked", "Blocked callers can't call or text you.", Modifier.padding(padding),
                action = "Block a number",
            ) { adding = true }
            else -> LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp)) {
                itemsIndexed(numbers, key = { _, n -> n }) { index, number ->
                    GroupItem(
                        index, numbers.size, formatNumber(number), Modifier.animateItem(),
                        trailing = {
                            IconButton(onClick = { app.scope.launch { report(context, app.blocked.unblock(number)) } }) {
                                Symbol(R.drawable.ic_close_o, "Unblock ${formatNumber(number)}")
                            }
                        },
                    )
                }
            }
        }
    }
    if (adding) {
        var number by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Block a number") },
            text = {
                OutlinedTextField(
                    number, { number = it }, label = { Text("Phone number") }, singleLine = true,
                    shape = MaterialTheme.shapes.large, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = number.any { it.isDigit() },
                    onClick = {
                        adding = false
                        app.scope.launch { report(context, app.blocked.block(number.trim())) }
                    },
                ) { Text("Block") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
}

/** Reads a vCard file and asks before adding what's in it. */
@Composable
fun ImportDialog(uri: Uri, onDone: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    var importing by remember { mutableStateOf(false) }
    val cards by produceState<Result<List<VContact>>?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                VCard.parse(checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes().decodeToString() })
            }
        }
    }
    val found = cards?.getOrNull()
    AlertDialog(
        onDismissRequest = { if (!importing) onDone() },
        icon = { Symbol(R.drawable.ic_download_o) },
        title = {
            Text(
                when {
                    cards == null -> "Reading file"
                    found.isNullOrEmpty() -> "No contacts found"
                    found.size == 1 -> "Import 1 contact?"
                    else -> "Import ${found.size} contacts?"
                },
            )
        },
        text = {
            when {
                cards == null || importing -> LoadingIndicator()
                found.isNullOrEmpty() -> Text("This file has no contacts Ahoy can read.")
                else -> {
                    val names = found.take(4).map { it.formatted.ifBlank { "${it.given} ${it.family}".trim() }.ifBlank { it.organization }.ifBlank { "No name" } }
                    Text(names.joinToString() + (if (found.size > 4) " and ${found.size - 4} more" else "") + "\n\nContacts you already have are not merged.")
                }
            }
        },
        confirmButton = {
            if (!found.isNullOrEmpty()) {
                TextButton(
                    enabled = !importing,
                    onClick = {
                        importing = true
                        app.scope.launch {
                            val count = app.contacts.import(found)
                            toast(context, "Imported $count of ${found.size} contacts")
                            onDone()
                        }
                    },
                ) { Text("Import") }
            }
        },
        dismissButton = { TextButton(enabled = !importing, onClick = onDone) { Text(if (found.isNullOrEmpty()) "Close" else "Cancel") } },
    )
}
