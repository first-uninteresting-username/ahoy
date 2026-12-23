package io.github.first_uninteresting_username.ahoy.data

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun Context.granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** A system content provider's rows, reloaded when they change. [state] is null until the first load. */
class ProviderFlow<T>(
    private val context: Context,
    scope: CoroutineScope,
    private val uri: Uri,
    private val canRead: () -> Boolean,
    private val empty: T,
    private val load: () -> T,
) {
    private val _state = MutableStateFlow<T?>(null)
    val state: StateFlow<T?> = _state.asStateFlow()
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private var observing = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    init {
        scope.launch {
            for (request in requests) {
                val readable = canRead()
                if (readable && !observing) {
                    // Registering needs the read permission, so it can't happen up front.
                    observing = runCatching {
                        context.contentResolver.registerContentObserver(uri, true, observer)
                    }.isSuccess
                }
                _state.value = if (!readable) empty else withContext(Dispatchers.IO) {
                    runCatching(load).onFailure { Log.w("Ahoy", "Can't read $uri", it) }.getOrDefault(empty)
                }
                delay(250) // A sync or import changes many rows in a burst.
            }
        }
        refresh()
    }

    fun refresh() {
        requests.trySend(Unit)
    }
}
