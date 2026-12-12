// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.soloincode.savekey.core.PassphraseOptions
import io.github.soloincode.savekey.core.PasswordGenerator
import io.github.soloincode.savekey.core.PasswordStrength
import io.github.soloincode.savekey.desktop.data.GeneratorSettings
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.add_a_digit
import io.github.soloincode.savekey.desktop.resources.advanced
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.caps_lower
import io.github.soloincode.savekey.desktop.resources.caps_title
import io.github.soloincode.savekey.desktop.resources.caps_upper
import io.github.soloincode.savekey.desktop.resources.characters
import io.github.soloincode.savekey.desktop.resources.copy
import io.github.soloincode.savekey.desktop.resources.done
import io.github.soloincode.savekey.desktop.resources.gen_also_include
import io.github.soloincode.savekey.desktop.resources.gen_brackets
import io.github.soloincode.savekey.desktop.resources.gen_digits
import io.github.soloincode.savekey.desktop.resources.gen_every_group
import io.github.soloincode.savekey.desktop.resources.gen_exclude
import io.github.soloincode.savekey.desktop.resources.gen_exclude_lookalikes
import io.github.soloincode.savekey.desktop.resources.gen_extended
import io.github.soloincode.savekey.desktop.resources.gen_lowercase
import io.github.soloincode.savekey.desktop.resources.gen_minus
import io.github.soloincode.savekey.desktop.resources.gen_space
import io.github.soloincode.savekey.desktop.resources.gen_special
import io.github.soloincode.savekey.desktop.resources.gen_underscore
import io.github.soloincode.savekey.desktop.resources.gen_uppercase
import io.github.soloincode.savekey.desktop.resources.generator
import io.github.soloincode.savekey.desktop.resources.length_n
import io.github.soloincode.savekey.desktop.resources.none
import io.github.soloincode.savekey.desktop.resources.passphrase
import io.github.soloincode.savekey.desktop.resources.password
import io.github.soloincode.savekey.desktop.resources.regenerate
import io.github.soloincode.savekey.desktop.resources.separator
import io.github.soloincode.savekey.desktop.resources.use
import io.github.soloincode.savekey.desktop.resources.words_n
import org.jetbrains.compose.resources.stringResource

/**
 * The password and passphrase generator, as on iPhone and Android: the result with its strength,
 * Regenerate and Copy, and every option; the options are kept for next time. From the entry
 * editor it offers Use ([onUse]); on its own it only copies and closes with Done.
 */
@Composable
fun GeneratorDialog(settings: GeneratorSettings, clipboard: SecureClipboard, onDismiss: () -> Unit, onUse: ((String) -> Unit)? = null) {
    val saved = remember { settings.load() }
    var usesPassphrase by remember { mutableStateOf(saved.usesPassphrase) }
    var po by remember { mutableStateOf(saved.password) }
    var pp by remember { mutableStateOf(saved.passphrase) }
    var seed by remember { mutableIntStateOf(0) }
    val generated = remember(usesPassphrase, po, pp, seed) {
        if (usesPassphrase) PasswordGenerator.generatePassphrase(pp) else PasswordGenerator.generate(po)
    }
    LaunchedEffect(usesPassphrase, po, pp) { settings.save(GeneratorSettings.Saved(usesPassphrase, po, pp)) }
    val bits = if (usesPassphrase) PasswordGenerator.entropy(pp) else PasswordStrength.estimateBits(generated)
    val c = SK.colors
    val passwordLabel = stringResource(Res.string.password)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.width(560.dp).heightIn(max = 720.dp), shape = RoundedCornerShape(14.dp), color = c.background) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.generator), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(if (onUse == null) Res.string.done else Res.string.cancel)) }
                    if (onUse != null) {
                        Button(onClick = { onUse(generated) }, enabled = generated.isNotEmpty(), modifier = Modifier.testTag("use")) {
                            Text(stringResource(Res.string.use))
                        }
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
                    Card {
                        SelectionContainer {
                            Text(colouredPassword(generated, c), fontSize = 20.sp, fontFamily = FontFamily.Monospace,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(top = 8.dp).testTag("generated"))
                        }
                        Spacer(Modifier.height(8.dp))
                        StrengthBar(bits)
                        Row {
                            TextButton(onClick = { seed++ }, modifier = Modifier.testTag("regenerate")) { Text(stringResource(Res.string.regenerate)) }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { clipboard.copy(generated, passwordLabel) }, enabled = generated.isNotEmpty()) {
                                Text(stringResource(Res.string.copy))
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Segmented(
                        listOf(false to stringResource(Res.string.password), true to stringResource(Res.string.passphrase)),
                        usesPassphrase, { usesPassphrase = it },
                    )
                    if (usesPassphrase) {
                        Header(stringResource(Res.string.passphrase))
                        Card {
                            OptionLine {
                                Text(stringResource(Res.string.words_n, pp.wordCount), modifier = Modifier.weight(1f))
                                TextButton(onClick = { pp = pp.copy(wordCount = pp.wordCount - 1) }, enabled = pp.wordCount > 3) { Text("−", fontSize = 20.sp) }
                                TextButton(onClick = { pp = pp.copy(wordCount = pp.wordCount + 1) }, enabled = pp.wordCount < 12) { Text("+", fontSize = 20.sp) }
                            }
                            OptionLine {
                                Text(stringResource(Res.string.separator), modifier = Modifier.weight(1f))
                                OutlinedTextField(pp.separator, { pp = pp.copy(separator = it.take(3)) }, singleLine = true,
                                    placeholder = { Text(stringResource(Res.string.none)) },
                                    textStyle = TextStyle(fontFamily = FontFamily.Monospace), modifier = Modifier.width(110.dp))
                            }
                            Option(stringResource(Res.string.add_a_digit), pp.appendDigit) { pp = pp.copy(appendDigit = it) }
                        }
                        Spacer(Modifier.height(12.dp))
                        Segmented(
                            listOf(
                                PassphraseOptions.Capitalization.LOWER to stringResource(Res.string.caps_lower),
                                PassphraseOptions.Capitalization.TITLE to stringResource(Res.string.caps_title),
                                PassphraseOptions.Capitalization.UPPER to stringResource(Res.string.caps_upper),
                            ),
                            pp.capitalization, { pp = pp.copy(capitalization = it) },
                        )
                    } else {
                        Header(stringResource(Res.string.length_n, po.length))
                        Card {
                            Slider(po.length.toFloat(), { po = po.copy(length = it.toInt()) }, valueRange = 4f..128f,
                                colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent,
                                    inactiveTrackColor = c.separator),
                                modifier = Modifier.testTag("length"))
                        }
                        Header(stringResource(Res.string.characters))
                        Card {
                            Option(stringResource(Res.string.gen_uppercase), po.uppercase) { po = po.copy(uppercase = it) }
                            Option(stringResource(Res.string.gen_lowercase), po.lowercase) { po = po.copy(lowercase = it) }
                            Option(stringResource(Res.string.gen_digits), po.digits) { po = po.copy(digits = it) }
                            Option(stringResource(Res.string.gen_special), po.special) { po = po.copy(special = it) }
                            Option(stringResource(Res.string.gen_brackets), po.brackets) { po = po.copy(brackets = it) }
                            Option(stringResource(Res.string.gen_minus), po.minus) { po = po.copy(minus = it) }
                            Option(stringResource(Res.string.gen_underscore), po.underline) { po = po.copy(underline = it) }
                            Option(stringResource(Res.string.gen_space), po.space) { po = po.copy(space = it) }
                            Option(stringResource(Res.string.gen_extended), po.extendedAscii) { po = po.copy(extendedAscii = it) }
                        }
                        Header(stringResource(Res.string.advanced))
                        Card {
                            Option(stringResource(Res.string.gen_exclude_lookalikes), po.excludeAmbiguous) { po = po.copy(excludeAmbiguous = it) }
                            Option(stringResource(Res.string.gen_every_group), po.requireEveryGroup) { po = po.copy(requireEveryGroup = it) }
                            OutlinedTextField(po.customCharacters, { po = po.copy(customCharacters = it) }, singleLine = true,
                                label = { Text(stringResource(Res.string.gen_also_include)) },
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                            OutlinedTextField(po.excludedCharacters, { po = po.copy(excludedCharacters = it) }, singleLine = true,
                                label = { Text(stringResource(Res.string.gen_exclude)) },
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = SK.colors.secondaryText,
        modifier = Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp))
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(SK.colors.row).padding(horizontal = 12.dp, vertical = 4.dp),
        content = content)
}

@Composable
private fun OptionLine(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun Option(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { onChange(!checked) }.testTag(label),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked, onCheckedChange = onChange)
    }
}
