package app.postbuddy.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import app.postbuddy.ui.common.LocalAppServices
import androidx.compose.ui.unit.Constraints
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.posts.PostRules
import app.postbuddy.posts.SmartCrop
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlin.math.roundToInt

/** Zeigt ein Post-Bild genau so zugeschnitten, wie es exportiert wird. */
@Composable
fun CroppedPhoto(item: PostPhotoWithPhoto, modifier: Modifier = Modifier, contentDescription: String? = null) =
    CroppedPhoto(
        item.photo,
        SmartCrop.Rect(item.cropLeft, item.cropTop, item.cropRight, item.cropBottom),
        modifier,
        contentDescription,
    )

/**
 * Ein Ausschnitt eines Fotos (Standard 4:5): Das ganze Bild wird so groß gezeichnet,
 * dass der Ausschnitt genau die Box füllt, und entsprechend verschoben.
 */
@Composable
fun CroppedPhoto(
    photo: PhotoEntity,
    crop: SmartCrop.Rect,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    aspect: Float = PostRules.ASPECT,
    background: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val context = LocalAppServices.current.ui
    val coilContext = LocalPlatformContext.current
    val cw = (crop.right - crop.left).coerceAtLeast(0.01f)
    val ch = (crop.bottom - crop.top).coerceAtLeast(0.01f)
    Box(
        modifier
            .aspectRatio(aspect)
            .clipToBounds()
            .background(background),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(coilContext).data(imageModel(context, photo)).crossfade(true).build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.layout { measurable, constraints ->
                val boxW = constraints.maxWidth
                val boxH = constraints.maxHeight
                val w = (boxW / cw).roundToInt().coerceAtLeast(1)
                val h = (boxH / ch).roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(boxW, boxH) {
                    placeable.place(-(crop.left * w).roundToInt(), -(crop.top * h).roundToInt())
                }
            },
        )
    }
}
