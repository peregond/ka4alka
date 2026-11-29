package cc.ka4alka.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import coil.compose.AsyncImage
import cc.ka4alka.core.Title
import java.util.Locale

/** The one focus treatment of the app: the item grows a little and gets a white ring, as on the desktop hover. */
@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    focusedScale: Float = 1.06f,
    ring: Boolean = true,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, label = "focusScale")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .then(if (focused && ring) Modifier.border(BorderStroke(3.dp, Color.White), shape) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) { content(focused) }
}

/** A pill button. `primary` is the white call to action; the other is a translucent secondary. */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, primary: Boolean = false, enabled: Boolean = true, tint: Color? = null) {
    Focusable(onClick = { if (enabled) onClick() }, modifier = modifier.height(52.dp), shape = CircleShape, focusedScale = 1.05f) { focused ->
        // A tinted button has two states: a quiet tone of its colour at rest, the full colour with dark ink when focused.
        val container = when {
            tint != null -> if (focused) tint else tint.copy(alpha = 0.22f)
            primary && focused -> Color.White
            primary -> Color(0xF2FFFFFF)
            focused -> Color(0x40FFFFFF)
            else -> Color(0x26FFFFFF)
        }
        val content = if (tint != null) (if (focused) Color(0xFF06140F) else tint).copy(alpha = if (enabled) 1f else 0.5f) else if (primary) KD.accentInk.copy(alpha = if (enabled) 1f else 0.5f) else Color.White.copy(alpha = if (enabled) 1f else 0.5f)
        Row(Modifier.background(container).padding(horizontal = 26.dp).height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon != null) Icon(icon, null, tint = content, modifier = Modifier.size(24.dp))
            Text(text, color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false) {
    Focusable(onClick = onClick, modifier = modifier.size(52.dp), shape = CircleShape, focusedScale = 1.08f) { focused ->
        Box(Modifier.fillMaxSize().background(if (focused) Color(0x59FFFFFF) else Color(0x2EFFFFFF)), contentAlignment = Alignment.Center) {
            Icon(icon, description, tint = if (active) Color(0xFFFF453A) else Color.White, modifier = Modifier.size(26.dp))
        }
    }
}

/** A filter chip (genre, season, limit). Selected chips are filled with the accent. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Focusable(onClick = onClick, modifier = modifier.height(44.dp), shape = RoundedCornerShape(14.dp), focusedScale = 1.06f) { focused ->
        Box(
            Modifier.background(if (selected) Color.White else if (focused) KD.surfaceHigh else KD.surface).padding(horizontal = 22.dp).height(44.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, color = if (selected) Color.Black else Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

@Composable
fun RatingBadge(value: Double, source: String, modifier: Modifier = Modifier) {
    val color = if (source == "КП") KD.kinopoisk else KD.imdb
    Row(modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xB3000000)).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(source, color = color, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        Text(String.format(Locale.US, "%.1f", value), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TagText(text: String, modifier: Modifier = Modifier, color: Color = Color.White) {
    Text(
        text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x33FFFFFF)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun Poster(url: String?, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp), person: Boolean = false) {
    Box(modifier.clip(shape).background(KD.surface), contentAlignment = Alignment.Center) {
        // The placeholder stays under the picture, so a photo that fails to load still shows an icon instead of an empty circle.
        Icon(if (person) Icons.Filled.Person else Icons.Filled.Movie, null, tint = KD.textTertiary, modifier = Modifier.size(if (person) 40.dp else 48.dp))
        if (url != null) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** A catalog card: poster with the rating in the corner, title and year below. */
@Composable
fun PosterCard(title: Title, onClick: () -> Unit, modifier: Modifier = Modifier, width: Int = 150, page: String? = null, group: String = "", progress: Float? = null, caption: String? = null) {
    // With a page name the card is remembered: coming back to the page puts the focus on the card the viewer left.
    val memory = LocalPageMemory.current
    val requester = remember { androidx.compose.ui.focus.FocusRequester() }
    val cardKey = "$group/${title.id}"
    val restore = remember { page != null && memory.focused(page) == cardKey }
    if (restore) LaunchedEffect(Unit) {
        for (attempt in 0..3) { if (runCatching { requester.requestFocus() }.isSuccess) break; delay(80) }
    }
    val tracked = if (page != null) Modifier.focusRequester(requester).onFocusChanged { if (it.isFocused) memory.setFocused(page, cardKey) } else Modifier
    Column(modifier.width(width.dp)) {
        Focusable(onClick = onClick, modifier = Modifier.width(width.dp).height((width * 3 / 2).dp).then(tracked), shape = RoundedCornerShape(16.dp)) {
            Poster(remember(title.poster) { cardPoster(title.poster) }, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
            val rating = title.rating
            if (rating != null) RatingBadge(rating, title.ratingSource ?: "", Modifier.align(Alignment.TopEnd).padding(8.dp))
            // How far the viewer got, as a thin bar along the bottom of the poster.
            if (progress != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(6.dp).background(Color(0x99000000))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0.03f, 1f)).height(6.dp).background(KD.accent))
            }
        }
        Text(title.title, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp, start = 2.dp))
        Text(caption ?: if (title.year > 0) title.year.toString() else "", color = KD.textTertiary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 2.dp))
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = modifier.padding(start = 56.dp + LEFT_INSET, bottom = 14.dp))
}

@Composable
fun Message(title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = Color.White, style = MaterialTheme.typography.headlineMedium)
        Text(text, color = KD.textSecondary, style = MaterialTheme.typography.bodyLarge)
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.1f ГБ", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.0f МБ", bytes / 1048576.0)
    bytes > 0 -> String.format(Locale.US, "%.0f КБ", bytes / 1024.0)
    else -> "0"
}

fun formatSpeed(bytesPerSecond: Int): String = when {
    bytesPerSecond >= 1 shl 20 -> String.format(Locale.US, "%.1f МБ/с", bytesPerSecond / 1048576.0)
    bytesPerSecond >= 1024 -> String.format(Locale.US, "%d КБ/с", bytesPerSecond / 1024)
    else -> "0 КБ/с"
}

fun formatEta(seconds: Long?): String = when {
    seconds == null -> ""
    seconds >= 3600 -> "осталось ${seconds / 3600} ч ${seconds % 3600 / 60} мин"
    seconds >= 60 -> "осталось ${seconds / 60} мин"
    else -> "осталось меньше минуты"
}

/**
 * Lets a row run to the screen edges: [margin] on the right, and on the left as far as the screen edge.
 * The page starts at the screen's left edge (the menu is drawn over it), and its own left padding is the page margin plus [LEFT_INSET];
 * a row inside that padding grows back by the same amount, so the first item still lines up with the page margin and posters slide away under the menu.
 */
val LEFT_INSET = 84.dp
fun Modifier.bleed(margin: androidx.compose.ui.unit.Dp): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val left = (margin + LEFT_INSET).roundToPx()
        val right = margin.roundToPx()
        val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + left + right))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-left, 0) }
    },
)

/** A grey block that breathes while something loads, so the page has its shape before the content arrives. */
@Composable
fun Shimmer(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(14.dp)) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.07f, targetValue = 0.18f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "shimmerAlpha",
    )
    Box(modifier.clip(shape).background(Color.White.copy(alpha = alpha)))
}

/** The shape of the home page while the library loads: a banner and two rows of posters. */
@Composable
fun LibrarySkeleton() {
    Column(Modifier.fillMaxSize().padding(start = 56.dp + LEFT_INSET, end = 56.dp, top = 36.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        Shimmer(Modifier.fillMaxWidth().height(300.dp), RoundedCornerShape(24.dp))
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { repeat(9) { Shimmer(Modifier.width(150.dp).height(225.dp), RoundedCornerShape(16.dp)) } }
        }
    }
}

/** The first screen while the library loads: the app's icon breathing on black, then the home page appears in its place. */
@Composable
fun Splash(text: String) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "splash")
    val pulse by transition.animateFloat(
        initialValue = 0.6f, targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "splashPulse",
    )
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(cc.ka4alka.tv.R.drawable.ic_launcher), null,
            Modifier.size(112.dp).clip(RoundedCornerShape(30.dp)).graphicsLayer { alpha = pulse; scaleX = 0.94f + 0.06f * pulse; scaleY = scaleX },
        )
        Text("Качалка", color = Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 26.dp))
        Text(text, color = KD.textTertiary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
    }
}

/** An empty page: a large icon in a tinted circle, a title, a hint and, when there is something to do about it, a button. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(top = 56.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(112.dp).clip(CircleShape).background(KD.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = KD.accent, modifier = Modifier.size(56.dp))
        }
        Text(title, color = Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
        Text(text, color = KD.textSecondary, style = MaterialTheme.typography.bodyLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(0.6f))
        if (actionLabel != null) PillButton(actionLabel, onClick = onAction, primary = true, modifier = Modifier.padding(top = 10.dp))
    }
}

/** The rating as the Mac app shows it: a small solid label of the service, then the number in plain white. */
@Composable
fun RatingMark(value: Double, source: String, modifier: Modifier = Modifier) {
    val kinopoisk = source == "КП"
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            source, color = if (kinopoisk) Color.White else Color.Black, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(if (kinopoisk) KD.kinopoisk else KD.imdb).padding(horizontal = 7.dp, vertical = 2.dp),
        )
        Text(String.format(Locale.US, "%.1f", value), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * A row of focusable items needs room at its ends: the focused item grows and gets a ring, and a scrolling row clips everything outside its own bounds.
 * The row is made [inset] wider on both sides and its content padding must be [inset] too, so the first item stays where it was.
 */
fun Modifier.focusInset(inset: androidx.compose.ui.unit.Dp): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val extra = inset.roundToPx()
        val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + 2 * extra))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
    },
)

/** Cards show the smaller 342 px poster from the same image service: a fifth of the bytes to download and decode, and the shelves scroll lighter. */
fun cardPoster(url: String?): String? = url?.replace("/t/p/w500/", "/t/p/w342/")
