package app.postbuddy.ui.platform

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

@Composable
actual fun rememberFolderPicker(onPicked: (String) -> Unit): () -> Unit {
    val callback = rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) callback.value(uri.toString())
    }
    return { launcher.launch(null) }
}

@Composable
actual fun rememberOpenDocument(mimeTypes: List<String>, persistAccess: Boolean, onPicked: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val callback = rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            if (persistAccess) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            callback.value(uri.toString())
        }
    }
    return { launcher.launch(mimeTypes.toTypedArray()) }
}

@Composable
actual fun rememberCreateDocument(mimeType: String, onPicked: (String) -> Unit): (String) -> Unit {
    val callback = rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri: Uri? ->
        if (uri != null) callback.value(uri.toString())
    }
    return { name -> launcher.launch(name) }
}

@Composable
actual fun rememberNotificationPermission(onDone: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val callback = rememberUpdatedState(onDone)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { callback.value() }
    return {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) callback.value() else launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

/** Android: Zurück übernimmt die Systemgeste; keine Tastatur-Zurück-Stelle nötig. */
actual val keyboardBack: Boolean = false
