// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.CardBrand
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.desktop.data.CardForm
import io.github.soloincode.savekey.desktop.data.CardPhotos
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.appearance_automatic
import io.github.soloincode.savekey.desktop.resources.automatic_brand
import io.github.soloincode.savekey.desktop.resources.cancel
import io.github.soloincode.savekey.desktop.resources.card_back
import io.github.soloincode.savekey.desktop.resources.card_brand
import io.github.soloincode.savekey.desktop.resources.card_checksum_long
import io.github.soloincode.savekey.desktop.resources.card_details
import io.github.soloincode.savekey.desktop.resources.card_front
import io.github.soloincode.savekey.desktop.resources.card_holder
import io.github.soloincode.savekey.desktop.resources.card_images
import io.github.soloincode.savekey.desktop.resources.card_images_footer
import io.github.soloincode.savekey.desktop.resources.card_name_placeholder
import io.github.soloincode.savekey.desktop.resources.card_number
import io.github.soloincode.savekey.desktop.resources.choose_photo
import io.github.soloincode.savekey.desktop.resources.hide
import io.github.soloincode.savekey.desktop.resources.image_unreadable
import io.github.soloincode.savekey.desktop.resources.mm
import io.github.soloincode.savekey.desktop.resources.notes
import io.github.soloincode.savekey.desktop.resources.pin_optional
import io.github.soloincode.savekey.desktop.resources.remove
import io.github.soloincode.savekey.desktop.resources.save
import io.github.soloincode.savekey.desktop.resources.saved_in
import io.github.soloincode.savekey.desktop.resources.security_code_cvv
import io.github.soloincode.savekey.desktop.resources.show
import io.github.soloincode.savekey.desktop.resources.valid_thru
import io.github.soloincode.savekey.desktop.resources.yyyy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.time.Year

/**
 * "New card" / "Edit card", as on iPhone and Android: a live picture of the card, its details,
 * photos of the front and back, and notes. [savedIn] names the folder a new card goes into.
 */
@Composable
fun CardEditor(
    heading: String,
    form: CardForm,
    savedIn: String?,
    onChange: (CardForm) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val c = SK.colors
    val card = form.card
    // A new card shows its number on the picture as it is typed.
    val reveal = remember { mutableStateOf(savedIn != null) }
    var showCvv by remember { mutableStateOf(false) }
    var unreadable by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(heading, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) }
            Button(onClick = onSave, enabled = form.canSave, modifier = Modifier.testTag("save")) { Text(stringResource(Res.string.save)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
            CardPreview(card, form.title, reveal)

            Section(stringResource(Res.string.card_details)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    CardField(stringResource(Res.string.card_name_placeholder), form.title, "edit card name",
                        capitalization = KeyboardCapitalization.Sentences) { onChange(form.copy(title = it)) }
                    CardField(stringResource(Res.string.card_holder), form.holder, "edit card holder",
                        capitalization = KeyboardCapitalization.Characters) { onChange(form.copy(holder = it)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            CardField(stringResource(Res.string.card_number), form.numberText, "edit card number", monospace = true,
                                keyboard = KeyboardType.Number) { onChange(form.withNumber(it)) }
                        }
                        if (form.digits.isNotEmpty()) {
                            Text(if (card.isNumberValid) "✓" else "⚠", color = if (card.isNumberValid) c.green else c.orange,
                                modifier = Modifier.padding(start = 12.dp).testTag(if (card.isNumberValid) "number valid" else "number invalid"))
                        }
                    }
                }
                val detected = CardBrand.detect(form.digits)
                val brands = buildList {
                    add("" to if (detected != null) stringResource(Res.string.automatic_brand, detected.displayName) else stringResource(Res.string.appearance_automatic))
                    CardBrand.entries.forEach { add(it.displayName to it.displayName) }
                    if (form.brand.isNotEmpty() && CardBrand.named(form.brand) == null) add(form.brand to form.brand)
                }
                Picker(stringResource(Res.string.card_brand), "card brand", brands, form.brand) { onChange(form.withBrand(it)) }
                Line {
                    Text(stringResource(Res.string.valid_thru), modifier = Modifier.weight(1f))
                    val mm = stringResource(Res.string.mm)
                    NumberMenu(if (form.month == 0) mm else "%02d".format(form.month), "expiry month", listOf(0) + (1..12),
                        { if (it == 0) mm else "%02d".format(it) }) { onChange(form.copy(month = it)) }
                    Text("/", color = c.secondaryText)
                    val yyyy = stringResource(Res.string.yyyy)
                    val now = Year.now().value
                    val years = ((now - 10)..(now + 20)).toMutableList().apply { if (form.year > 0 && form.year !in this) { add(form.year); sort() } }
                    NumberMenu(if (form.year == 0) yyyy else form.year.toString(), "expiry year", listOf(0) + years,
                        { if (it == 0) yyyy else it.toString() }) { onChange(form.copy(year = it)) }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            CardField(stringResource(Res.string.security_code_cvv), form.cvv, "edit cvv", monospace = true, hidden = !showCvv,
                                keyboard = KeyboardType.NumberPassword) { onChange(form.copy(cvv = PaymentCard.digits(it).take(4))) }
                        }
                        TextButton(onClick = { showCvv = !showCvv }) { Text(stringResource(if (showCvv) Res.string.hide else Res.string.show)) }
                    }
                    CardField(stringResource(Res.string.pin_optional), form.pin, "edit pin", monospace = true, hidden = true,
                        keyboard = KeyboardType.NumberPassword) { onChange(form.copy(pin = PaymentCard.digits(it).take(12))) }
                }
            }
            if (form.digits.isNotEmpty() && !card.isNumberValid) {
                Text(stringResource(Res.string.card_checksum_long), color = c.orange, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
            }

            Section(stringResource(Res.string.card_images)) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    PhotoSlot(form.front, stringResource(Res.string.card_front), "front",
                        onPicked = { onChange(form.copy(front = it)); reveal.value = true }, onUnreadable = { unreadable = true },
                        onRemove = { onChange(form.copy(front = null)) })
                    PhotoSlot(form.back, stringResource(Res.string.card_back), "back",
                        onPicked = { onChange(form.copy(back = it)) }, onUnreadable = { unreadable = true },
                        onRemove = { onChange(form.copy(back = null)) })
                }
            }
            if (unreadable) SectionError(stringResource(Res.string.image_unreadable)) else Footer(stringResource(Res.string.card_images_footer))

            OutlinedTextField(form.notes, { onChange(form.copy(notes = it)) }, label = { Text(stringResource(Res.string.notes)) },
                minLines = 4, modifier = Modifier.fillMaxWidth().padding(top = 24.dp).testTag("edit notes"))
            savedIn?.let {
                Text(stringResource(Res.string.saved_in, it), color = c.secondaryText, modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
}

@Composable
private fun CardField(
    label: String,
    value: String,
    tag: String,
    monospace: Boolean = false,
    hidden: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        textStyle = if (monospace) TextStyle(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge,
        visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(tag),
    )
}

/** A value with a drop-down of choices (month or year of "Valid thru"). */
@Composable
private fun NumberMenu(label: String, tag: String, options: List<Int>, text: (Int) -> String, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.testTag(tag)) { Text(label, fontFamily = FontFamily.Monospace) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (o in options) {
                DropdownMenuItem(text = { Text(text(o)) }, onClick = {
                    open = false
                    onPick(o)
                }, modifier = Modifier.testTag("$tag ${text(o)}"))
            }
        }
    }
}

/** One side of the card: its photo, or a placeholder; click to choose a photo, or to remove it. */
@Composable
private fun PhotoSlot(data: ByteArray?, label: String, tag: String, onPicked: (ByteArray) -> Unit, onUnreadable: () -> Unit, onRemove: () -> Unit) {
    val c = SK.colors
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    val chooseTitle = stringResource(Res.string.choose_photo)
    fun choose() {
        val file = chooseFile(chooseTitle) ?: return
        scope.launch {
            val jpeg = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrNull()?.let(CardPhotos::jpeg) }
            if (jpeg == null) onUnreadable() else onPicked(jpeg)
        }
    }
    Box {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (data == null) choose() else menu = true }.testTag("photo $tag")) {
            val bitmap = remember(data) { data?.let(::decodeImage) }
            if (bitmap != null) {
                Image(bitmap, contentDescription = label, contentScale = ContentScale.Fit, modifier = Modifier.height(72.dp).clip(RoundedCornerShape(6.dp)))
            } else {
                Box(Modifier.size(110.dp, 72.dp).clip(RoundedCornerShape(6.dp)).background(c.secondaryText.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center) {
                    Text("+", style = MaterialTheme.typography.headlineSmall, color = c.accent)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(chooseTitle) }, onClick = {
                menu = false
                choose()
            })
            DropdownMenuItem(text = { Text(stringResource(Res.string.remove), color = c.red) }, onClick = {
                menu = false
                onRemove()
            }, modifier = Modifier.testTag("remove photo $tag"))
        }
    }
}
