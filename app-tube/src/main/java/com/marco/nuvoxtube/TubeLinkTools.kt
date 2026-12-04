package com.marco.nuvoxtube

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType

@Composable
internal fun TubeLinkTools(onDismiss: () -> Unit, onOpen: (TubeLink) -> Unit, onSettings: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Abrir enlace de YouTube") },
        text = {
            Column {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        if (it.length <= MAX_TUBE_SHARE_LENGTH) input = it
                        invalid = false
                    },
                    label = { Text("Pega un enlace") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    isError = invalid,
                    supportingText = {
                        if (invalid) Text("Usa un enlace válido de un video, Short o playlist de YouTube.")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = onSettings) { Text("Enlaces compatibles de Android") }
            }
        },
        confirmButton = {
            TextButton(enabled = input.isNotBlank(), onClick = {
                val link = sharedTubeLink(input)
                if (link == null) invalid = true else onOpen(link)
            }) { Text("Abrir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
