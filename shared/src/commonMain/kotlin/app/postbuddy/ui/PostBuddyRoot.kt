package app.postbuddy.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.postbuddy.ui.platform.PlatformBackHandler
import app.postbuddy.ui.platform.keyboardBack
import androidx.navigation.navArgument
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.ui.detail.PhotoDetailScreen
import app.postbuddy.ui.events.EventScreen
import app.postbuddy.ui.events.PostScreen
import app.postbuddy.ui.editor.PostEditorScreen
import app.postbuddy.ui.rules.PostRulesScreen
import app.postbuddy.ui.gallery.GalleryScreen
import app.postbuddy.ui.home.HomeScreen
import app.postbuddy.ui.me.MeScreen
import app.postbuddy.ui.settings.SettingsScreen

private const val PHOTO_ROUTE = "photo/{photoId}"
private const val ME_ROUTE = "me"
private const val EVENT_ROUTE = "event/{eventId}"
private const val POST_ROUTE = "post/{postId}"
private const val EDITOR_ROUTE = "post/{postId}/edit?tiktok={tiktok}"
private const val RULES_ROUTE = "rules"
private fun editorRoute(id: Long, tiktok: Boolean) = "post/$id/edit?tiktok=$tiktok"
private fun photoRoute(id: Long) = "photo/$id"
private fun eventRoute(id: Long) = "event/$id"
private fun postRoute(id: Long) = "post/$id"

/** Die Hauptbereiche der App (untere Navigationsleiste). */
private enum class TopLevel(val route: String, val label: org.jetbrains.compose.resources.StringResource) {
    Home("home", Res.string.nav_home),
    Gallery("gallery", Res.string.nav_gallery),
    Settings("settings", Res.string.nav_settings),
}

@Composable
private fun TopLevel.icon(): Painter = when (this) {
    TopLevel.Home -> rememberVectorPainter(Icons.Filled.Home)
    TopLevel.Gallery -> painterResource(Res.drawable.ic_photo_library)
    TopLevel.Settings -> rememberVectorPainter(Icons.Filled.Settings)
}

@Composable
fun PostBuddyRoot() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = TopLevel.entries.any { it.route == currentRoute }
    if (keyboardBack) {
        // Unterste Zurück-Stelle (Mac: Esc/⌘[): eine Seite zurück; Dialoge und Editoren liegen darüber.
        PlatformBackHandler(enabled = backStack != null && navController.previousBackStackEntry != null) {
            navController.popBackStack()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                TopLevel.entries.forEach { item ->
                    NavigationBarItem(
                        selected = currentRoute == item.route,
                        onClick = {
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(item.icon(), contentDescription = null) },
                        label = { Text(stringResource(item.label)) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = TopLevel.Home.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(TopLevel.Home.route) {
                HomeScreen(
                    onOpenMe = { navController.navigate(ME_ROUTE) },
                    onOpenEvent = { id -> navController.navigate(eventRoute(id)) },
                )
            }
            composable(
                route = EVENT_ROUTE,
                arguments = listOf(navArgument("eventId") { type = NavType.LongType }),
            ) { entry ->
                EventScreen(
                    eventId = entry.savedStateHandle.get<Long>("eventId") ?: return@composable,
                    onBack = { navController.popBackStack(EVENT_ROUTE, inclusive = true) },
                    onOpenPost = { id -> navController.navigate(postRoute(id)) },
                )
            }
            composable(
                route = POST_ROUTE,
                arguments = listOf(navArgument("postId") { type = NavType.LongType }),
            ) { entry ->
                val postId = entry.savedStateHandle.get<Long>("postId") ?: return@composable
                PostScreen(
                    postId = postId,
                    onBack = { navController.popBackStack(POST_ROUTE, inclusive = true) },
                    onEdit = { tiktok -> navController.navigate(editorRoute(postId, tiktok)) },
                )
            }
            composable(
                route = EDITOR_ROUTE,
                arguments = listOf(
                    navArgument("postId") { type = NavType.LongType },
                    navArgument("tiktok") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                ),
            ) { entry ->
                PostEditorScreen(
                    postId = entry.savedStateHandle.get<Long>("postId") ?: return@composable,
                    onBack = { navController.popBackStack(EDITOR_ROUTE, inclusive = true) },
                    tiktok = entry.savedStateHandle.get<Boolean>("tiktok") ?: false,
                )
            }
            composable(RULES_ROUTE) { PostRulesScreen(onBack = { navController.popBackStack() }) }
            composable(TopLevel.Gallery.route) {
                GalleryScreen(onOpenPhoto = { id -> navController.navigate(photoRoute(id)) })
            }
            composable(TopLevel.Settings.route) {
                SettingsScreen(
                    onOpenMe = { navController.navigate(ME_ROUTE) },
                    onOpenRules = { navController.navigate(RULES_ROUTE) },
                )
            }
            composable(ME_ROUTE) { MeScreen(onBack = { navController.popBackStack() }) }
            composable(
                route = PHOTO_ROUTE,
                arguments = listOf(navArgument("photoId") { type = NavType.LongType }),
            ) { entry ->
                PhotoDetailScreen(
                    photoId = entry.savedStateHandle.get<Long>("photoId") ?: return@composable,
                    onBack = { navController.popBackStack() },
                    // Anderes Bild der Serie: aktuelle Detailansicht ersetzen statt stapeln.
                    onOpenPhoto = { id ->
                        navController.navigate(photoRoute(id)) { popUpTo(PHOTO_ROUTE) { inclusive = true } }
                    },
                )
            }
        }
    }
}
