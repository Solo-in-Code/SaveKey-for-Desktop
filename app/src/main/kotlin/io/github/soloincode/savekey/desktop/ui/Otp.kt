// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.soloincode.savekey.core.Base32
import io.github.soloincode.savekey.core.OTPConfig
import io.github.soloincode.savekey.desktop.data.QrReader
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.copy_one_time_code
import io.github.soloincode.savekey.desktop.resources.hide
import io.github.soloincode.savekey.desktop.resources.next
import io.github.soloincode.savekey.desktop.resources.ok
import io.github.soloincode.savekey.desktop.resources.one_time_password
import io.github.soloincode.savekey.desktop.resources.otp_account
import io.github.soloincode.savekey.desktop.resources.otp_choose_picture
import io.github.soloincode.savekey.desktop.resources.otp_clipboard_empty
import io.github.soloincode.savekey.desktop.resources.otp_clipboard_no_otp
import io.github.soloincode.savekey.desktop.resources.otp_counter
import io.github.soloincode.savekey.desktop.resources.otp_issuer
import io.github.soloincode.savekey.desktop.resources.otp_label
import io.github.soloincode.savekey.desktop.resources.otp_no_qr_in_image
import io.github.soloincode.savekey.desktop.resources.otp_paste
import io.github.soloincode.savekey.desktop.resources.otp_period
import io.github.soloincode.savekey.desktop.resources.otp_preview
import io.github.soloincode.savekey.desktop.resources.otp_secret
import io.github.soloincode.savekey.desktop.resources.otp_secret_invalid
import io.github.soloincode.savekey.desktop.resources.otp_secret_placeholder
import io.github.soloincode.savekey.desktop.resources.otp_settings
import io.github.soloincode.savekey.desktop.resources.otp_type
import io.github.soloincode.savekey.desktop.resources.save
import io.github.soloincode.savekey.desktop.resources.show
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.time.Instant
import kotlin.math.max

/**
 * The live code, as on iPhone and Android: grouped digits and a countdown ring that turns red in
 * the last five seconds; clicking copies it (cleared like passwords). HOTP codes have "Next".
 */
@Composable
fun OtpCode(config: OTPConfig, onCopy: (String) -> Unit, onAdvance: (() -> Unit)?) {
    val c = SK.colors
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(config) {
        while (true) {
            now = Instant.now()
            delay(1000 - System.currentTimeMillis() % 1000)
        }
    }
    val code = config.code(now)
    val remaining = config.remaining(now)
    val urgent = config.isTimeBased && remaining <= 5
    Row(Modifier.fillMaxWidth().clickable { onCopy(config.code()) }.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(grouped(code), fontSize = 28.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace,
            color = if (urgent) c.red else c.text, modifier = Modifier.weight(1f).testTag("otp code"))
        if (config.isTimeBased) {
            val ring = if (urgent) c.red else c.accent
            val track = c.separator
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(32.dp)) {
                    val stroke = 4.dp.toPx()
                    val inset = stroke / 2
                    val arc = Size(size.width - stroke, size.height - stroke)
                    drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                    drawArc(ring, -90f, 360f * remaining / max(config.period, 1), false, Offset(inset, inset), arc,
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
                Text("$remaining", fontSize = 11.sp)
            }
        } else if (onAdvance != null) {
            TextButton(onClick = onAdvance, modifier = Modifier.testTag("otp next")) { Text(stringResource(Res.string.next)) }
        }
        TextButton(onClick = { onCopy(config.code()) }, modifier = Modifier.testTag("copy otp")) {
            Text(stringResource(Res.string.copy_one_time_code))
        }
    }
}

private fun grouped(code: String): String =
    if (code.length == 6 || code.length == 8) code.substring(0, code.length / 2) + " " + code.substring(code.length / 2) else code

private enum class OtpType { TOTP, HOTP, STEAM }

/**
 * Sets up a one-time password, as on iPhone and Android: from a picture of the QR code (a
 * screenshot), a pasted otpauth:// link, or the secret typed in. A link pasted into the secret
 * box is read too.
 */
@Composable
fun OtpSetupDialog(
    initial: OTPConfig?,
    issuer: String,
    account: String,
    choosePicture: () -> File?,
    readClipboard: () -> String?,
    onDismiss: () -> Unit,
    onSave: (OTPConfig) -> Unit,
) {
    var secret by remember { mutableStateOf(initial?.let { Base32.encode(it.secret) } ?: "") }
    var showSecret by remember { mutableStateOf(false) }
    var issuerText by remember { mutableStateOf(initial?.issuer ?: issuer) }
    var accountText by remember { mutableStateOf(initial?.account ?: account) }
    var type by remember {
        mutableStateOf(when (initial?.kind) { is OTPConfig.Kind.Hotp -> OtpType.HOTP; OTPConfig.Kind.Steam -> OtpType.STEAM; else -> OtpType.TOTP })
    }
    var digits by remember { mutableStateOf(initial?.digits?.takeIf { it in listOf(6, 7, 8) } ?: 6) }
    var period by remember { mutableStateOf(initial?.period ?: 30) }
    var algorithm by remember { mutableStateOf(initial?.algorithm ?: OTPConfig.Algorithm.SHA1) }
    var counter by remember { mutableStateOf((initial?.kind as? OTPConfig.Kind.Hotp)?.counter ?: 0L) }
    var problem by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<File?>(null) }

    /** Fills the form from a link (or takes a bare secret). */
    fun take(text: String?): Boolean {
        val t = text?.trim().orEmpty()
        val config = OTPConfig.fromUri(t)
        if (config != null) {
            secret = Base32.encode(config.secret)
            if (config.issuer.isNotEmpty()) issuerText = config.issuer
            if (config.account.isNotEmpty()) accountText = config.account
            type = when (config.kind) { is OTPConfig.Kind.Hotp -> OtpType.HOTP; OTPConfig.Kind.Steam -> OtpType.STEAM; else -> OtpType.TOTP }
            digits = config.digits.takeIf { it in listOf(6, 7, 8) } ?: 6
            period = config.period
            algorithm = config.algorithm
            counter = (config.kind as? OTPConfig.Kind.Hotp)?.counter ?: 0
            return true
        }
        if (t.isNotEmpty() && Base32.decode(t) != null) {
            secret = t
            return true
        }
        return false
    }

    val config: OTPConfig? = Base32.decode(secret)?.takeIf { it.isNotEmpty() }?.let {
        OTPConfig(
            secret = it,
            kind = when (type) { OtpType.TOTP -> OTPConfig.Kind.Totp; OtpType.HOTP -> OTPConfig.Kind.Hotp(counter); OtpType.STEAM -> OTPConfig.Kind.Steam },
            digits = if (type == OtpType.STEAM) 5 else digits,
            period = period,
            algorithm = algorithm,
            issuer = issuerText.trim(),
            account = accountText.trim(),
        )
    }

    val noQr = stringResource(Res.string.otp_no_qr_in_image)
    val emptyClipboard = stringResource(Res.string.otp_clipboard_empty)
    val noOtp = stringResource(Res.string.otp_clipboard_no_otp)
    // Pictures are read off the window's thread: a large screenshot takes a moment.
    reading?.let { file ->
        LaunchedEffect(file) {
            val text = withContext(Dispatchers.IO) { QrReader.read(file) }
            if (!take(text)) problem = noQr
            reading = null
        }
    }

    val c = SK.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.width(560.dp).heightIn(max = 720.dp), shape = RoundedCornerShape(14.dp), color = c.background) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.one_time_password), style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                    Button(onClick = { config?.let(onSave) }, enabled = config != null, modifier = Modifier.testTag("otp save")) {
                        Text(stringResource(Res.string.save))
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
                    Card {
                        TextButton(onClick = { choosePicture()?.let { reading = it } }, enabled = reading == null) {
                            Text(stringResource(Res.string.otp_choose_picture))
                        }
                        TextButton(onClick = {
                            val text = readClipboard()
                            when {
                                text.isNullOrBlank() -> problem = emptyClipboard
                                !take(text) -> problem = noOtp
                            }
                        }, modifier = Modifier.testTag("otp paste")) {
                            Text(stringResource(Res.string.otp_paste))
                        }
                    }
                    Header(stringResource(Res.string.otp_secret))
                    OutlinedTextField(
                        secret,
                        { if (!(it.contains("://") && take(it))) secret = it },
                        placeholder = { Text(stringResource(Res.string.otp_secret_placeholder)) },
                        singleLine = true,
                        visualTransformation = if (showSecret) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                        trailingIcon = {
                            TextButton(onClick = { showSecret = !showSecret }) {
                                Text(stringResource(if (showSecret) Res.string.hide else Res.string.show))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("otp secret"),
                    )
                    if (secret.isNotBlank() && config == null) {
                        Text(stringResource(Res.string.otp_secret_invalid), color = c.red, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp))
                    }

                    Header(stringResource(Res.string.otp_label))
                    OutlinedTextField(issuerText, { issuerText = it }, label = { Text(stringResource(Res.string.otp_issuer)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("otp issuer"))
                    OutlinedTextField(accountText, { accountText = it }, label = { Text(stringResource(Res.string.otp_account)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))

                    Header(stringResource(Res.string.otp_type))
                    Segmented(listOf(OtpType.TOTP to "TOTP", OtpType.HOTP to "HOTP", OtpType.STEAM to "Steam"), type, { type = it })
                    if (type != OtpType.STEAM) {
                        Header(stringResource(Res.string.otp_settings))
                        Segmented(listOf(6 to "6", 7 to "7", 8 to "8"), digits, { digits = it })
                        Spacer(Modifier.height(8.dp))
                        Segmented(OTPConfig.Algorithm.entries.map { it to it.uriName }, algorithm, { algorithm = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    Card {
                        if (type == OtpType.HOTP) {
                            Stepper(stringResource(Res.string.otp_counter, counter), { counter = maxOf(0L, counter - 1) }, { counter += 1 })
                        } else {
                            Stepper(stringResource(Res.string.otp_period, period), { period = max(15, period - 15) }, { period = minOf(300, period + 15) })
                        }
                    }
                    if (config != null) {
                        Header(stringResource(Res.string.otp_preview))
                        Card { OtpCode(config, onCopy = {}, onAdvance = null) }
                    }
                }
            }
        }
    }
    problem?.let { message ->
        AlertDialog(
            onDismissRequest = { problem = null },
            title = { Text(stringResource(Res.string.one_time_password)) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { problem = null }) { Text(stringResource(Res.string.ok)) } },
        )
    }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
        modifier = Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp))
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(SK.colors.row).padding(horizontal = 4.dp, vertical = 4.dp),
        content = content)
}

@Composable
private fun Stepper(label: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        TextButton(onClick = onMinus) { Text("−", fontSize = 20.sp) }
        TextButton(onClick = onPlus) { Text("+", fontSize = 20.sp) }
    }
}
