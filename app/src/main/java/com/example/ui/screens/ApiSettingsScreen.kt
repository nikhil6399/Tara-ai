package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.TaraViewModel

@Composable
fun ApiSettingsScreen(viewModel: TaraViewModel) {
    var apiKey by remember { mutableStateOf("") }
    val isSaved by viewModel.isGeminiApiKeySaved.collectAsState()
    val status by viewModel.apiConnectionStatus.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Google AI Studio API")
        Text("Apni Gemini API key yahan paste karein. Key isi app ke private storage mein rahegi; chat ke liye Google Gemini API use hogi.")
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Gemini API Key") },
            placeholder = { Text("Paste API key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
        Button(
            onClick = {
                viewModel.saveGeminiApiKey(apiKey)
                apiKey = ""
            },
            enabled = apiKey.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save API Key") }
        Button(
            onClick = { viewModel.testGeminiApiKey(apiKey) },
            enabled = apiKey.isNotBlank() || isSaved,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (apiKey.isNotBlank()) "Test This Key" else "Test Saved Key") }
        Text(if (isSaved) "A Gemini API key is saved on this device." else "No Gemini API key saved yet.")
        if (status.isNotBlank()) Text(status)
        TextButton(
            onClick = {
                viewModel.clearGeminiApiKey()
                apiKey = ""
            },
            enabled = isSaved,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Remove Saved Key") }
        Text("API usage may have free-tier limits or charges. Do not share your key or put it in public GitHub files.")
    }
}
