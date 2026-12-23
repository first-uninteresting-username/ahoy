package io.github.first_uninteresting_username.ahoy

import android.app.Application
import android.content.Context
import io.github.first_uninteresting_username.ahoy.call.CallNotifications
import io.github.first_uninteresting_username.ahoy.data.BlockedNumbers
import io.github.first_uninteresting_username.ahoy.data.CallHistory
import io.github.first_uninteresting_username.ahoy.data.ContactStore
import io.github.first_uninteresting_username.ahoy.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AhoyApp : Application() {
    /** Work that must outlive a screen, such as saving a contact. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val prefs by lazy { Prefs(this) }
    val contacts by lazy { ContactStore(this, scope) }
    val history by lazy { CallHistory(this, scope) }
    val blocked by lazy { BlockedNumbers(this, scope) }

    override fun onCreate() {
        super.onCreate()
        CallNotifications.createChannels(this)
    }
}

val Context.app get() = applicationContext as AhoyApp
