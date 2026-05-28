package com.example.task6_7

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.task6_7.ui.theme.Task6_7Theme
import java.util.UUID

// UUID из задания
private val HR_SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
private val HR_CHAR: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
private val CCC_DESC: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

class MainActivity : ComponentActivity() {

    private val permissions: Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* пользователь ответил, дальше UI просто перерисуется */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())

        setContent {
            Task6_7Theme {
                Scaffold(modifier = Modifier.fillMaxSize()) { inner ->
                    HeartRateScreen(modifier = Modifier.padding(inner))
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
fun HeartRateScreen(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val manager = remember { ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager }
    val adapter: BluetoothAdapter? = remember { manager.adapter }

    val devices = remember { mutableStateListOf<BluetoothDevice>() }
    var scanning by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Idle") }
    var heartRate by remember { mutableStateOf<Int?>(null) }
    var gatt by remember { mutableStateOf<BluetoothGatt?>(null) }

    val scanCallback = remember {
        object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device ?: return
                if (devices.none { it.address == d.address }) devices += d
            }
        }
    }

    val gattCallback = remember {
        object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, s: Int, newState: Int) {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        status = "Connected"
                        g.discoverServices()
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        status = "Disconnected"
                        heartRate = null
                    }
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, s: Int) {
                val ch = g.getService(HR_SERVICE)?.getCharacteristic(HR_CHAR)
                if (ch == null) {
                    status = "Heart Rate Service не найден"
                    return
                }
                g.setCharacteristicNotification(ch, true)
                val desc = ch.getDescriptor(CCC_DESC)
                if (desc != null) {
                    desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    g.writeDescriptor(desc)
                }
                status = "Notifications enabled"
            }

            override fun onCharacteristicChanged(
                g: BluetoothGatt,
                ch: BluetoothGattCharacteristic
            ) {
                if (ch.uuid == HR_CHAR) heartRate = parseHeartRate(ch.value)
            }
        }
    }

    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        devices.clear()
        scanner.startScan(scanCallback)
        scanning = true
        status = "Scanning..."
    }

    fun stopScan() {
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        scanning = false
    }

    fun connect(d: BluetoothDevice) {
        stopScan()
        status = "Connecting..."
        gatt = d.connectGatt(ctx, false, gattCallback)
    }

    fun disconnect() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        heartRate = null
        status = "Disconnected"
    }

    DisposableEffect(Unit) {
        onDispose {
            if (scanning) stopScan()
            gatt?.close()
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Heart Rate Monitor", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Статус: $status")

        Text(
            text = "Heart Rate: ${heartRate?.let { "$it bpm" } ?: "—"}",
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (heartRate != null) Color(0xFFD32F2F) else Color.Gray
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (scanning) { stopScan(); startScan() } else startScan()
            }) {
                Text(if (scanning) "Перезапустить" else "Начать сканирование")
            }
            if (scanning) {
                OutlinedButton(onClick = { stopScan(); status = "Stopped" }) { Text("Стоп") }
            }
            if (gatt != null) {
                OutlinedButton(onClick = { disconnect() }) { Text("Отключиться") }
            }
        }

        HorizontalDivider()
        Text("Найдено устройств: ${devices.size}")

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(devices) { d ->
                val name = try { d.name } catch (_: SecurityException) { null }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { connect(d) }
                        .padding(vertical = 8.dp)
                ) {
                    Text(name ?: "Неизвестное устройство", fontWeight = FontWeight.Medium)
                    Text(d.address, fontSize = 12.sp, color = Color.Gray)
                }
                HorizontalDivider()
            }
        }
    }
}

// Heart Rate Measurement: первый байт — флаги, бит 0 говорит,
// в каком формате передан пульс (UINT8 или UINT16).
private fun parseHeartRate(data: ByteArray?): Int? {
    if (data == null || data.isEmpty()) return null
    val flags = data[0].toInt()
    val isU16 = (flags and 0x01) != 0
    return if (isU16) {
        if (data.size < 3) null
        else (data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)
    } else {
        if (data.size < 2) null else data[1].toInt() and 0xFF
    }
}
