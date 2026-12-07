package app.postbuddy.ui.editor

import app.postbuddy.ui.platform.PlatformBackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import kotlin.math.roundToInt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import app.postbuddy.ui.common.LocalAppServices
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.posts.PostRules
import app.postbuddy.posts.SmartCrop
import app.postbuddy.posts.TikTokFrame
import app.postbuddy.ui.common.TikTokBackdrop
import app.postbuddy.ui.common.imageModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * Zuschnitt bearbeiten wie bei Instagram: Der 4:5-Rahmen bleibt fest, das
 * Foto darunter wird mit zwei Fingern gezoomt und mit einem Finger
 * verschoben. Außerhalb des Rahmens ist das Foto abgedunkelt zu sehen.
 * Die gestrichelten Linien zeigen, was im 3:4-Profilraster sichtbar bleibt.
 *
 * Mit [tiktok] ist der Rahmen 9:16 und lässt sich weiter herauszoomen als
 * das Foto groß ist (bis das ganze Foto sichtbar ist); den Rand füllt dann
 * eine unscharfe Version des Fotos – wie im Export.
 */
@Composable
fun CropEditor(
    photo: PhotoEntity,
    imageWidth: Int,
    imageHeight: Int,
    initial: SmartCrop.Rect,
    autoCrop: suspend () -> SmartCrop.Rect,
    onDone: (SmartCrop.Rect) -> Unit,
    onCancel: () -> Unit,
    tiktok: Boolean = false,
) {
    PlatformBackHandler(onBack = onCancel)
    val context = LocalAppServices.current.ui
    val coilContext = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    val ratio = if (imageWidth > 0 && imageHeight > 0) imageWidth.toFloat() / imageHeight else 3f / 4f
    val aspect = if (tiktok) TikTokFrame.ASPECT else PostRules.ASPECT
    // Breite des Ausschnitts (normiert) ganz herausgezoomt bzw. maximal hineingezoomt.
    val coverW = minOf(1f, aspect / ratio)
    val maxW = if (tiktok) TikTokFrame.fitWidth(ratio) else coverW
    val minW = coverW * MIN_SCALE
    var crop by remember(photo.id) { mutableStateOf(fit(initial, ratio, aspect, minW, maxW)) }
    // Einmal in fester Größe laden, nicht bei jedem Zoomschritt neu.
    val request = remember(photo.id) {
        ImageRequest.Builder(coilContext).data(imageModel(context, photo)).size(DECODE_SIZE).build()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
        ) {
            val boxW = constraints.maxWidth.toFloat()
            val boxH = constraints.maxHeight.toFloat()
            val pad = with(LocalDensity.current) { 16.dp.toPx() }
            // Fester Rahmen (4:5 bzw. 9:16), mittig.
            val frameW = minOf(boxW - 2 * pad, (boxH - 2 * pad) * aspect)
            val frameH = frameW / aspect
            val frameL = (boxW - frameW) / 2f
            val frameT = (boxH - frameH) / 2f
            val current by rememberUpdatedState(crop)

            if (tiktok) {
                TikTokBackdrop(
                    photo,
                    Modifier.layout { measurable, constraints ->
                        val placeable = measurable.measure(Constraints.fixed(frameW.roundToInt(), frameH.roundToInt()))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(frameL.roundToInt(), frameT.roundToInt())
                        }
                    },
                )
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.layout { measurable, constraints ->
                    val c = crop
                    val imgW = (frameW / (c.right - c.left)).roundToInt().coerceAtLeast(1)
                    val imgH = (frameH / (c.bottom - c.top)).roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(imgW, imgH))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(
                            (frameL - c.left * imgW).roundToInt(),
                            (frameT - c.top * imgH).roundToInt(),
                        )
                    }
                },
            )
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(ratio, frameW) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val c = current
                            val w = c.right - c.left
                            val h = c.bottom - c.top
                            // Zoomen: Der Bildpunkt unter den Fingern bleibt, wo er ist.
                            val newW = (w / zoom).coerceIn(minW, maxW)
                            val newH = newW * ratio / aspect
                            val fx = (centroid.x - frameL) / frameW
                            val fy = (centroid.y - frameT) / frameH
                            var left = c.left + fx * w - fx * newW
                            var top = c.top + fy * h - fy * newH
                            // Verschieben: Das Bild folgt dem Finger, der Ausschnitt also entgegengesetzt.
                            left -= pan.x / frameW * newW
                            top -= pan.y / frameH * newH
                            crop = place(left + newW / 2f, top + newH / 2f, newW, newH)
                        }
                    },
            ) {
                val l = frameL
                val t = frameT
                val r = frameL + frameW
                val b = frameT + frameH
                val shade = Color.Black.copy(alpha = 0.65f)
                drawRect(shade, Offset.Zero, Size(size.width, t))
                drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                drawRect(shade, Offset(0f, t), Size(l, b - t))
                drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
                // Drittel-Linien
                val thin = Color.White.copy(alpha = 0.35f)
                for (k in 1..2) {
                    val x = l + (r - l) * k / 3f
                    val y = t + (b - t) * k / 3f
                    drawLine(thin, Offset(x, t), Offset(x, b), strokeWidth = 1.dp.toPx())
                    drawLine(thin, Offset(l, y), Offset(r, y), strokeWidth = 1.dp.toPx())
                }
                // 3:4-Profilraster (nur Instagram)
                if (!tiktok) {
                    val margin = (r - l) * (1f - GRID_WIDTH) / 2f
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                    val amber = Color(0xFFFFC857)
                    drawLine(amber, Offset(l + margin, t), Offset(l + margin, b), strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
                    drawLine(amber, Offset(r - margin, t), Offset(r - margin, b), strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
                }
                drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(2.dp.toPx()))
            }
        }
        Text(
            stringResource(if (tiktok) Res.string.crop_hint_tiktok else Res.string.crop_hint),
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = { scope.launch { crop = fit(autoCrop(), ratio, aspect, minW, maxW) } }) {
                Text(stringResource(Res.string.crop_auto), color = Color.White, maxLines = 1)
            }
            TextButton(onClick = { crop = place(0.5f, 0.5f, maxW, maxW * ratio / aspect) }) {
                Text(stringResource(Res.string.crop_full), color = Color.White, maxLines = 1)
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text(stringResource(Res.string.dialog_cancel), color = Color.White, maxLines = 1)
            }
            Button(onClick = { onDone(crop) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(Res.string.crop_apply), maxLines = 1)
            }
        }
    }
}

/** Beim Laden: längste Kante in Pixeln (scharf genug für 3-fachen Zoom). */
private const val DECODE_SIZE = 2400

/** Stärkster Zoom: Ausschnitt = dieser Anteil des größtmöglichen. */
private const val MIN_SCALE = 0.35f

/** Das 3:4-Profilraster zeigt von einem 4:5-Bild die mittleren 93,75 % der Breite. */
private const val GRID_WIDTH = (3f / 4f) / PostRules.ASPECT

/**
 * Rahmen mit Mittelpunkt (cx, cy) und Größe (w, h). Kleiner als das Foto:
 * ganz im Foto. Größer (nur TikTok): das Foto bleibt ganz im Rahmen.
 */
private fun place(cx: Float, cy: Float, w: Float, h: Float): SmartCrop.Rect {
    val left = (cx - w / 2f).coerceIn(minOf(0f, 1f - w), maxOf(0f, 1f - w))
    val top = (cy - h / 2f).coerceIn(minOf(0f, 1f - h), maxOf(0f, 1f - h))
    return SmartCrop.Rect(left, top, left + w, top + h)
}

/** Gespeicherten Zuschnitt auf das exakte Seitenverhältnis und erlaubte Größe bringen. */
private fun fit(r: SmartCrop.Rect, ratio: Float, aspect: Float, minW: Float, maxW: Float): SmartCrop.Rect {
    val w = (r.right - r.left).coerceIn(minW, maxW)
    return place((r.left + r.right) / 2f, (r.top + r.bottom) / 2f, w, w * ratio / aspect)
}
