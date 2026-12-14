package com.duocontrol.app

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme { Surface(Modifier.fillMaxSize()) { HomeScreen() } }
        }
    }
}

@Composable
private fun HomeScreen() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }

    var server by remember { mutableStateOf(prefs.serverUrl) }
    var room by remember { mutableStateOf(prefs.room) }
    var token by remember { mutableStateOf(prefs.token) }
    var showAdvanced by remember { mutableStateOf(false) }
    var turnUrl by remember { mutableStateOf(prefs.turnUrl) }
    var turnUser by remember { mutableStateOf(prefs.turnUser) }
    var turnPass by remember { mutableStateOf(prefs.turnPass) }

    val hostStatus by ScreenCaptureService.status.collectAsState()

    // Projection permission launcher for the host role.
    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            saveAll(prefs, server, room, token, turnUrl, turnUser, turnPass)
            ScreenCaptureService.start(context, data, room.trim())
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result ignored; notification is best-effort */ }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("DuoControl", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "تحكّم بجهازك الثاني عن بُعد — Remote control between your two phones",
            style = MaterialTheme.typography.bodyMedium
        )

        OutlinedTextField(
            value = room,
            onValueChange = { room = it },
            label = { Text("رمز الغرفة — Room code") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = server,
            onValueChange = { server = it },
            label = { Text("عنوان السيرفر — Signaling server (wss://)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("كلمة سر السيرفر — Server token") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                if (room.isBlank()) return@Button
                saveAll(prefs, server, room, token, turnUrl, turnUser, turnPass)
                context.startActivity(
                    Intent(context, ControllerActivity::class.java)
                        .putExtra(ControllerActivity.EXTRA_ROOM, room.trim())
                )
            },
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) { Text("تحكّم بجهاز آخر — Control a device", fontSize = 16.sp) }

        Button(
            onClick = {
                if (room.isBlank()) return@Button
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
                if (!isAccessibilityEnabled(context)) {
                    context.startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    return@Button
                }
                val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                        as MediaProjectionManager
                projectionLauncher.launch(mpm.createScreenCaptureIntent())
            },
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) { Text("اسمح بالتحكم بهذا الجهاز — Share this device", fontSize = 16.sp) }

        if (ScreenCaptureService.running) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الحالة — Status: $hostStatus")
                    OutlinedButton(
                        onClick = { ScreenCaptureService.stop(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("إيقاف المشاركة — Stop sharing") }
                }
            }
        }

        if (!isAccessibilityEnabled(context)) {
            Text(
                "لتشارك هذا الجهاز: فعّل DuoControl مرة واحدة من إعدادات إمكانية الوصول.\n" +
                    "To share this device, enable DuoControl once in Accessibility settings.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(onClick = { showAdvanced = !showAdvanced }) {
            Text(if (showAdvanced) "إخفاء إعداد TURN" else "إعداد TURN للاتصال عبر الجوال — TURN")
        }
        if (showAdvanced) {
            Text(
                "للاتصال الموثوق عبر شبكات الجوال: أنشئ حساباً مجانياً على metered.ca،\n" +
                    "وانسخ Username و Credential والصقهما هنا (العنوان معبّأ مسبقاً).",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(turnUser, { turnUser = it },
                label = { Text("TURN username (من metered.ca)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(turnPass, { turnPass = it },
                label = { Text("TURN credential") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(turnUrl, { turnUrl = it },
                label = { Text("TURN urls (مفصولة بفواصل — متقدّم)") },
                modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(12.dp))
        Text(
            "ملاحظة: لا يعمل التحكم والشاشة مقفلة أو في وضع السكون (قيد في نظام أندرويد).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

private fun saveAll(
    prefs: Prefs, server: String, room: String, token: String,
    turnUrl: String, turnUser: String, turnPass: String
) {
    prefs.serverUrl = server
    prefs.room = room
    prefs.token = token
    prefs.turnUrl = turnUrl
    prefs.turnUser = turnUser
    prefs.turnPass = turnPass
}

private fun isAccessibilityEnabled(context: Context): Boolean {
    val expected = "${context.packageName}/${ControlAccessibilityService::class.java.name}"
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val splitter = TextUtils.SimpleStringSplitter(':')
    splitter.setString(enabled)
    while (splitter.hasNext()) {
        if (splitter.next().equals(expected, ignoreCase = true)) return true
    }
    return false
}
