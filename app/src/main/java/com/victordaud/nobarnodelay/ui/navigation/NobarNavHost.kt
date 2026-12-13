package com.victordaud.nobarnodelay.ui.navigation

import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.victordaud.nobarnodelay.ui.home.HomeRoute
import com.victordaud.nobarnodelay.ui.watch.WatchRoute
import com.victordaud.shared.player.DrmConfig
import com.victordaud.shared.player.StreamSource
import com.victordaud.shared.watch.WatchParams
import kotlinx.serialization.Serializable

/*
 * Type-safe navigation: each destination is a @Serializable class, and its constructor arguments
 * are the destination's arguments. No string routes like "watch/{roomId}" to get wrong.
 */
@Serializable
object HomeDestination

@Serializable
data class WatchDestination(
    val serverUrl: String,
    val roomId: String,
    val name: String,
    val streamUrl: String,
    val drmLicenseUrl: String? = null
) {
    fun toParams() = WatchParams(serverUrl, roomId, name, StreamSource(streamUrl, drmLicenseUrl?.let(::DrmConfig)))

    companion object {
        fun from(params: WatchParams) = WatchDestination(
            params.serverUrl,
            params.roomId,
            params.name,
            params.stream.url,
            params.stream.drm?.licenseUrl
        )
    }
}

@Composable
fun NobarNavHost(
    onWatchingChanged: (Boolean) -> Unit,
    onVideoBoundsChanged: (Rect) -> Unit,
    isInPictureInPicture: Boolean,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    NavHost(navController, startDestination = HomeDestination, modifier = modifier) {
        composable<HomeDestination> {
            HomeRoute(onJoin = { params -> navController.navigate(WatchDestination.from(params)) })
        }
        composable<WatchDestination> { entry ->
            WatchRoute(
                params = entry.toRoute<WatchDestination>().toParams(),
                isInPictureInPicture = isInPictureInPicture,
                onWatchingChanged = onWatchingChanged,
                onVideoBoundsChanged = onVideoBoundsChanged,
                onLeave = { navController.popBackStack() }
            )
        }
    }
}
