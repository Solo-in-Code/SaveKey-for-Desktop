// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.soloincode.savekey.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.soloincode.savekey.core.Attachment
import io.github.soloincode.savekey.core.CardBrand
import io.github.soloincode.savekey.core.CustomIcon
import io.github.soloincode.savekey.core.KPEntry
import io.github.soloincode.savekey.core.PaymentCard
import io.github.soloincode.savekey.desktop.data.SecureClipboard
import io.github.soloincode.savekey.desktop.data.TemporaryFiles
import io.github.soloincode.savekey.desktop.resources.Res
import io.github.soloincode.savekey.desktop.resources.card_back
import io.github.soloincode.savekey.desktop.resources.card_brand
import io.github.soloincode.savekey.desktop.resources.card_checksum_short
import io.github.soloincode.savekey.desktop.resources.card_click_to_reveal
import io.github.soloincode.savekey.desktop.resources.card_details
import io.github.soloincode.savekey.desktop.resources.card_front
import io.github.soloincode.savekey.desktop.resources.card_holder
import io.github.soloincode.savekey.desktop.resources.card_holder_caps
import io.github.soloincode.savekey.desktop.resources.card_images
import io.github.soloincode.savekey.desktop.resources.card_number
import io.github.soloincode.savekey.desktop.resources.card_word
import io.github.soloincode.savekey.desktop.resources.card_word_caps
import io.github.soloincode.savekey.desktop.resources.mm_yy
import io.github.soloincode.savekey.desktop.resources.pin
import io.github.soloincode.savekey.desktop.resources.security_code_cvv
import io.github.soloincode.savekey.desktop.resources.valid_thru
import io.github.soloincode.savekey.desktop.resources.valid_thru_caps
import io.github.soloincode.savekey.desktop.resources.valid_thru_expired
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.border
import io.github.soloincode.savekey.desktop.data.WebsiteIcon
import io.github.soloincode.savekey.desktop.data.WebsiteIconStore
import org.jetbrains.compose.resources.stringResource

// Payment cards, drawn like the iPhone app's (CardStyle.swift, PaymentCardViews.swift) and Android's.

private fun rgb(r: Double, g: Double, b: Double) = Color(r.toFloat(), g.toFloat(), b.toFloat())

/** The two colours of a card's gradient, per brand. */
fun cardColors(brand: CardBrand?): List<Color> = when (brand) {
    CardBrand.VISA -> listOf(rgb(0.07, 0.16, 0.47), rgb(0.16, 0.38, 0.80))
    CardBrand.MASTERCARD -> listOf(rgb(0.13, 0.13, 0.16), rgb(0.85, 0.33, 0.13))
    CardBrand.AMEX -> listOf(rgb(0.04, 0.40, 0.53), rgb(0.31, 0.69, 0.80))
    CardBrand.DISCOVER -> listOf(rgb(0.90, 0.42, 0.08), rgb(0.98, 0.68, 0.25))
    CardBrand.DINERS -> listOf(rgb(0.20, 0.27, 0.36), rgb(0.45, 0.53, 0.62))
    CardBrand.JCB -> listOf(rgb(0.00, 0.38, 0.24), rgb(0.18, 0.62, 0.40))
    CardBrand.UNION_PAY -> listOf(rgb(0.72, 0.09, 0.14), rgb(0.10, 0.30, 0.60))
    CardBrand.MAESTRO -> listOf(rgb(0.05, 0.24, 0.55), rgb(0.80, 0.15, 0.20))
    CardBrand.ELO -> listOf(rgb(0.07, 0.07, 0.09), rgb(0.32, 0.32, 0.36))
    CardBrand.HIPERCARD -> listOf(rgb(0.62, 0.04, 0.08), rgb(0.88, 0.20, 0.20))
    CardBrand.MIR -> listOf(rgb(0.00, 0.44, 0.30), rgb(0.25, 0.70, 0.45))
    CardBrand.RUPAY -> listOf(rgb(0.10, 0.29, 0.55), rgb(0.94, 0.50, 0.10))
    null -> listOf(rgb(0.20, 0.24, 0.30), rgb(0.42, 0.47, 0.54))
}

/** Short label printed on the small card icon. */
private fun shortLabel(brand: CardBrand?): String = when (brand) {
    CardBrand.VISA -> "VISA"
    CardBrand.MASTERCARD -> "MC"
    CardBrand.AMEX -> "AMEX"
    CardBrand.DISCOVER -> "DISC"
    CardBrand.DINERS -> "DC"
    CardBrand.JCB -> "JCB"
    CardBrand.UNION_PAY -> "UP"
    CardBrand.MAESTRO -> "MAE"
    CardBrand.ELO -> "ELO"
    CardBrand.HIPERCARD -> "HIPER"
    CardBrand.MIR -> "MIR"
    CardBrand.RUPAY -> "RUPAY"
    null -> ""
}

private val chipGold = listOf(rgb(0.97, 0.87, 0.56), rgb(0.78, 0.62, 0.29))

/** The gold chip. */
@Composable
private fun CardChip(modifier: Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(6.dp)).background(Brush.linearGradient(chipGold))) {
        val line = Color.Black.copy(alpha = 0.22f)
        drawLine(line, Offset(size.width * 0.33f, 0f), Offset(size.width * 0.33f, size.height), 1.dp.toPx())
        drawLine(line, Offset(size.width * 0.67f, 0f), Offset(size.width * 0.67f, size.height), 1.dp.toPx())
        drawLine(line, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 1.dp.toPx())
    }
}

/** Three arcs: the contactless sign. */
@Composable
private fun ContactlessSign(modifier: Modifier) {
    Canvas(modifier.alpha(0.85f)) {
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        for (i in 1..3) {
            val r = size.height * 0.17f * i
            drawArc(
                Color.White,
                startAngle = -50f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(size.width * 0.15f - r, size.height / 2 - r),
                size = Size(r * 2, r * 2),
                style = stroke,
            )
        }
    }
}

/** A card-shaped picture with the card's details (as on iPhone). The number shows only its last group unless [revealNumber]. */
@Composable
fun PaymentCardView(card: PaymentCard, title: String, revealNumber: Boolean, modifier: Modifier = Modifier) {
    val brand = card.resolvedBrand
    val cardWord = stringResource(Res.string.card_word_caps)
    val number = when {
        card.number.isEmpty() -> "•••• •••• •••• ••••"
        revealNumber -> card.formattedNumber
        else -> {
            val groups = card.formattedNumber.split(" ")
            groups.mapIndexed { i, g -> if (i == groups.lastIndex) g else "•".repeat(g.length) }.joinToString(" ")
        }
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .shadow(10.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(cardColors(brand))),
    ) {
        val w = maxWidth
        // Soft circles, as on iPhone.
        Box(Modifier.size(w * 0.7f).offset(x = w * 0.55f, y = -w * 0.25f).background(Color.White.copy(alpha = 0.08f), CircleShape))
        Box(Modifier.size(w * 0.52f).offset(x = -w * 0.2f, y = w * 0.33f).background(Color.White.copy(alpha = 0.05f), CircleShape))
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.Top) {
                Text(title.ifEmpty { " " }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(card.brandName.ifEmpty { cardWord }.uppercase(), fontSize = 17.sp, fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic, color = Color.White, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardChip(Modifier.size(42.dp, 31.dp))
                Spacer(Modifier.width(10.dp))
                ContactlessSign(Modifier.size(22.dp, 26.dp))
            }
            Text(number, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = Color.White,
                maxLines = 1, softWrap = false, modifier = Modifier.testTag("card number shown"))
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.card_holder_caps), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
                    Text(card.holder.ifEmpty { "—" }.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(Res.string.valid_thru_caps), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
                    Text(card.expiry?.shortString ?: stringResource(Res.string.mm_yy), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace, color = Color.White)
                }
            }
        }
    }
}

/** Small card-shaped icon used in entry lists. */
@Composable
fun CardBadge(brand: CardBrand?, size: Dp, dimmed: Boolean = false) {
    Box(Modifier.size(size).alpha(if (dimmed) 0.45f else 1f), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size, size * 0.66f).clip(RoundedCornerShape(size * 0.12f)).background(Brush.linearGradient(cardColors(brand)))) {
            Box(Modifier.padding(start = size * 0.12f, top = size * 0.14f).size(size * 0.22f, size * 0.16f)
                .background(rgb(0.95, 0.82, 0.48), RoundedCornerShape(size * 0.04f)))
            Text(shortLabel(brand), fontSize = (size.value * 0.18f).sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1,
                softWrap = false, modifier = Modifier.align(Alignment.BottomEnd).padding(end = size * 0.08f, bottom = size * 0.04f))
        }
    }
}

/** The website logos, while "Show website icons" is on; null when it is off. */
val LocalWebsiteIcons = staticCompositionLocalOf<WebsiteIconStore?> { null }

/**
 * An entry's icon, as on iPhone: its custom icon, a small card for a payment card, the website's
 * logo when "Show website icons" is on (and it has been downloaded), or its standard icon.
 */
@Composable
fun EntryIcon(entry: KPEntry, customIcon: CustomIcon?, size: Dp, dimmed: Boolean = false) {
    val card = if (customIcon == null) PaymentCard.from(entry) else null
    val store = LocalWebsiteIcons.current
    val host = if (store != null && customIcon == null && card == null) WebsiteIcon.host(entry) else null
    if (store != null && host != null) LaunchedEffect(host) { store.request(host) }
    val logo = host?.let { store?.icons?.get(it) }
    when {
        card != null -> CardBadge(card.resolvedBrand, size, dimmed)
        logo != null -> WebsiteLogo(logo, size, dimmed)
        else -> KeePassIcon(entry.iconID, customIcon, size = size, dimmed = dimmed)
    }
}

/** A website's logo: edge to edge when it fills its square, otherwise on white with a margin. */
@Composable
fun WebsiteLogo(icon: WebsiteIconStore.CachedIcon, size: Dp, dimmed: Boolean = false) {
    val shape = RoundedCornerShape(size * 0.26f)
    val outline = Modifier.border(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f), shape)
    if (icon.fullBleed) {
        Image(icon.image, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).alpha(if (dimmed) 0.45f else 1f).clip(shape).then(outline).testTag("website icon"))
    } else {
        Box(Modifier.size(size).alpha(if (dimmed) 0.45f else 1f).clip(shape).background(Color.White).then(outline).testTag("website icon"),
            contentAlignment = Alignment.Center) {
            Image(icon.image, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.padding(size * 0.14f).fillMaxSize())
        }
    }
}

/** A card's second line in lists: "Visa •••• 1111 · 08/29". */
@Composable
fun cardSummary(card: PaymentCard): String {
    val cardWord = stringResource(Res.string.card_word)
    return buildString {
        append(if (card.number.isEmpty()) card.brandName else "${card.brandName.ifEmpty { cardWord }} •••• ${card.last4}")
        card.expiry?.let { append(" · ").append(it.shortString) }
    }
}

/** The card picture at the top of a card: click to show or hide the number. */
@Composable
fun CardPreview(card: PaymentCard, title: String, reveal: MutableState<Boolean>) {
    Column(Modifier.widthIn(max = 420.dp)) {
        PaymentCardView(card, title, reveal.value,
            Modifier.clip(RoundedCornerShape(18.dp)).clickable { reveal.value = !reveal.value }.testTag("card picture"))
        Text(stringResource(Res.string.card_click_to_reveal), style = MaterialTheme.typography.bodySmall, color = SK.colors.secondaryText,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp))
    }
}

/** "Card details" and "Card images" in a card's details. The number shares [reveal] with the picture. */
@Composable
fun CardDetails(entry: KPEntry, card: PaymentCard, reveal: MutableState<Boolean>, clipboard: SecureClipboard, showByDefault: Boolean) {
    val c = SK.colors
    DetailsHeading(stringResource(Res.string.card_details))
    DetailsSection {
        val rows = buildList {
            if (card.number.isNotEmpty()) add(DetailField(stringResource(Res.string.card_number), card.number, hidden = true, display = card.formattedNumber,
                hiddenDisplay = card.maskedNumber))
            if (card.holder.isNotEmpty()) add(DetailField(stringResource(Res.string.card_holder), card.holder, hidden = false))
            if (card.brandName.isNotEmpty()) add(DetailField(stringResource(Res.string.card_brand), card.brandName, hidden = false, copyable = false))
            card.expiry?.let { e ->
                val expired = e.isExpired()
                add(DetailField(stringResource(if (expired) Res.string.valid_thru_expired else Res.string.valid_thru), e.shortString,
                    hidden = false, warning = expired))
            }
            if (card.cvv.isNotEmpty()) add(DetailField(stringResource(Res.string.security_code_cvv), card.cvv, hidden = true))
            if (card.pin.isNotEmpty()) add(DetailField(stringResource(Res.string.pin), card.pin, hidden = true))
        }
        rows.forEachIndexed { i, f ->
            DetailFieldRow(f, clipboard, entry, showByDefault, reveal = if (i == 0 && card.number.isNotEmpty()) reveal else null)
            if (i < rows.lastIndex) HorizontalDivider(color = c.separator)
        }
    }
    if (card.number.isNotEmpty() && !card.isNumberValid) {
        Text("⚠ " + stringResource(Res.string.card_checksum_short), color = c.orange, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 12.dp, top = 6.dp))
    }
    val images = cardImages(entry)
    if (images.isNotEmpty()) {
        DetailsHeading(stringResource(Res.string.card_images))
        DetailsSection {
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (a in images) {
                    val bitmap = remember(a) { decodeImage(a.data) }
                    if (bitmap != null) {
                        val label = stringResource(if (a.name == PaymentCard.FRONT_IMAGE_NAME) Res.string.card_front else Res.string.card_back)
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { openFile(TemporaryFiles.write(a.name, a.data)) }
                                .testTag("card image $label")) {
                            Image(bitmap, contentDescription = label, contentScale = ContentScale.Fit,
                                modifier = Modifier.heightIn(max = 110.dp).clip(RoundedCornerShape(8.dp)))
                            Spacer(Modifier.height(4.dp))
                            Text(label, style = MaterialTheme.typography.bodySmall, color = c.secondaryText)
                        }
                    }
                }
            }
        }
    }
}

/** The card's photos (front first). */
fun cardImages(entry: KPEntry): List<Attachment> =
    entry.attachments.filter { it.name in PaymentCard.IMAGE_NAMES }.sortedBy { if (it.name == PaymentCard.FRONT_IMAGE_NAME) 0 else 1 }

/** A picture for the screen, or null if the bytes aren't one. */
fun decodeImage(data: ByteArray): ImageBitmap? =
    runCatching { org.jetbrains.skia.Image.makeFromEncoded(data).toComposeImageBitmap() }.getOrNull()
