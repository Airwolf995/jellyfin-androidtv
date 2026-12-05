package org.jellyfin.androidtv.integration.dream.composable

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jellyfin.androidtv.integration.dream.model.DreamContent

@Composable
fun DreamView(
	content: DreamContent,
	showClock: Boolean,
	oledProtectionEnabled: Boolean = false,
	active: Boolean = true,
) = Box(
	modifier = Modifier
		.fillMaxSize()
) {
	val protection = if (oledProtectionEnabled) rememberDreamOledProtection(active, content) else null
	val transition = updateTransition(
		targetState = protection?.presentation ?: DreamPresentation(content),
		label = "DreamContentTransition",
	)

	transition.AnimatedContent(
		contentKey = { it.content },
		transitionSpec = {
			fadeIn(tween(durationMillis = 1_000)) togetherWith fadeOut(snap(delayMillis = 1_000))
		},
	) { presentation ->
		val foreground = takeIf {
			protection != null && transition.currentState.requiresForegroundFade(transition.targetState)
		}
		when (val displayedContent = presentation.content) {
			DreamContent.Logo -> DreamContentLogo(protection, foreground)
			is DreamContent.LibraryShowcase ->
				DreamContentLibraryShowcase(displayedContent, protection, presentation.libraryPosition, foreground)
			is DreamContent.NowPlaying -> DreamContentNowPlaying(displayedContent, protection, foreground)
		}
	}

	if (!showClock) return@Box

	if (protection == null) {
		DreamHeader(protection = null)
	} else {
		// A regular motif change keeps the clock composed when its corner stays the same.
		// When it moves, both foreground fades run on the backdrop's transition timeline.
		transition.AnimatedContent(
			contentKey = { it.foregroundKey },
			transitionSpec = { (EnterTransition.None togetherWith ExitTransition.None).using(null) },
		) { presentation ->
			DreamHeader(
				protection = protection,
				fixedPosition = presentation.libraryPosition,
				nowPlaying = presentation.content is DreamContent.NowPlaying,
				foreground = this,
			)
		}
	}
}

internal fun Modifier.dreamForeground(foreground: AnimatedVisibilityScope?): Modifier = foreground?.run {
	this@dreamForeground.animateEnterExit(
		enter = fadeIn(tween(durationMillis = DREAM_OLED_FADE_MILLIS, delayMillis = DREAM_OLED_FADE_MILLIS)),
		exit = fadeOut(tween(durationMillis = DREAM_OLED_FADE_MILLIS)),
	)
} ?: this
