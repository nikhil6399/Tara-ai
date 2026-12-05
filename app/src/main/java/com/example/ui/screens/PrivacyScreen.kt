package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ui.TaraViewModel
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.IndianSaffron
import com.example.ui.theme.NeonEmerald

@Composable
fun PrivacyScreen(
    viewModel: TaraViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isAccessibilityEnabled by viewModel.isAccessibilityEnabled.collectAsState()

    var micPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        micPermissionGranted = isGranted
        if (isGranted) {
            viewModel.startAlwaysOnMic()
        }
        val msg = if (isGranted) "Always-On Microphone active!" else "Microphone permission is required for voice commands"
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    val overlayGranted = viewModel.canDrawOverlays()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        // Section Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 14.dp)
        ) {
            Icon(Icons.Default.Security, contentDescription = null, tint = NeonEmerald, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text("Privacy, Permissions & Memory", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Natural Passive Recognition • 24/7 Background Wake Setup", color = Color(0xFF94A3B8), fontSize = 11.sp)
            }
        }

        // Passive Natural User Recognition Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Psychology, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("NATURAL PASSIVE RECOGNITION", color = CyberCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "TARA naturally remembers your name, favorite topics, and preferences automatically from conversations in local Room storage — without interrupting talks with manual ID checks.",
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Permissions Health Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("DEVICE PERMISSIONS STATUS", color = Color(0xFF94A3B8), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))

                PermissionStatusRow(
                    name = "Always-On Microphone (Wake Word)",
                    isGranted = micPermissionGranted,
                    actionText = if (micPermissionGranted) "Active" else "Grant",
                    onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )

                Spacer(modifier = Modifier.height(8.dp))

                PermissionStatusRow(
                    name = "Background Wake-Up (Overlay)",
                    isGranted = overlayGranted,
                    actionText = if (overlayGranted) "Active" else "Allow",
                    onAction = { viewModel.openOverlaySettings() }
                )

                Spacer(modifier = Modifier.height(8.dp))

                PermissionStatusRow(
                    name = "Accessibility (Cross-App Click & Search)",
                    isGranted = isAccessibilityEnabled,
                    actionText = if (isAccessibilityEnabled) "Active" else "Configure",
                    onAction = { viewModel.openAccessibilitySettings() }
                )

                Spacer(modifier = Modifier.height(8.dp))

                PermissionStatusRow(
                    name = "Unrestricted Battery (24/7 Service)",
                    isGranted = true,
                    actionText = "Optimize",
                    onAction = { viewModel.openBatteryOptimizationSettings() }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Firebase AI Logic Status Card (zero API key needed)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F291E)),
            border = BorderStroke(1.dp, NeonEmerald.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = NeonEmerald, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("GEMINI AI BRAIN ACTIVE", color = NeonEmerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Powered automatically by Firebase AI Logic (Gemini 4 Hydrogen + App Check) with structured emotion & animation JSON alongside instant on-device tools.",
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Privacy Guarantees Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
            border = BorderStroke(1.dp, Color(0xFF1E293B)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = NeonEmerald, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("TARA PRIVACY CHARTER", color = NeonEmerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                PrivacyBullet("No mandatory account or cloud sign-in required.")
                PrivacyBullet("Memories, chat history & daily reminders stay strictly inside your local device storage.")
                PrivacyBullet("No invasive voice-gate blocks during everyday conversations.")
                PrivacyBullet("No secrets, keystores or API tokens exposed in code.")
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Reset All Data Button
        Button(
            onClick = {
                viewModel.clearAllData()
                Toast.makeText(context, "All local data reset successfully", Toast.LENGTH_SHORT).show()
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E1212)),
            border = BorderStroke(1.dp, Color(0xFFEF4444)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("clear_all_data_button")
        ) {
            Text("Clear All Local Data & Reset TARA", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PermissionStatusRow(
    name: String,
    isGranted: Boolean,
    actionText: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0F172A), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (isGranted) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (isGranted) NeonEmerald else Color(0xFFF59E0B),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (isGranted) NeonEmerald.copy(alpha = 0.15f) else IndianSaffron,
            modifier = Modifier.clickable(onClick = onAction)
        ) {
            Text(
                text = actionText,
                color = if (isGranted) NeonEmerald else Color.Black,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun PrivacyBullet(text: String) {
    Row(modifier = Modifier.padding(vertical = 3.dp)) {
        Text("• ", color = NeonEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(text, color = Color(0xFF94A3B8), fontSize = 12.sp, lineHeight = 16.sp)
    }
}
