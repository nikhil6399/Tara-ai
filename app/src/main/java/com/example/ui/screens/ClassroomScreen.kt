package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MessageSender
import com.example.ui.TaraViewModel
import com.example.ui.theme.CyberCyan

@Composable
fun ClassroomScreen(viewModel: TaraViewModel, modifier: Modifier = Modifier) {
    var topic by remember { mutableStateOf("") }
    var level by remember { mutableStateOf("Class 12 / Beginner") }
    var answer by remember { mutableStateOf("") }
    val messages by viewModel.chatMessages.collectAsState()
    val latestTutorReply = messages.lastOrNull { it.sender == MessageSender.ASSISTANT }?.text.orEmpty()

    Column(
        modifier = modifier.fillMaxSize().background(Color(0xFF070C18)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("TARA KE SAATH PADHAI", color = CyberCyan, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text("Koi bhi topic likho. TARA aasan bhasha mein samjhayegi, diagram dikhayegi aur beech mein chhote sawaal poochegi.",
            color = Color(0xFFCBD5E1), fontSize = 13.sp)
        OutlinedTextField(
            value = topic,
            onValueChange = { topic = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Kya padhna hai? Jaise Photosynthesis") },
            minLines = 1,
            maxLines = 3
        )
        OutlinedTextField(
            value = level,
            onValueChange = { level = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Kaunsi class mein ho?") },
            singleLine = true
        )
        Button(
            onClick = {
                val selected = topic.trim()
                if (selected.isNotEmpty()) {
                    viewModel.sendMessage(
                        "You are TARA, a friendly teacher who speaks like a normal person in everyday Hindi or easy Hinglish. Teach topic: $selected. Student level: $level. " +
                        "Use simple daily-use words, not textbook-style or overly formal language. Explain as if talking to a student sitting in front of you. " +
                        "Start with a familiar real-life example, then explain one small idea at a time. Include a clear topic-specific labelled " +
                        "text diagram or flowchart that is easy to read on a phone, and explain each part in simple words. Explain formulas " +
                        "with a small example. Keep sentences natural and easy to speak aloud. Ask exactly ONE simple checkpoint question " +
                        "and WAIT for the student's answer; do not give its answer early. After the student replies, say clearly whether it is " +
                        "right, explain gently in common language, and ask just one next question. If the student is confused, explain again " +
                        "using an even simpler example."
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = topic.isNotBlank()
        ) {
            androidx.compose.material3.Icon(Icons.Default.PlayArrow, contentDescription = null)
            Text(" Padhai shuru karo")
        }

        Card(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF111C30)),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("AAJ KI PADHAI", color = CyberCyan, fontWeight = FontWeight.Bold)
                if (latestTutorReply.isBlank()) {
                    Text("Yahan samjhana shuru hoga. Upar topic likhkar Padhai shuru karo dabao.",
                        color = Color(0xFF94A3B8))
                } else {
                    Text(latestTutorReply, color = Color.White, fontSize = 14.sp, lineHeight = 21.sp)
                    Button(onClick = { viewModel.speakText(latestTutorReply) }) {
                        androidx.compose.material3.Icon(Icons.Default.RecordVoiceOver, contentDescription = null)
                        Text(" Awaaz mein suno")
                    }
                }
            }
        }

        Text("APNA JAWAB YA SAWAL LIKHO", color = CyberCyan, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = answer,
            onValueChange = { answer = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Yahan jawab ya sawal likho") },
            minLines = 1,
            maxLines = 3
        )
        Button(
            onClick = {
                val reply = answer.trim()
                if (reply.isNotEmpty()) {
                    viewModel.sendMessage(
                        "Classroom mein mera answer/doubt: $reply. Pichhle lesson ke context mein check karo, " +
                        "sahi/galat ka reason samjhao, zarurat par chhota diagram/example do, phir agla ek question poochho."
                    )
                    answer = ""
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = answer.isNotBlank()
        ) {
            androidx.compose.material3.Icon(Icons.Default.Send, contentDescription = null)
            Text(" Bhej do")
        }
        Spacer(Modifier.height(4.dp))
    }
}
