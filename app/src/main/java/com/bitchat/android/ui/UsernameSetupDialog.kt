package com.bitchat.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.bitchat.android.R
import com.bitchat.android.services.NicknamePolicy

@Composable
fun UsernameSetupDialog(
    currentNickname: String,
    onConfirm: (String) -> Unit,
    onKeepGenerated: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf(currentNickname) }
    val safeInput = NicknamePolicy.sanitize(input)
    val isValid = NicknamePolicy.isValid(safeInput)

    AlertDialog(
        onDismissRequest = { },
        title = { Text(stringResource(R.string.username_setup_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.username_setup_body),
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = NicknamePolicy.sanitize(it) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.username_label)) },
                    supportingText = { Text(stringResource(R.string.username_rules)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    isError = input.isNotEmpty() && !isValid
                )
                Text(
                    text = stringResource(R.string.username_identity_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        confirmButton = {
            TextButton(enabled = isValid, onClick = { onConfirm(safeInput) }) {
                Text(stringResource(R.string.username_use_name))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepGenerated) {
                Text(stringResource(R.string.username_keep_random))
            }
        }
    )
}
