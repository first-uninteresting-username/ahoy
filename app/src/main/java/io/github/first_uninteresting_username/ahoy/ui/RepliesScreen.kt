package io.github.first_uninteresting_username.ahoy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.first_uninteresting_username.ahoy.R
import io.github.first_uninteresting_username.ahoy.app
import io.github.first_uninteresting_username.ahoy.data.DEFAULT_REPLIES

/** The messages offered when declining a call. Changes are saved as they're typed. */
@Composable
fun RepliesScreen(onBack: () -> Unit) {
    val prefs = LocalContext.current.app.prefs
    var replies by remember { mutableStateOf(prefs.settings.value.replies) }
    fun change(new: List<String>) {
        replies = new
        prefs.update { settings -> settings.copy(replies = new.map { it.trim() }.filter { it.isNotEmpty() }) }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Text replies") }, navigationIcon = { BackButton(onBack) },
                actions = { if (replies != DEFAULT_REPLIES) TextButton(onClick = { change(DEFAULT_REPLIES) }) { Text("Reset") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            replies.forEachIndexed { index, reply ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        reply, { text -> change(replies.toMutableList().also { it[index] = text }) }, Modifier.weight(1f),
                        label = { Text("Reply ${index + 1}") }, shape = MaterialTheme.shapes.large,
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                    )
                    IconButton(onClick = { change(replies.filterIndexed { i, _ -> i != index }) }) {
                        Symbol(R.drawable.ic_close_o, "Remove reply ${index + 1}")
                    }
                }
            }
            FilledTonalButton(onClick = { change(replies + "") }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) {
                Symbol(R.drawable.ic_add_o)
                Text("Add a reply", Modifier.padding(start = 8.dp))
            }
        }
    }
}
