package app.postbuddy.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PhotoWithAnalysis
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Vorschau beim Darüberfahren mit der Maus (Mac): Nach kurzem Verweilen erscheint das Foto groß
 * neben dem Vorschaubild, bei einer Serie mit den anderen Bildern der Serie darunter. Ein Klick
 * öffnet wie bisher die Detailansicht. Auf dem Handy (Touch) passiert nichts.
 *
 * @param groupId Serie des Fotos; nur bei [groupSize] > 1 werden die Serienbilder gezeigt.
 */
@Composable
fun HoverPreview(
    photo: PhotoEntity,
    modifier: Modifier = Modifier,
    groupId: Long? = null,
    groupSize: Int = 1,
    content: @Composable BoxScope.() -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(hovered) {
        if (hovered) {
            delay(HOVER_DELAY_MS)
            show = true
        } else {
            show = false
        }
    }
    Box(
        modifier
            .onGloballyPositioned { anchor = it.boundsInWindow() }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.type != PointerType.Mouse }) continue
                        when (event.type) {
                            PointerEventType.Enter -> hovered = true
                            PointerEventType.Exit, PointerEventType.Press -> hovered = false
                        }
                    }
                }
            },
    ) {
        content()
        if (show) PreviewPopup(photo, anchor, if (groupSize > 1) groupId else null)
    }
}

@Composable
private fun PreviewPopup(photo: PhotoEntity, anchor: Rect, groupId: Long?) {
    val services = LocalAppServices.current
    val window = LocalWindowInfo.current.containerSize
    if (window.width <= 0 || anchor == Rect.Zero) return
    val density = LocalDensity.current
    val series by remember(groupId) {
        if (groupId == null) flowOf(emptyList()) else services.database.analysisDao().observeSeries(groupId)
    }.collectAsState(emptyList<PhotoWithAnalysis>())
    var aspect by remember(photo.id) { mutableFloatStateOf(0.8f) }

    val margin = with(density) { 12.dp.toPx() }
    val stripPx = if (groupId != null) with(density) { (STRIP_THUMB + 32.dp).toPx() } else 0f
    val chromePx = with(density) { 16.dp.toPx() } // Innenabstand der Karte
    // Größter freier Platz neben dem Vorschaubild (rechts, links, unten, oben).
    val spaces = listOf(
        Placement.RIGHT to IntSize((window.width - anchor.right - 2 * margin).toInt(), (window.height - 2 * margin).toInt()),
        Placement.LEFT to IntSize((anchor.left - 2 * margin).toInt(), (window.height - 2 * margin).toInt()),
        Placement.BELOW to IntSize((window.width - 2 * margin).toInt(), (window.height - anchor.bottom - 2 * margin).toInt()),
        Placement.ABOVE to IntSize((window.width - 2 * margin).toInt(), (anchor.top - 2 * margin).toInt()),
    )
    fun imageSize(space: IntSize): IntSize {
        val maxW = min(space.width - chromePx, window.height * MAX_HEIGHT_FRACTION * 1.5f)
        val maxH = min(space.height - chromePx - stripPx, window.height * MAX_HEIGHT_FRACTION)
        if (maxW <= 0 || maxH <= 0) return IntSize.Zero
        val w = min(maxW, maxH * aspect)
        return IntSize(w.roundToInt(), (w / aspect).roundToInt())
    }
    val (placement, size) = spaces.map { (p, s) -> p to imageSize(s) }.maxBy { it.second.width * it.second.height }
    val minSide = with(density) { 160.dp.toPx() }
    if (max(size.width, size.height) < minSide) return // zu wenig Platz: lieber gar keine Vorschau

    Popup(
        popupPositionProvider = remember(anchor, placement) { BesideAnchor(anchor, placement, margin.roundToInt()) },
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                with(density) {
                    AsyncImage(
                        model = imageModel(services.ui, photo),
                        contentDescription = photo.displayName,
                        contentScale = ContentScale.Fit,
                        onSuccess = { s ->
                            val i = s.painter.intrinsicSize
                            if (i.width > 0 && i.height > 0) aspect = i.width / i.height
                        },
                        modifier = Modifier
                            .size(size.width.toDp(), size.height.toDp())
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black),
                    )
                }
                if (groupId != null && series.size > 1) {
                    val fit = with(density) { (size.width / (STRIP_THUMB + 4.dp).toPx()).toInt() }
                    SeriesRow(series, photo.id, fit.coerceIn(1, MAX_SERIES))
                }
            }
        }
    }
}

@Composable
private fun SeriesRow(series: List<PhotoWithAnalysis>, currentId: Long, maxCount: Int) {
    val ui = LocalAppServices.current.ui
    val shown = series.take(maxCount)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            shown.forEach { item ->
                AsyncImage(
                    model = imageModel(ui, item.photo),
                    contentDescription = item.photo.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(STRIP_THUMB)
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (item.photo.id == currentId) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(6.dp))
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
        Text(
            if (series.size > shown.size) "${series.size} · +${series.size - shown.size}" else "${series.size}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private enum class Placement { RIGHT, LEFT, BELOW, ABOVE }

/** Legt die Vorschau neben das Vorschaubild, nie darüber (sonst verlöre es den Mauszeiger). */
private class BesideAnchor(private val anchor: Rect, private val placement: Placement, private val margin: Int) :
    PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val a = anchor
        fun clampX(x: Float) = x.roundToInt().coerceIn(margin, max(margin, windowSize.width - popupContentSize.width - margin))
        fun clampY(y: Float) = y.roundToInt().coerceIn(margin, max(margin, windowSize.height - popupContentSize.height - margin))
        val centerY = a.center.y - popupContentSize.height / 2f
        val centerX = a.center.x - popupContentSize.width / 2f
        return when (placement) {
            Placement.RIGHT -> IntOffset((a.right + margin).roundToInt(), clampY(centerY))
            Placement.LEFT -> IntOffset((a.left - margin - popupContentSize.width).roundToInt(), clampY(centerY))
            Placement.BELOW -> IntOffset(clampX(centerX), (a.bottom + margin).roundToInt())
            Placement.ABOVE -> IntOffset(clampX(centerX), (a.top - margin - popupContentSize.height).roundToInt())
        }
    }
}

private const val HOVER_DELAY_MS = 350L
private const val MAX_HEIGHT_FRACTION = 0.75f
private const val MAX_SERIES = 8
private val STRIP_THUMB = 56.dp
