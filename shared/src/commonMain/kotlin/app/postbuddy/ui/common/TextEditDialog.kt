package app.postbuddy.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import app.postbuddy.resources.Res
import app.postbuddy.resources.*

/** Ein Feld im [TextEditDialog]. */
data class EditField(val label: String, val initial: String, val singleLine: Boolean = false, val maxChars: Int? = null)

/** Dialog zum Bearbeiten eines oder mehrerer Texte. */
@Composable
fun TextEditDialog(
    title: String,
    fields: List<EditField>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
    hint: String? = null,
) {
    val values = rememberSaveable(saver = listSaver(), init = { fields.map { it.initial }.toMutableStateList() })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hint != null) Text(hint)
                fields.forEachIndexed { i, f ->
                    OutlinedTextField(
                        value = values[i],
                        onValueChange = { v -> values[i] = f.maxChars?.let { v.take(it) } ?: v },
                        label = { Text(f.label) },
                        singleLine = f.singleLine,
                        minLines = if (f.singleLine) 1 else 3,
                        supportingText = f.maxChars?.let { max -> { Text("${values[i].length}/$max") } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(values.toList()) }) { Text(stringResource(Res.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.dialog_cancel)) } },
    )
}

private fun listSaver() = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)
