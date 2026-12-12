package com.victordaud.nobarnodelay

import android.app.PictureInPictureParams
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import com.victordaud.nobarnodelay.ui.navigation.NobarNavHost
import com.victordaud.nobarnodelay.ui.theme.NoBarNoDelayTheme

class MainActivity : ComponentActivity() {
    /** True while the watch screen is open: only then does leaving the app enter picture-in-picture. */
    private var watching = false

    /** Where the video is on screen; the PiP animation shrinks from exactly this rectangle. */
    private var videoBounds: Rect? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val inPip = rememberIsInPictureInPicture()
            NoBarNoDelayTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    NobarNavHost(
                        onWatchingChanged = ::onWatchingChanged,
                        onVideoBoundsChanged = ::onVideoBoundsChanged,
                        isInPictureInPicture = inPip,
                        modifier = if (inPip) Modifier else Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    private fun onWatchingChanged(isWatching: Boolean) {
        watching = isWatching
        setPictureInPictureParams(pipParams())
    }

    private fun onVideoBoundsChanged(bounds: Rect) {
        if (bounds == videoBounds) return
        videoBounds = bounds
        if (watching) setPictureInPictureParams(pipParams())
    }

    /** Android 12+: the system enters PiP by itself on Home, animating from the video's bounds. */
    private fun pipParams(): PictureInPictureParams = PictureInPictureParams
        .Builder()
        .setAspectRatio(Rational(VIDEO_WIDTH, VIDEO_HEIGHT))
        .setSourceRectHint(videoBounds)
        .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(watching) }
        .build()

    /** Android 8–11: enter PiP ourselves when the user leaves with Home. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (watching && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) enterPictureInPictureMode(pipParams())
    }

    private companion object {
        const val VIDEO_WIDTH = 16
        const val VIDEO_HEIGHT = 9
    }
}

/** Compose state that follows the Activity's picture-in-picture mode. */
@Composable
private fun ComponentActivity.rememberIsInPictureInPicture(): Boolean {
    var inPip by remember { mutableStateOf(isInPictureInPictureMode) }
    // DisposableEffect: register when this enters composition, unregister when it leaves.
    DisposableEffect(this) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { inPip = it.isInPictureInPictureMode }
        addOnPictureInPictureModeChangedListener(listener)
        onDispose { removeOnPictureInPictureModeChangedListener(listener) }
    }
    return inPip
}
