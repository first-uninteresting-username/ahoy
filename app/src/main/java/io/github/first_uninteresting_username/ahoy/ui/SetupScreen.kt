package io.github.first_uninteresting_username.ahoy.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.first_uninteresting_username.ahoy.R
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.call.Dialing
import io.github.first_uninteresting_username.ahoy.data.isDefaultDialer

@Composable
fun SetupScreen(onChanged: () -> Unit) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onChanged() }
    val askRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (isDefaultDialer(context)) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else refused = true
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        val turn by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)))
        Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { rotationZ = turn }
                    .clip(MaterialShapes.Cookie12Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer),
            )
            Icon(painterResource(R.drawable.ic_call), null, Modifier.size(80.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text("Ahoy!", style = MaterialTheme.typography.displayLargeEmphasized)
        Text(
            "Make Ahoy your phone app to place and answer calls, see your history, and block the ones you don't want.",
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = { askRole.launch(roleIntent(context)) },
            shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(64.dp),
        ) { Text("Set as phone app", style = MaterialTheme.typography.titleMediumEmphasized) }
        if (refused) {
            Text(
                "Did Android refuse? For apps installed outside a store, open App info, tap the menu in the corner, and choose \"Allow restricted settings\". Then try again.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            )
            TextButton(onClick = {
                Dialing.open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }) { Text("Open App info") }
        }
        TextButton(onClick = { context.app.prefs.update { it.copy(setupSkipped = true) } }) { Text("Only use it for contacts") }
    }
}
