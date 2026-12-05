package org.jellyfin.androidtv.integration.dream.composable

import android.widget.ImageView
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.integration.dream.model.DreamContent
import org.jellyfin.androidtv.ui.base.SeekbarDefaults
import org.jellyfin.androidtv.ui.base.Text
import org.jellyfin.androidtv.ui.composable.AsyncImage
import org.jellyfin.androidtv.ui.composable.LyricsDtoBox
import org.jellyfin.androidtv.ui.composable.blurHashPainter
import org.jellyfin.androidtv.ui.composable.modifier.fadingEdges
import org.jellyfin.androidtv.ui.composable.modifier.overscan
import org.jellyfin.androidtv.ui.composable.rememberPlayerPositionInfo
import org.jellyfin.androidtv.ui.player.base.PlayerSeekbar
import org.jellyfin.androidtv.util.apiclient.albumPrimaryImage
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.apiclient.parentImages
import org.jellyfin.playback.core.PlaybackManager
import org.jellyfin.playback.core.model.PlayState
import org.jellyfin.playback.jellyfin.lyrics.lyrics
import org.jellyfin.playback.jellyfin.lyrics.lyricsFlow
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.ImageType
import org.koin.compose.koinInject
import kotlin.math.roundToInt

@Composable
internal fun DreamContentNowPlaying(
	content: DreamContent.NowPlaying,
	protection: DreamOledProtection?,
	foreground: AnimatedVisibilityScope?,
) = Box(
	modifier = Modifier.fillMaxSize(),
) {
	val api = koinInject<ApiClient>()
	val playbackManager = koinInject<PlaybackManager>()
	val lyrics = content.entry.run { lyricsFlow.collectAsState(lyrics) }.value

	val primaryImage = content.item.itemImages[ImageType.PRIMARY]
		?: content.item.albumPrimaryImage
		?: content.item.parentImages[ImageType.PRIMARY]

	// Background
	if (primaryImage?.blurHash != null) {
		Image(
			painter = blurHashPainter(primaryImage.blurHash, IntSize(32, 32)),
			contentDescription = null,
			alignment = Alignment.Center,
			contentScale = ContentScale.Crop,
			modifier = Modifier.fillMaxSize(),
		)

		DreamContentVignette()
	}

	// Lyrics overlay (on top of background)
	if (lyrics != null) {
		DreamOverlay(
			protection = protection,
			region = DreamOledRegion.LYRICS,
		) { modifier ->
			val playState by remember { playbackManager.state.playState }.collectAsState()
			val positionInfo by rememberPlayerPositionInfo(playbackManager)

			LyricsDtoBox(
				lyricDto = lyrics,
				currentTimestamp = positionInfo.active,
				duration = positionInfo.duration,
				paused = playState != PlayState.PLAYING,
				fontSize = 22.sp,
				color = Color.White,
				modifier = modifier
					.fillMaxSize()
					.dreamForeground(foreground)
					.fadingEdges(vertical = if (protection == null) 250.dp else 32.dp)
					.padding(horizontal = if (protection == null) 50.dp else 0.dp),
			)
		}
	}

	// Metadata overlay (includes title / progress)
	DreamOverlay(
		protection = protection,
		region = DreamOledRegion.MUSIC_METADATA,
		modifier = if (protection == null) Modifier.align(Alignment.BottomStart).overscan() else Modifier,
	) { modifier ->
		Row(
			verticalAlignment = Alignment.Bottom,
			horizontalArrangement = Arrangement.spacedBy(20.dp),
			modifier = modifier.dreamForeground(foreground),
		) {
			if (primaryImage != null) {
				AsyncImage(
					url = primaryImage.getUrl(api),
					blurHash = primaryImage.blurHash,
					scaleType = ImageView.ScaleType.CENTER_CROP,
					modifier = if (protection == null) {
						Modifier.size(128.dp).clip(RoundedCornerShape(5.dp))
					} else {
						Modifier.layout { measurable, constraints ->
							val coverConstraints = dreamCoverConstraints(constraints, 128.dp.roundToPx())
							val cover = measurable.measure(coverConstraints)
							layout(cover.width, cover.height) { cover.placeRelative(0, 0) }
						}.clip(RoundedCornerShape(5.dp))
					},
				)
			}

			Column(
				modifier = Modifier
					.padding(bottom = 10.dp)
			) {
				Text(
					text = content.item.name.orEmpty(),
					modifier = if (protection == null) Modifier else Modifier.weight(2f, fill = false),
					style = TextStyle(
						color = Color.White,
						fontSize = 26.sp,
					),
					overflow = if (protection == null) TextOverflow.Clip else TextOverflow.Ellipsis,
					autoSize = protection?.let { dreamOledTextAutoSize(26) },
				)

				Text(
					text = content.item.run {
						val artistNames = artists.orEmpty()
						val albumArtistNames = albumArtists?.mapNotNull { it.name }.orEmpty()

						when {
							artistNames.isNotEmpty() -> artistNames
							albumArtistNames.isNotEmpty() -> albumArtistNames
							else -> listOfNotNull(albumArtist)
						}.joinToString(", ")
					},
					modifier = if (protection == null) Modifier else Modifier.weight(1f, fill = false),
					style = TextStyle(
						color = Color(0.8f, 0.8f, 0.8f),
						fontSize = 18.sp,
					),
					overflow = if (protection == null) TextOverflow.Clip else TextOverflow.Ellipsis,
					autoSize = protection?.let { dreamOledTextAutoSize(18) },
				)

				Spacer(modifier = Modifier.height(10.dp))

				PlayerSeekbar(
					playbackManager = playbackManager,
					colors = SeekbarDefaults.colors(
						backgroundColor = Color.White.copy(alpha = 0.2f),
						progressColor = Color.White,
						bufferColor = Color.Transparent,
					),
					modifier = Modifier
						.fillMaxWidth()
						.height(4.dp)
				)
			}
		}
	}
}

internal fun dreamCoverConstraints(available: Constraints, maximumSize: Int): Constraints {
	val size = minOf((available.maxWidth * 0.25f).roundToInt(), available.maxHeight, maximumSize)
	return Constraints.fixed(size, size)
}
