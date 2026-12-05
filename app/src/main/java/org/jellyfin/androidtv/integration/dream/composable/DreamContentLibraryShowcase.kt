package org.jellyfin.androidtv.integration.dream.composable

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.integration.dream.model.DreamContent
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.ZoomBox
import org.jellyfin.androidtv.ui.composable.modifier.overscan

@Composable
internal fun DreamContentLibraryShowcase(
	content: DreamContent.LibraryShowcase,
	protection: DreamOledProtection?,
	position: DreamOledPosition?,
	foreground: AnimatedVisibilityScope?,
) = Box(
	modifier = Modifier.fillMaxSize(),
) {
	ZoomBox(
		initialValue = 1f,
		targetValue = 1.1f,
		delayMillis = 1_000,
		durationMillis = 30_000,
	) {
		Image(
			bitmap = content.backdrop.asImageBitmap(),
			contentDescription = null,
			alignment = Alignment.Center,
			contentScale = ContentScale.Crop,
			modifier = Modifier.fillMaxSize()
		)

		// Image vignette
		DreamContentVignette()
	}

	// Overlay
	DreamOverlay(
		protection = protection,
		region = DreamOledRegion.LIBRARY_TITLE,
		modifier = if (protection == null) Modifier.align(Alignment.BottomStart).overscan() else Modifier,
		fixedPosition = position,
	) { modifier ->
		Row(modifier = modifier.dreamForeground(foreground)) {
			if (content.logo != null) {
				BoxWithConstraints {
					Image(
						bitmap = content.logo.asImageBitmap(),
						contentDescription = content.item.name,
						modifier = Modifier
							.sizeIn(
								maxWidth = maxWidth * if (protection == null) 0.35f else 0.5f,
								maxHeight = 75.dp
							)
					)
				}
			} else {
				Text(
					text = content.item.name.orEmpty(),
					style = TextStyle(
						color = Color.White,
						fontSize = 32.sp
					),
					overflow = if (protection == null) TextOverflow.Clip else TextOverflow.Ellipsis,
					autoSize = protection?.let { dreamOledTextAutoSize(32) },
				)
			}
		}
	}
}
