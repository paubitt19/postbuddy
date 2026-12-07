package app.postbuddy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.CompositionLocalProvider
import app.postbuddy.ui.PostBuddyRoot
import app.postbuddy.ui.common.LocalAppServices
import app.postbuddy.ui.theme.PostBuddyTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Helle Symbole auf dunklem Hintergrund, unabhängig vom System-Theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val services = (application as PostBuddyApp).container
        setContent {
            CompositionLocalProvider(LocalAppServices provides services) {
                PostBuddyTheme { PostBuddyRoot() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Bei jedem Öffnen kurz nach neuen Fotos sehen (sehr günstig, nur Metadaten).
        val coordinator = (application as PostBuddyApp).container.eventCoordinator
        lifecycleScope.launch { coordinator.onAppForeground() }
    }
}
