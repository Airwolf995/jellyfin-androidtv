package org.jellyfin.androidtv.integration.dream.composable

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jellyfin.androidtv.ui.composable.modifier.overscan
import org.jellyfin.androidtv.ui.shared.toolbar.ToolbarClock

@Composable
internal fun DreamHeader(
	protection: DreamOledProtection?,
	fixedPosition: DreamOledPosition? = null,
	nowPlaying: Boolean = false,
	foreground: AnimatedVisibilityScope? = null,
) {
	if (protection != null) {
		DreamOverlay(
			protection = protection,
			region = if (nowPlaying) DreamOledRegion.MUSIC_CLOCK else DreamOledRegion.CLOCK,
			fixedPosition = fixedPosition,
		) { modifier ->
			ToolbarClock(modifier.dreamForeground(foreground), autoSize = dreamOledTextAutoSize(20))
		}
		return
	}

	Box(
		modifier = Modifier
			.fillMaxWidth()
			.overscan(),
		contentAlignment = Alignment.TopEnd,
	) {
		ToolbarClock()
	}
}
