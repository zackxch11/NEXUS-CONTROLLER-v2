package com.nexus.controller.networking

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexus.controller.themes.NexusPalette

@Composable
fun ConnectionScreen(
    telemetry: ConnectionTelemetry,
    btStatus: String,
    btDevices: List<PairedBtDevice>,
    palette: NexusPalette,
    onConnectWifi: (PairingTarget) -> Unit,
    onDisconnectWifi: () -> Unit,
    onConnectBt: (String) -> Unit,
    onDisconnectBt: () -> Unit,
    onBack: () -> Unit
) {
    var mode by remember { mutableStateOf("wifi") }
    var ip by remember { mutableStateOf("192.168.1.100") }
    var port by remember { mutableStateOf("47890") }
    var pin by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().background(palette.background).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Back", color = palette.accent) }
            Text("Connect to NEXUS Receiver", color = palette.textPrimary, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == "wifi", onClick = { mode = "wifi" }, label = { Text("Wi-Fi (Lowest Latency)") })
                FilterChip(selected = mode == "bluetooth", onClick = { mode = "bluetooth" }, label = { Text("Bluetooth (Direct)") })
            }
        }

        if (mode == "wifi") {
            Text("Wi-Fi Status: ${telemetry.status} — ${telemetry.message}", color = palette.accent)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("PC LAN IP") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, modifier = Modifier.width(110.dp))
                OutlinedTextField(value = pin, onValueChange = { if (it.length <= 6) pin = it }, label = { Text("6-Digit PIN") }, modifier = Modifier.width(140.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { onConnectWifi(PairingTarget(ip.trim(), port.toIntOrNull() ?: 47890, pin.trim())) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) { Text("Pair & Connect Wi-Fi", color = palette.background, fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = onDisconnectWifi) { Text("Disconnect", color = palette.textPrimary) }
            }
        } else {
            Text("Bluetooth Status: $btStatus", color = palette.accent)
            Text("Pair your Android phone with your Windows PC in system Bluetooth settings first, then tap your PC below:", color = palette.textMuted, style = MaterialTheme.typography.bodySmall)
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(btDevices) { dev ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = palette.surface),
                        modifier = Modifier.fillMaxWidth().clickable { onConnectBt(dev.address) }
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(dev.name, color = palette.textPrimary, fontWeight = FontWeight.Bold)
                                Text(dev.address, color = palette.textMuted, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Tap to Connect", color = palette.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            OutlinedButton(onClick = onDisconnectBt) { Text("Disconnect Bluetooth", color = palette.textPrimary) }
        }
    }
}
