package com.kuswa.clashtimer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.kuswa.clashtimer.core.AppSettings

/**
 * Renames one account (1.2: names are per account). Empty = automatic: the online name once the
 * API has answered, else the tag ([automatic]). [onDone] gets the cleaned name ("" for automatic).
 */
@Composable
fun PlayerNameDialog(current: String?, automatic: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current.orEmpty()) }
    val save = { onDone(AppSettings.cleanName(text)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Account name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Name on this account's widgets. Leave it empty to use \"$automatic\".")
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(AppSettings.MAX_PLAYER_NAME) },
                    singleLine = true,
                    placeholder = { Text(automatic) },
                    supportingText = {
                        Text("${text.length}/${AppSettings.MAX_PLAYER_NAME}", style = MaterialTheme.typography.bodySmall)
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { save() }),
                )
            }
        },
        confirmButton = { TextButton(onClick = save) { Text("Save") } },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
