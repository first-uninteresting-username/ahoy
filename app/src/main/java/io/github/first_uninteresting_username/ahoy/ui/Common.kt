package io.github.first_uninteresting_username.ahoy.ui

import android.content.Context
import android.graphics.ImageDecoder
import androidx.core.net.toUri
import android.text.format.DateUtils
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.first_uninteresting_username.ahoy.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Material 3 Expressive with Material You colors. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialExpressiveTheme(colorScheme = colors, content = content)
}

@android.annotation.SuppressLint("ModifierParameter") // Nearly every call passes only an icon and a description.
@Composable
fun Symbol(@DrawableRes icon: Int, description: String? = null, modifier: Modifier = Modifier) =
    Icon(painterResource(icon), description, modifier)

@Composable
fun BackButton(onBack: () -> Unit) = IconButton(onClick = onBack, shapes = androidx.compose.material3.IconButtonDefaults.shapes()) {
    Symbol(R.drawable.ic_arrow_back_o, "Back")
}

private val photoCache = LruCache<String, ImageBitmap>(200)

@Composable
private fun rememberPhoto(uri: String?, size: Dp): ImageBitmap? {
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { size.roundToPx() }
    val key = "$uri@$pixels"
    val photo by produceState(uri?.let { photoCache.get(key) }, key) {
        value = uri?.let { photoCache.get(key) ?: loadPhoto(context, it, pixels)?.also { p -> photoCache.put(key, p) } }
    }
    return photo
}

private suspend fun loadPhoto(context: Context, uri: String, pixels: Int) = withContext(Dispatchers.IO) {
    runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri.toUri())) { decoder, info, _ ->
            val scale = pixels.toFloat() / minOf(info.size.width, info.size.height)
            if (scale < 1) {
                decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1),
                )
            }
        }.asImageBitmap()
    }.getOrNull()
}

private val avatarPolygons = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Cookie6Sided,
    MaterialShapes.Pill, MaterialShapes.Cookie4Sided, MaterialShapes.Gem, MaterialShapes.Clover8Leaf,
    MaterialShapes.Pentagon, MaterialShapes.Flower,
)

/** Each person keeps one shape and color everywhere in the app. */
@Composable
fun avatarShape(seed: String): Shape = avatarPolygons[seed.hashCode().mod(avatarPolygons.size)].toShape()

fun avatarPolygon(seed: String) = avatarPolygons[seed.hashCode().mod(avatarPolygons.size)]

@Composable
fun avatarColors(seed: String): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when ((seed.hashCode() / avatarPolygons.size).mod(3)) {
        0 -> scheme.primaryContainer to scheme.onPrimaryContainer
        1 -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.tertiaryContainer to scheme.onTertiaryContainer
    }
}

@Composable
fun Avatar(name: String?, photo: String?, size: Dp, modifier: Modifier = Modifier, shape: Shape = avatarShape(name.orEmpty())) {
    val (container, content) = avatarColors(name.orEmpty())
    val image = rememberPhoto(photo, size)
    Box(modifier.size(size).clip(shape).background(container), contentAlignment = Alignment.Center) {
        val initial = name?.firstOrNull { it.isLetter() }
        when {
            image != null -> Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            initial != null -> Text(
                initial.uppercase(),
                color = content,
                fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() },
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            else -> Icon(painterResource(R.drawable.ic_person), null, Modifier.size(size * 0.5f), tint = content)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.fillMaxWidth().padding(start = 12.dp, top = 16.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleSmallEmphasized,
    color = MaterialTheme.colorScheme.primary,
)

/** One row of a connected group: outer corners are large, inner corners small. */
@Composable
fun GroupItem(
    index: Int,
    count: Int,
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    titleColor: Color = Color.Unspecified,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val shapes = ListItemDefaults.segmentedShapes(index, count)
    val colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    val spaced = modifier.padding(bottom = if (index == count - 1) 0.dp else ListItemDefaults.SegmentedGap)
    val support: (@Composable () -> Unit)? = supporting?.let { { Text(it) } }
    if (onClick == null) {
        SegmentedListItem(
            shapes = shapes, modifier = spaced, colors = colors, leadingContent = leading,
            trailingContent = trailing, supportingContent = support,
        ) { Text(title, color = titleColor) }
    } else {
        SegmentedListItem(
            onClick = onClick, shapes = shapes, modifier = spaced, colors = colors, leadingContent = leading,
            trailingContent = trailing, supportingContent = support, onLongClick = onLongClick,
            onLongClickLabel = onLongClickLabel,
        ) { Text(title, color = titleColor) }
    }
}

@Composable
fun EmptyState(
    @DrawableRes icon: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
) = Column(
    modifier.fillMaxSize().padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
) {
    Box(
        Modifier.size(120.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
    Text(title, style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
    Text(
        body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (action != null) Button(onClick = onAction, shapes = ButtonDefaults.shapes()) { Text(action) }
}

fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofLocalizedDate(if (day.year == today.year) FormatStyle.FULL else FormatStyle.LONG))
    }
}

fun timeOfDay(context: Context, millis: Long): String =
    DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_TIME)

fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

fun duration(seconds: Long): String = DateUtils.formatElapsedTime(seconds)
