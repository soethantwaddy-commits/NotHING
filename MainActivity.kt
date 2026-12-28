package com.meshlink.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import java.nio.charset.StandardCharsets

private const val SERVICE_ID = "com.meshlink.app.mesh"
private const val STRATEGY = Strategy.P2P_CLUSTER

class MainActivity : ComponentActivity() {
    private val requiredPermissions: Array<String>
        get() = buildList {
            if (Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }.toTypedArray()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) startNearby()
        else status.value = "Nearby permissions are required. Allow them in Settings."
    }

    private val status = mutableStateOf("Ready to find nearby devices")
    private val peers = mutableStateListOf<Peer>()
    private val chat = mutableStateListOf<ChatLine>()
    private val connected = mutableStateListOf<String>()
    private var started = false

    private data class Peer(val id: String, val name: String)
    private data class ChatLine(val sender: String, val body: String, val mine: Boolean)

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            Nearby.getConnectionsClient(this@MainActivity)
                .acceptConnection(endpointId, payloadCallback)
                .addOnSuccessListener { status.value = "Connecting to ${info.endpointName}…" }
                .addOnFailureListener { status.value = "Could not accept connection: ${it.localizedMessage}" }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                if (!connected.contains(endpointId)) connected.add(endpointId)
                val name = peers.firstOrNull { it.id == endpointId }?.name ?: "Nearby device"
                status.value = "Connected to $name"
                chat.add(ChatLine("MeshLink", "Connected to $name", false))
            } else status.value = "Connection failed (${result.status.statusCode})"
        }

        override fun onDisconnected(endpointId: String) {
            connected.remove(endpointId)
            status.value = "A device disconnected • ${connected.size} connected"
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type == Payload.Type.BYTES) {
                val text = payload.asBytes()?.toString(StandardCharsets.UTF_8) ?: return
                runOnUiThread {
                    val name = peers.firstOrNull { it.id == endpointId }?.name ?: "Nearby device"
                    chat.add(ChatLine(name, text, false))
                }
            }
        }
        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (peers.none { it.id == endpointId }) peers.add(Peer(endpointId, info.endpointName))
            status.value = "Found ${peers.size} nearby device(s)"
        }
        override fun onEndpointLost(endpointId: String) {
            peers.removeAll { it.id == endpointId }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        chat.add(ChatLine("MeshLink", "Welcome. Both phones should open MeshLink and tap Find devices.", false))
        setContent { MeshLinkScreen() }
    }

    private fun hasPermissions() = requiredPermissions.all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun findDevices() {
        if (!hasPermissions()) {
            permissionLauncher.launch(requiredPermissions)
            return
        }
        startNearby()
    }

    private fun startNearby() {
        if (started) return
        started = true
        peers.clear()
        status.value = "Starting nearby discovery…"
        val client = Nearby.getConnectionsClient(this)
        val options = AdvertisingOptions.Builder().setStrategy(STRATEGY).build()
        client.startAdvertising("MeshLink-${Build.MODEL}", SERVICE_ID, lifecycleCallback, options)
            .addOnSuccessListener { status.value = "Advertising and searching for nearby devices…" }
            .addOnFailureListener {
                status.value = "Advertising failed: ${it.localizedMessage}"
                started = false
            }
        val discovery = DiscoveryOptions.Builder().setStrategy(STRATEGY).build()
        client.startDiscovery(SERVICE_ID, discoveryCallback, discovery)
            .addOnFailureListener {
                status.value = "Discovery failed: ${it.localizedMessage}"
                started = false
            }
    }

    private fun stopNearby() {
        val client = Nearby.getConnectionsClient(this)
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        peers.clear(); connected.clear()
        started = false
        status.value = "Discovery stopped"
    }

    private fun connect(peer: Peer) {
        status.value = "Requesting connection to ${peer.name}…"
        Nearby.getConnectionsClient(this).requestConnection(
            "MeshLink-${Build.MODEL}", peer.id, lifecycleCallback
        ).addOnFailureListener { status.value = "Connection request failed: ${it.localizedMessage}" }
    }

    private fun sendMessage(text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        if (connected.isEmpty()) {
            status.value = "Not connected. Find a device first."
            return
        }
        Nearby.getConnectionsClient(this).sendPayload(
            connected.toList(), Payload.fromBytes(bytes)
        ).addOnSuccessListener {
            chat.add(ChatLine("You", text, true))
        }.addOnFailureListener { status.value = "Send failed: ${it.localizedMessage}" }
    }

    @Composable
    private fun MeshLinkScreen() {
        var message by remember { mutableStateOf("") }
        MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF2563EB), background = Color(0xFFF5F7FB), surface = Color.White)) {
            Column(Modifier.fillMaxSize().background(Color(0xFFF5F7FB)).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(Color(0xFF2563EB), CircleShape), contentAlignment = Alignment.Center) {
                        Text("M", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("MeshLink", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF172033))
                        Text("Offline • Bluetooth + Wi-Fi", color = Color(0xFF64748B), fontSize = 12.sp)
                    }
                    Text("BETA", color = Color(0xFF0369A1), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
                Spacer(Modifier.height(14.dp))
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Nearby network", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(status.value, color = Color(0xFF64748B), fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { if (started) stopNearby() else findDevices() }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (started) "Stop finding devices" else "Find nearby devices")
                        }
                        Text("Connected: ${connected.size} • P2P cluster", fontSize = 11.sp, color = Color(0xFF64748B))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Nearby devices", fontWeight = FontWeight.SemiBold)
                if (peers.isEmpty()) Text("No devices found yet. Open MeshLink on another phone.", color = Color(0xFF64748B), fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
                peers.forEach { peer ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(peer.name, Modifier.weight(1f), color = Color(0xFF334155))
                        OutlinedButton(onClick = { connect(peer) }) { Text("Connect") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Messages", fontWeight = FontWeight.SemiBold)
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(chat) { line ->
                        Surface(color = if (line.mine) Color(0xFFDBEAFE) else Color.White, shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Text(line.sender, fontSize = 10.sp, color = Color(0xFF64748B), fontWeight = FontWeight.Bold)
                                Text(line.body, color = Color(0xFF263449))
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = message, onValueChange = { message = it }, modifier = Modifier.weight(1f), placeholder = { Text("Write a message…") }, singleLine = true)
                    Spacer(Modifier.width(7.dp))
                    Button(onClick = { if (message.isNotBlank()) { sendMessage(message.trim()); message = "" } }) { Text("Send") }
                }
                Spacer(Modifier.height(6.dp))
                Text("Text chat prototype. Voice, file sharing and multi-hop mesh relay are not implemented yet.", fontSize = 10.sp, color = Color(0xFF64748B))
            }
        }
    }

    override fun onDestroy() {
        if (started) stopNearby()
        super.onDestroy()
    }
}
