package app.postbuddy.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import app.postbuddy.ui.common.LocalAppServices
import androidx.compose.ui.unit.dp
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.posts.SmartCrop
import app.postbuddy.posts.TikTokFrame
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade

/** Abdunkeln des unscharfen Rands (wie im Export). */
const val TIKTOK_BACKDROP_ALPHA = 0.27f

/** Ein Bild der TikTok-Version (9:16), so wie es exportiert wird. */
@Composable
fun TikTokPhoto(photo: PhotoEntity, frame: SmartCrop.Rect?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .aspectRatio(TikTokFrame.ASPECT)
            .clipToBounds()
            .background(Color.Black),
    ) {
        if (frame == null) return@Box
        if (TikTokFrame.needsBackdrop(frame)) TikTokBackdrop(photo, Modifier.fillMaxSize())
        CroppedPhoto(photo, frame, Modifier.fillMaxSize(), aspect = TikTokFrame.ASPECT, background = Color.Transparent)
    }
}

/** Abgedunkelte, unscharfe Version des Fotos als Rand. */
@Composable
fun TikTokBackdrop(photo: PhotoEntity, modifier: Modifier = Modifier) {
    val context = LocalAppServices.current.ui
    val coilContext = LocalPlatformContext.current
    val request = remember(photo.id) {
        ImageRequest.Builder(coilContext).data(imageModel(context, photo)).size(BACKDROP_DECODE).crossfade(true).build()
    }
    Box(modifier) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(28.dp),
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = TIKTOK_BACKDROP_ALPHA)))
    }
}

private const val BACKDROP_DECODE = 400
