package app.postbuddy.desktop

import androidx.compose.foundation.background
import coil3.compose.setSingletonImageLoaderFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.Window
import app.postbuddy.ui.platform.DesktopBack
import androidx.compose.ui.window.application
import app.postbuddy.ui.PostBuddyRoot
import app.postbuddy.ui.common.LocalAppServices
import app.postbuddy.ui.theme.PostBuddyTheme

/** Breiteste Darstellung der (fürs Hochformat gebauten) Screens. */
private val MAX_CONTENT_WIDTH = 760.dp

fun main(args: Array<String>) {
    // Die App startet sich selbst ein zweites Mal als Rechenprozess für ONNX Runtime.
    if (OrtProcess.SERVER_ARG in args) return OrtProcess.serve()
    DesktopPlatformUi.applyStoredLanguage()
    val services = DesktopServices(appVersion = System.getProperty("postbuddy.version") ?: "dev")
    application {
        // Die Screens sind fürs Hochformat gebaut; das Fenster startet so (oder wie zuletzt verlassen).
        val windowState = remember { WindowMemory.initial() }
        Window(
            onCloseRequest = {
                WindowMemory.save(windowState)
                exitApplication()
            },
            title = "PostBuddy",
            state = windowState,
            // Esc oder ⌘[ = zurück (erst nachdem Dialoge die Taste nicht selbst genutzt haben).
            onKeyEvent = { e ->
                e.type == KeyEventType.KeyDown &&
                    (e.key == Key.Escape || (e.isMetaPressed && e.key == Key.LeftBracket)) &&
                    DesktopBack.dispatch()
            },
        ) {
            LaunchedEffect(Unit) { window.minimumSize = java.awt.Dimension(WindowMemory.MIN_W, WindowMemory.MIN_H) }
            setSingletonImageLoaderFactory { context -> desktopImageLoader(context, services.previews) }
            LaunchedEffect(Unit) { services.eventCoordinator.onAppForeground() }
            CompositionLocalProvider(LocalAppServices provides services) {
                PostBuddyTheme {
                    // Im großen Fenster / Vollbild: Inhalt mittig in angenehmer Breite statt über die
                    // ganze Bildschirmbreite gezogen; der Rand hat die Hintergrundfarbe der App.
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        Box(Modifier.align(Alignment.TopCenter).widthIn(max = MAX_CONTENT_WIDTH).fillMaxHeight()) {
                            PostBuddyRoot()
                        }
                        Messages(services.ui, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
                    }
                }
            }
        }
    }
}

/** Kurzmeldungen (auf Android: Toast). */
@androidx.compose.runtime.Composable
private fun Messages(ui: DesktopPlatformUi, modifier: Modifier) {
    val host = remember { SnackbarHostState() }
    val message by ui.messages.collectAsState()
    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        host.showSnackbar(m)
        ui.messageShown()
    }
    SnackbarHost(host, modifier)
}
