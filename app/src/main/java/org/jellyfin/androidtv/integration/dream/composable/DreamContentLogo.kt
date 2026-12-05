package org.jellyfin.androidtv.integration.dream.composable

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.jellyfin.androidtv.R

@Composable
internal fun DreamContentLogo(
	protection: DreamOledProtection?,
	foreground: AnimatedVisibilityScope?,
) = Box(
	modifier = Modifier
		.fillMaxSize()
		.background(Color.Black),
) {
	DreamOverlay(
		protection = protection,
		region = DreamOledRegion.LOGO,
		modifier = if (protection == null) Modifier.align(Alignment.Center).width(400.dp).fillMaxHeight() else Modifier,
	) { modifier ->
		Image(
			painter = painterResource(R.drawable.app_logo),
			contentDescription = stringResource(R.string.app_name),
			modifier = if (protection == null) modifier else {
				modifier.sizeIn(maxWidth = 400.dp).dreamForeground(foreground)
			},
		)
	}
}
