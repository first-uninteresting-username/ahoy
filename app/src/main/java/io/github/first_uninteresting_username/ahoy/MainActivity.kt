package io.github.first_uninteresting_username.ahoy

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.metadata
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import io.github.first_uninteresting_username.ahoy.data.isDefaultDialer
import io.github.first_uninteresting_username.ahoy.ui.AboutScreen
import io.github.first_uninteresting_username.ahoy.ui.AppTheme
import io.github.first_uninteresting_username.ahoy.ui.BlockedScreen
import io.github.first_uninteresting_username.ahoy.ui.ContactScreen
import io.github.first_uninteresting_username.ahoy.ui.DialpadScreen
import io.github.first_uninteresting_username.ahoy.ui.EditScreen
import io.github.first_uninteresting_username.ahoy.ui.HomeScreen
import io.github.first_uninteresting_username.ahoy.ui.HomeTab
import io.github.first_uninteresting_username.ahoy.ui.ImportDialog
import io.github.first_uninteresting_username.ahoy.ui.NumberScreen
import io.github.first_uninteresting_username.ahoy.ui.PickContactScreen
import io.github.first_uninteresting_username.ahoy.ui.RepliesScreen
import io.github.first_uninteresting_username.ahoy.ui.SettingsScreen
import io.github.first_uninteresting_username.ahoy.ui.SetupScreen
import kotlinx.serialization.Serializable

@Serializable data class Home(val tab: HomeTab = HomeTab.RECENTS) : NavKey
@Serializable data class Dialpad(val number: String = "") : NavKey
@Serializable data class ViewContact(val id: Long) : NavKey
/** The history of a number that isn't in contacts. */
@Serializable data class ViewNumber(val number: String) : NavKey
@Serializable data class EditContact(
    val id: Long? = null, val name: String = "", val phone: String = "", val email: String = "",
) : NavKey
/** Choose an existing contact to add [phone] or [email] to. */
@Serializable data class PickContact(val phone: String = "", val email: String = "") : NavKey
@Serializable data object SettingsKey : NavKey
@Serializable data object BlockedKey : NavKey
@Serializable data object AboutKey : NavKey
@Serializable data object RepliesKey : NavKey

class MainActivity : ComponentActivity() {
    private var pending by mutableStateOf<Intent?>(null)
    private var defaultDialer by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // After a rotation the saved back stack already reflects the launch intent.
        if (savedInstanceState == null) pending = intent
        defaultDialer = isDefaultDialer(this)
        setContent {
            AppTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    val settings by app.prefs.settings.collectAsState()
                    if (defaultDialer || settings.setupSkipped) {
                        Main(pending, onHandled = { pending = null })
                    } else {
                        SetupScreen(onChanged = ::recheck)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pending = intent
    }

    override fun onResume() {
        super.onResume()
        recheck()
    }

    /** The role and permissions can change in system settings while the app is open. */
    private fun recheck() {
        defaultDialer = isDefaultDialer(this)
        app.contacts.refresh()
        app.history.refresh()
        app.blocked.refresh()
    }
}

@Composable
private fun Main(intent: Intent?, onHandled: () -> Unit) {
    val context = LocalContext.current
    val stack = rememberNavBackStack(Home())
    var importing by remember { mutableStateOf<Uri?>(null) }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    LaunchedEffect(intent) {
        if (intent == null) return@LaunchedEffect
        handleIntent(context.app, intent, stack) { importing = it }
        onHandled()
    }

    val motion = MaterialTheme.motionScheme
    NavDisplay(
        backStack = stack,
        onBack = back,
        entryProvider = entryProvider {
            entry<Home> { key -> HomeScreen(key.tab, open = { stack.add(it) }) }
            entry<Dialpad>(
                metadata = metadata {
                    put(NavDisplay.TransitionKey) {
                        slideInVertically(motion.defaultSpatialSpec()) { it } togetherWith ExitTransition.KeepUntilTransitionsFinished
                    }
                    put(NavDisplay.PopTransitionKey) {
                        EnterTransition.None togetherWith slideOutVertically(motion.defaultSpatialSpec()) { it }
                    }
                    put(NavDisplay.PredictivePopTransitionKey) {
                        EnterTransition.None togetherWith slideOutVertically(motion.defaultSpatialSpec()) { it }
                    }
                },
            ) { key -> DialpadScreen(key.number, back, open = { stack.add(it) }) }
            entry<ViewContact> { key -> ContactScreen(key.id, back, open = { stack.add(it) }) }
            entry<ViewNumber> { key -> NumberScreen(key.number, back, open = { stack.add(it) }) }
            entry<EditContact> { key ->
                EditScreen(key, back, onSaved = { id ->
                    back()
                    // Editing from a contact's page returns to it; a new contact opens its page.
                    if (key.id == null || stack.last() != ViewContact(id)) stack.add(ViewContact(id))
                })
            }
            entry<PickContact> { key ->
                PickContactScreen(back) { id ->
                    back()
                    stack.add(EditContact(id, phone = key.phone, email = key.email))
                }
            }
            entry<SettingsKey> { SettingsScreen(back, open = { stack.add(it) }, onImport = { importing = it }) }
            entry<BlockedKey> { BlockedScreen(back) }
            entry<RepliesKey> { RepliesScreen(back) }
            entry<AboutKey> { AboutScreen(back) }
        },
    )
    importing?.let { uri -> ImportDialog(uri, onDone = { importing = null }) }
}

private suspend fun handleIntent(app: AhoyApp, intent: Intent, stack: NavBackStack<NavKey>, onImport: (Uri) -> Unit) {
    val data = intent.data
    val type = intent.type ?: data?.takeIf { it.scheme == "content" }?.let { app.contentResolver.getType(it) }
    fun extra(name: String) = intent.getCharSequenceExtra(name)?.toString().orEmpty()
    fun go(vararg keys: NavKey) {
        val home = keys.firstOrNull() as? Home
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        if (home != null) stack[0] = home
        stack.addAll(if (home != null) keys.drop(1) else keys.toList())
    }
    when (intent.action) {
        Intent.ACTION_DIAL -> go(Dialpad(data?.schemeSpecificPart.orEmpty()))
        Intent.ACTION_CALL_BUTTON -> go(Home(HomeTab.RECENTS))
        Intent.ACTION_INSERT -> go(
            EditContact(
                name = extra(ContactsContract.Intents.Insert.NAME),
                phone = extra(ContactsContract.Intents.Insert.PHONE),
                email = extra(ContactsContract.Intents.Insert.EMAIL),
            ),
        )
        Intent.ACTION_INSERT_OR_EDIT -> go(
            PickContact(extra(ContactsContract.Intents.Insert.PHONE), extra(ContactsContract.Intents.Insert.EMAIL)),
        )
        Intent.ACTION_VIEW, Intent.ACTION_EDIT -> when {
            data?.scheme == "tel" -> go(Dialpad(data.schemeSpecificPart.orEmpty()))
            type == CallLog.Calls.CONTENT_TYPE -> go(Home(HomeTab.RECENTS))
            type == ContactsContract.Contacts.CONTENT_ITEM_TYPE && data != null -> app.contacts.resolve(data)?.let { id ->
                if (intent.action == Intent.ACTION_EDIT) go(ViewContact(id), EditContact(id)) else go(ViewContact(id))
            }
            data != null -> onImport(data)
        }
    }
}
