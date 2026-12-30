package com.kyy.launcher

import android.content.Context
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Пин-код настроек. Хранится только солёный хеш, отдельно от остальных настроек. */
object Pin {
    private fun sp(c: Context) = c.getSharedPreferences("lumi_pin", Context.MODE_PRIVATE)
    private fun hash(pin: String, salt: ByteArray): String {
        val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), salt, 60000, 256)
        val f = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return Base64.encodeToString(f.generateSecret(spec).encoded, Base64.NO_WRAP)
    }
    fun isSet(c: Context) = sp(c).contains("hash")
    fun set(c: Context, pin: String) {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        sp(c).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", hash(pin, salt)).apply()
    }
    fun check(c: Context, pin: String): Boolean {
        val salt = Base64.decode(sp(c).getString("salt", "") ?: "", Base64.NO_WRAP)
        return salt.isNotEmpty() && hash(pin, salt) == sp(c).getString("hash", null)
    }
    fun clear(c: Context) { sp(c).edit().clear().apply() }
}

private fun fingerprint(c: Context, onOk: () -> Unit) {
    if (android.os.Build.VERSION.SDK_INT < 28) return
    try {
        android.hardware.biometrics.BiometricPrompt.Builder(c)
            .setTitle("Lumi Launcher")
            .setNegativeButton("Ввести пин-код", c.mainExecutor) { _, _ -> }
            .build()
            .authenticate(android.os.CancellationSignal(), c.mainExecutor,
                object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) = onOk()
                })
    } catch (_: Exception) {}
}

/** 6 цифр: проверка (onDone(true)) или создание нового кода. */
@Composable
fun PinPad(title: String, create: Boolean, onDone: () -> Unit) {
    val c = LocalContext.current
    val s = MaterialTheme.colorScheme
    var code by remember { mutableStateOf("") }
    var first by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var fails by remember { mutableIntStateOf(0) }
    var blockedUntil by remember { mutableLongStateOf(0L) }
    fun press(k: String) {
        if (System.currentTimeMillis() < blockedUntil) { error = "Подождите 30 секунд"; return }
        if (k == "⌫") { code = code.dropLast(1); return }
        if (code.length >= 6) return
        error = ""
        code += k
        if (code.length < 6) return
        if (create) {
            if (first.isEmpty()) { first = code }
            else if (first == code) { Pin.set(c, code); onDone() }
            else { error = "Коды не совпали"; first = "" }
        } else if (Pin.check(c, code)) {
            onDone()
        } else {
            error = "Неверный код"
            if (++fails >= 5) { fails = 0; blockedUntil = System.currentTimeMillis() + 30000 }
        }
        code = ""
    }
    Column(
        Modifier.fillMaxSize().background(Color(0xFF05030C)).pointerInput(Unit) { detectTapGestures { } }
            .systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(if (create && first.isNotEmpty()) "Повторите код" else title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(6) { i ->
                Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < code.length) s.primary else Color.White.copy(.18f)))
            }
        }
        Text(error, color = Color(0xFFFF7A7A), modifier = Modifier.padding(16.dp))
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "⌫")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                row.forEach { k ->
                    if (k.isEmpty()) Spacer(Modifier.size(72.dp))
                    else Box(
                        Modifier.size(72.dp).clip(CircleShape).background(Color.White.copy(.10f))
                            .border(1.dp, Color.White.copy(.22f), CircleShape).clickable { press(k) },
                        contentAlignment = Alignment.Center
                    ) { Text(k, color = Color.White, fontSize = 26.sp) }
                }
            }
        }
        if (!create) Text("Войти по отпечатку", color = s.primary, modifier = Modifier.padding(16.dp).clickable { fingerprint(c, onDone) })
    }
}

/** Замок поверх настроек: сами настройки под ним не пересоздаются. */
@Composable
fun PinGate(locked: Boolean, onUnlock: () -> Unit, onExit: () -> Unit) {
    if (!locked) return
    val c = LocalContext.current
    BackHandler { onExit() }
    LaunchedEffect(Unit) { fingerprint(c, onUnlock) }
    PinPad("Введите пин-код", create = false, onDone = onUnlock)
}
