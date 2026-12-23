package io.github.first_uninteresting_username.ahoy.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AppBarWithSearch
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import io.github.first_uninteresting_username.ahoy.Dialpad
import io.github.first_uninteresting_username.ahoy.EditContact
import io.github.first_uninteresting_username.ahoy.R
import io.github.first_uninteresting_username.ahoy.SettingsKey
import io.github.first_uninteresting_username.ahoy.ViewContact
import io.github.first_uninteresting_username.ahoy.ViewNumber
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.call.Dialing
import io.github.first_uninteresting_username.ahoy.call.formatNumber
import io.github.first_uninteresting_username.ahoy.data.Contact
import io.github.first_uninteresting_username.ahoy.data.ContactBook
import io.github.first_uninteresting_username.ahoy.data.granted
import io.github.first_uninteresting_username.ahoy.logic.CallGroup
import io.github.first_uninteresting_username.ahoy.logic.CallKind
import io.github.first_uninteresting_username.ahoy.logic.LoggedCall
import io.github.first_uninteresting_username.ahoy.logic.groupCalls
import io.github.first_uninteresting_username.ahoy.logic.matchesSearch
import java.text.Collator
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
enum class HomeTab(val title: String, @DrawableRes val icon: Int, @DrawableRes val selectedIcon: Int) {
    FAVORITES("Favourites", R.drawable.ic_star_o, R.drawable.ic_star),
    RECENTS("Recents", R.drawable.ic_schedule_o, R.drawable.ic_history),
    CONTACTS("Contacts", R.drawable.ic_group_o, R.drawable.ic_group),
}

/** Clears the navigation bar and the button floating above it. */
private val listPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)

@Composable
fun HomeScreen(initialTab: HomeTab, open: (NavKey) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val book by context.app.contacts.book.collectAsState()
    val calls by context.app.history.calls.collectAsState()
    var tab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    val query = rememberTextFieldState()
    val search = rememberSearchBarState()
    val scroll = SearchBarDefaults.enterAlwaysSearchBarScrollBehavior()

    val field = @Composable {
        SearchBarDefaults.InputField(
            textFieldState = query,
            searchBarState = search,
            onSearch = {},
            placeholder = { Text("Search contacts and calls") },
            leadingIcon = {
                if (search.targetValue == androidx.compose.material3.SearchBarValue.Expanded) {
                    BackButton { scope.launch { search.animateToCollapsed() }; query.clearText() }
                } else {
                    Symbol(R.drawable.ic_search_o)
                }
            },
            trailingIcon = if (query.text.isEmpty()) null else {
                { IconButton(onClick = { query.clearText() }) { Symbol(R.drawable.ic_close_o, "Clear") } }
            },
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            AppBarWithSearch(
                state = search,
                inputField = field,
                scrollBehavior = scroll,
                actions = {
                    IconButton(onClick = { open(SettingsKey) }, shapes = IconButtonDefaults.shapes()) {
                        Symbol(R.drawable.ic_settings, "Settings")
                    }
                },
            )
            ExpandedFullScreenSearchBar(state = search, inputField = field) {
                SearchResults(query.text.toString(), book, calls.orEmpty()) { key ->
                    scope.launch { search.animateToCollapsed() }
                    query.clearText()
                    open(key)
                }
            }
        },
        bottomBar = {
            ShortNavigationBar {
                HomeTab.entries.forEach { item ->
                    ShortNavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = { Symbol(if (tab == item) item.selectedIcon else item.icon) },
                        label = { Text(item.title) },
                    )
                }
            }
        },
        floatingActionButton = {
            MediumFloatingActionButton(onClick = { open(Dialpad()) }) {
                Symbol(R.drawable.ic_dialpad, "Dialpad", Modifier.size(28.dp))
            }
        },
    ) { padding ->
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            tab,
            Modifier.padding(padding),
            transitionSpec = {
                (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), 0.96f)) togetherWith
                    fadeOut(motion.fastEffectsSpec())
            },
        ) { shown ->
            when (shown) {
                HomeTab.FAVORITES -> Favorites(book, open)
                HomeTab.RECENTS -> Recents(calls, book, open)
                HomeTab.CONTACTS -> Contacts(book, open)
            }
        }
    }
}

/** Explains and requests a missing permission, or shows [content]. */
@Composable
private fun NeedsPermission(permissions: List<String>, title: String, body: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.granted(permissions.first())) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = context.granted(permissions.first())
        context.app.contacts.refresh()
        context.app.history.refresh()
    }
    if (allowed) content()
    else EmptyState(R.drawable.ic_lock_o, title, body, action = "Allow") { request.launch(permissions.toTypedArray()) }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(64.dp)) }

@Composable
private fun Favorites(book: ContactBook?, open: (NavKey) -> Unit) {
    val context = LocalContext.current
    val contacts = sortedContacts(book)?.filter { it.starred } ?: return Loading()
    if (contacts.isEmpty()) {
        EmptyState(R.drawable.ic_star, "No favourites yet", "Open a contact and tap the star to keep them here.")
        return
    }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        contentPadding = listPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(contacts, key = { it.id }) { contact ->
            Surface(
                onClick = { open(ViewContact(contact.id)) },
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.animateItem(),
            ) {
                Column(
                    Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Avatar(contact.name, contact.photo, 96.dp)
                    Text(
                        contact.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    )
                    contact.numbers.firstOrNull()?.let { number ->
                        FilledTonalIconButton(
                            onClick = { Dialing.call(context, number.number) },
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(IconButtonDefaults.smallContainerSize(IconButtonDefaults.IconButtonWidthOption.Wide)),
                        ) { Symbol(R.drawable.ic_call, "Call ${contact.name}, ${number.label}") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Recents(calls: List<LoggedCall>?, book: ContactBook?, open: (NavKey) -> Unit) = NeedsPermission(
    listOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG),
    "Call history is off", "Allow access to call logs to see who called.",
) {
    val context = LocalContext.current
    var missedOnly by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(calls?.firstOrNull()?.id) { if (calls != null) context.app.history.markSeen() }

    if (calls == null) {
        Loading()
    } else {
        val groups = remember(calls, missedOnly) {
            groupCalls(if (missedOnly) calls.filter { it.kind == CallKind.MISSED } else calls)
        }
        val days = remember(groups) { groups.groupBy { it.day } }
        LazyColumn(contentPadding = listPadding, modifier = Modifier.fillMaxSize()) {
            item {
                androidx.compose.foundation.layout.Row(
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    ToggleButton(
                        checked = !missedOnly, onCheckedChange = { missedOnly = false },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                    ) { Text("All") }
                    ToggleButton(
                        checked = missedOnly, onCheckedChange = { missedOnly = true },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                    ) { Text("Missed") }
                }
            }
            if (groups.isEmpty()) {
                item {
                    EmptyState(
                        R.drawable.ic_call, if (missedOnly) "No missed calls" else "No calls yet",
                        if (missedOnly) "You're all caught up." else "Calls you make and receive show up here.",
                        Modifier.fillParentMaxHeight(0.7f),
                    )
                }
            }
            days.forEach { (day, entries) ->
                item(key = "day $day") { SectionTitle(dayTitle(day), Modifier.animateItem()) }
                itemsIndexed(entries, key = { _, group -> group.calls.last().id }) { index, group ->
                    CallRow(group, index, entries.size, book?.find(group.latest.number), Modifier.animateItem(), open)
                }
            }
        }
    }
}

@Composable
private fun CallRow(group: CallGroup, index: Int, count: Int, contact: Contact?, modifier: Modifier, open: (NavKey) -> Unit) {
    val context = LocalContext.current
    val call = group.latest
    val name = contact?.name ?: call.cachedName
    val missed = call.kind == CallKind.MISSED
    val title = name ?: callTitle(call.number)
    GroupItem(
        index, count,
        title = if (group.calls.size > 1) "$title (${group.calls.size})" else title,
        modifier = modifier,
        titleColor = if (missed) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified,
        supporting = "${kindLabel(call.kind)} · ${timeOfDay(context, call.time)}",
        leading = { Avatar(name, contact?.photo, 48.dp, shape = avatarShape(name ?: call.number)) },
        trailing = if (call.number.isEmpty()) null else {
            {
                FilledTonalIconButton(onClick = { Dialing.call(context, call.number) }, shapes = IconButtonDefaults.shapes()) {
                    Symbol(R.drawable.ic_call, "Call $title")
                }
            }
        },
        onClick = { open(if (contact != null) ViewContact(contact.id) else ViewNumber(call.number)) },
    )
}

fun callTitle(number: String) = if (number.isEmpty()) "Private number" else formatNumber(number)

fun kindLabel(kind: CallKind) = when (kind) {
    CallKind.INCOMING -> "Incoming"
    CallKind.OUTGOING -> "Outgoing"
    CallKind.MISSED -> "Missed"
    CallKind.REJECTED -> "Declined"
    CallKind.BLOCKED -> "Blocked"
    CallKind.VOICEMAIL -> "Voicemail"
}

/** Contacts in the user's chosen order, with names shown the same way. Null while loading. */
@Composable
fun sortedContacts(book: ContactBook?): List<Contact>? {
    val settings by LocalContext.current.app.prefs.settings.collectAsState()
    return remember(book, settings.sortByLastName) {
        book?.contacts
            ?.map { if (settings.sortByLastName) it.copy(name = it.nameByLast) else it }
            ?.sortedWith(compareBy(Collator.getInstance()) { it.name })
    }
}

@Composable
private fun Contacts(book: ContactBook?, open: (NavKey) -> Unit) = NeedsPermission(
    listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS),
    "Contacts are off", "Allow access to contacts to see and edit them here.",
) {
    val contacts = sortedContacts(book)
    if (contacts == null) Loading()
    else if (contacts.isEmpty()) {
        EmptyState(
            R.drawable.ic_group, "No contacts yet", "Create one here, or import a vCard file from Settings.",
            action = "New contact",
        ) { open(EditContact()) }
    } else {
        ContactList(contacts, onNew = { open(EditContact()) }) { open(ViewContact(it.id)) }
    }
}

@Composable
fun ContactList(contacts: List<Contact>, onNew: (() -> Unit)? = null, onClick: (Contact) -> Unit) {
    val sections = remember(contacts) {
        contacts.groupBy { c -> c.name.firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#" }
    }
    LazyColumn(contentPadding = listPadding, modifier = Modifier.fillMaxSize()) {
        if (onNew != null) {
            item {
                GroupItem(
                    0, 1, "New contact",
                    leading = { Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Symbol(R.drawable.ic_person_add) } },
                    onClick = onNew,
                )
            }
        }
        sections.forEach { (letter, entries) ->
            stickyHeader(key = letter) {
                SectionTitle(letter, Modifier.animateItem())
            }
            itemsIndexed(entries, key = { _, contact -> contact.id }) { index, contact ->
                GroupItem(
                    index, entries.size, contact.name, Modifier.animateItem(),
                    leading = { Avatar(contact.name, contact.photo, 48.dp) },
                ) { onClick(contact) }
            }
        }
    }
}

@Composable
private fun SearchResults(query: String, book: ContactBook?, calls: List<LoggedCall>, open: (NavKey) -> Unit) {
    val contacts = sortedContacts(book).orEmpty()
    val people = remember(query, contacts) {
        contacts.filter { c -> matchesSearch(query, c.name, c.numbers.map { it.number }) }
    }
    val numbers = remember(query, calls, book) {
        calls.asSequence().filter { it.number.isNotEmpty() && book?.find(it.number) == null }
            .filter { matchesSearch(query, it.cachedName.orEmpty(), listOf(it.number)) }
            .distinctBy { it.number }.take(20).toList()
    }
    if (query.isBlank()) return
    if (people.isEmpty() && numbers.isEmpty()) {
        EmptyState(R.drawable.ic_search_o, "Nothing found", "No contact or call matches \"$query\".")
        return
    }
    LazyColumn(contentPadding = listPadding) {
        if (people.isNotEmpty()) item { SectionTitle("Contacts") }
        itemsIndexed(people, key = { _, c -> "c${c.id}" }) { index, contact ->
            GroupItem(
                index, people.size, contact.name,
                supporting = contact.numbers.firstOrNull()?.let { formatNumber(it.number) },
                leading = { Avatar(contact.name, contact.photo, 48.dp) },
            ) { open(ViewContact(contact.id)) }
        }
        if (numbers.isNotEmpty()) item { SectionTitle("Calls") }
        itemsIndexed(numbers, key = { _, c -> "n${c.id}" }) { index, call ->
            GroupItem(
                index, numbers.size, call.cachedName ?: formatNumber(call.number),
                leading = { Avatar(call.cachedName, null, 48.dp, shape = avatarShape(call.number)) },
            ) { open(ViewNumber(call.number)) }
        }
    }
}
