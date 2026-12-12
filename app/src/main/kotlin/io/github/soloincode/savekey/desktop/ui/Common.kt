// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.soloincode.savekey.core.PasswordStrength
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.strength_bits
import io.github.soloincode.savekey.desktop.resources.strength_fair
import io.github.soloincode.savekey.desktop.resources.strength_strong
import io.github.soloincode.savekey.desktop.resources.strength_very_strong
import io.github.soloincode.savekey.desktop.resources.strength_very_weak
import io.github.soloincode.savekey.desktop.resources.strength_weak
import org.jetbrains.compose.resources.stringResource

/** Digits blue, symbols red, letters plain, as the iPhone app shows a revealed password. */
fun colouredPassword(value: String, c: SaveKeyPalette): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < value.length) {
        val cp = value.codePointAt(i)
        val colour = when {
            Character.isDigit(cp) -> c.blue
            Character.isLetter(cp) -> c.text
            else -> c.red
        }
        withStyle(SpanStyle(color = colour)) { append(String(Character.toChars(cp))) }
        i += Character.charCount(cp)
    }
}

/** Coloured bar and "Strong · 87 bits", like the iPhone app. */
@Composable
fun StrengthBar(bits: Double) {
    val c = SK.colors
    val strength = PasswordStrength.of(bits)
    val colour = when (strength) {
        PasswordStrength.VERY_WEAK -> c.red
        PasswordStrength.WEAK -> c.orange
        PasswordStrength.FAIR -> c.yellow
        PasswordStrength.STRONG -> c.green
        PasswordStrength.VERY_STRONG -> c.mint
    }
    val label = stringResource(
        when (strength) {
            PasswordStrength.VERY_WEAK -> Res.string.strength_very_weak
            PasswordStrength.WEAK -> Res.string.strength_weak
            PasswordStrength.FAIR -> Res.string.strength_fair
            PasswordStrength.STRONG -> Res.string.strength_strong
            PasswordStrength.VERY_STRONG -> Res.string.strength_very_strong
        },
    )
    Box(Modifier.fillMaxWidth().height(5.dp).background(c.secondaryText.copy(alpha = 0.2f), RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth((bits / 128).coerceIn(0.0, 1.0).toFloat()).fillMaxHeight().background(colour, RoundedCornerShape(50)))
    }
    Spacer(Modifier.height(3.dp))
    Text(stringResource(Res.string.strength_bits, label, bits.toInt()), style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
}

/** A row of mutually exclusive choices (the iPhone's segmented control). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = SK.colors.selected,
                    activeContentColor = SK.colors.text,
                    inactiveContainerColor = SK.colors.row,
                    activeBorderColor = SK.colors.separator,
                    inactiveBorderColor = SK.colors.separator,
                ),
                label = { Text(label) },
            )
        }
    }
}
