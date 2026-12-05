package org.jellyfin.androidtv.integration.dream.composable

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.jellyfin.androidtv.integration.dream.model.DreamContent
import org.jellyfin.androidtv.ui.composable.modifier.overscan
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal enum class DreamOledPosition(val top: Boolean, val left: Boolean) {
	TOP_RIGHT(true, false),
	BOTTOM_RIGHT(false, false),
	BOTTOM_LEFT(false, true),
	TOP_LEFT(true, true);

	fun next() = entries[(ordinal + 1) % entries.size]

	val opposite get() = entries[(ordinal + 2) % entries.size]
	val musicClock get() = if (ordinal % 2 == 0) TOP_RIGHT else TOP_LEFT
}

internal enum class DreamOledRegion {
	CLOCK, MUSIC_CLOCK, LOGO, LYRICS, LIBRARY_TITLE, MUSIC_METADATA;

	fun corner(position: DreamOledPosition) = when (this) {
		CLOCK, LYRICS -> position
		MUSIC_CLOCK -> position.musicClock
		LOGO, LIBRARY_TITLE -> position.opposite
		MUSIC_METADATA -> position.musicClock.opposite
	}

	fun bounds(screen: IntSize, corner: DreamOledPosition): IntRect {
		// The screen size excludes overscan. Reserve disjoint bands for music and lyrics.
		val clockHeight = screen.height / 5
		val metadataHeight = screen.height * 35 / 100
		if (this == LYRICS) {
			return IntRect(0, clockHeight, screen.width, screen.height - metadataHeight)
		}

		val height = if (this == CLOCK || this == MUSIC_CLOCK) clockHeight else metadataHeight
		val top = if (corner.top) 0 else screen.height - height
		return IntRect(0, top, screen.width, top + height)
	}

	fun maxWidth(region: IntRect) = if (this == LYRICS) region.width else region.width * 7 / 10

	fun offset(region: IntRect, size: IntSize, corner: DreamOledPosition): IntOffset {
		val freeWidth = region.width - size.width
		val freeHeight = region.height - size.height
		if (this == LYRICS) {
			return IntOffset(region.left + freeWidth / 2, region.top + freeHeight / 2)
		}

		val x = if (corner.left) region.left else region.left + freeWidth
		val y = if (corner.top) region.top else region.top + freeHeight
		return IntOffset(x, y)
	}
}

internal const val DREAM_OLED_FADE_MILLIS = 280

internal class DreamOledTiming(private val clock: TimeSource = TimeSource.Monotonic) {
	private var lastMove = clock.markNow()
	private var staticStart = lastMove

	private fun remainingSince(mark: TimeMark) = (120.seconds - mark.elapsedNow()).coerceAtLeast(Duration.ZERO)

	fun remainingForStaticContent() = maxOf(remainingSince(lastMove), remainingSince(staticStart))

	fun moveOnBackdropChange(previous: DreamContent, next: DreamContent) =
		previous is DreamContent.LibraryShowcase && next is DreamContent.LibraryShowcase &&
			previous.backdrop !== next.backdrop && remainingSince(lastMove) == Duration.ZERO

	fun recordMove() {
		lastMove = clock.markNow()
	}

	fun startStaticContent() {
		staticStart = clock.markNow()
	}
}

internal data class DreamPresentation(
	val content: DreamContent,
	val libraryPosition: DreamOledPosition? = null,
) {
	val foregroundKey get(): Any = libraryPosition ?: (content is DreamContent.NowPlaying)

	fun requiresForegroundFade(next: DreamPresentation) = foregroundKey != next.foregroundKey
}

@Stable
internal class DreamOledProtection(initialContent: DreamContent) {
	private val startPosition = DreamOledPosition.entries.first()
	var position by mutableStateOf(startPosition)
		private set
	var alpha by mutableFloatStateOf(1f)
		private set
	var presentation by mutableStateOf(presentationFor(initialContent))
		private set

	private fun presentationFor(content: DreamContent) =
		DreamPresentation(content, if (content is DreamContent.LibraryShowcase) position else null)

	suspend fun trackContent(content: State<DreamContent>, clock: TimeSource = TimeSource.Monotonic) {
		position = startPosition
		presentation = presentationFor(content.value)
		val timing = DreamOledTiming(clock)
		snapshotFlow { content.value }.collectLatest { next ->
			val previous = presentation.content
			if (timing.moveOnBackdropChange(previous, next)) {
				position = position.next()
				timing.recordMove()
			} else if (previous is DreamContent.LibraryShowcase && next !is DreamContent.LibraryShowcase) {
				timing.startStaticContent()
			}
			// Snapshot the library corner together with the backdrop. Outgoing and incoming
			// overlays can then fade at their own corners as part of the same transition.
			presentation = presentationFor(next)
			if (next !is DreamContent.LibraryShowcase) {
				try {
					while (true) {
						delay(timing.remainingForStaticContent())
						if (content.value is DreamContent.LibraryShowcase) break
						animate(1f, 0f, animationSpec = tween(DREAM_OLED_FADE_MILLIS)) { value, _ -> alpha = value }
						if (content.value is DreamContent.LibraryShowcase) break
						position = position.next()
						timing.recordMove()
						animate(0f, 1f, animationSpec = tween(DREAM_OLED_FADE_MILLIS)) { value, _ -> alpha = value }
					}
				} finally {
					alpha = 1f
				}
			}
		}
	}
}

@Composable
internal fun rememberDreamOledProtection(active: Boolean, content: DreamContent): DreamOledProtection {
	val currentContent = rememberUpdatedState(content)
	val protection = remember { DreamOledProtection(content) }
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	if (active) {
		LaunchedEffect(lifecycle, protection) {
			lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
				protection.trackContent(currentContent)
			}
		}
	}
	return protection
}

internal fun dreamOledTextAutoSize(maxFontSize: Int) = TextAutoSize.StepBased(
	minFontSize = 10.sp,
	maxFontSize = maxFontSize.sp,
	stepSize = 1.sp,
)

@Composable
internal fun DreamOverlay(
	protection: DreamOledProtection?,
	region: DreamOledRegion,
	modifier: Modifier = Modifier,
	fixedPosition: DreamOledPosition? = null,
	content: @Composable (Modifier) -> Unit,
) {
	if (protection == null) {
		content(modifier)
		return
	}
	Layout(
		modifier = modifier.fillMaxSize().overscan(),
		content = { Box { content(Modifier) } },
	) { measurables, constraints ->
		val screen = IntSize(constraints.maxWidth, constraints.maxHeight)
		val moves = region != DreamOledRegion.LYRICS
		val position = fixedPosition ?: if (moves) protection.position else DreamOledPosition.TOP_LEFT
		val corner = region.corner(position)
		val bounds = region.bounds(screen, corner)
		val overlay = measurables.single().measure(
			Constraints(
				maxWidth = region.maxWidth(bounds),
				maxHeight = bounds.height,
			)
		)

		layout(screen.width, screen.height) {
			val size = IntSize(overlay.width, overlay.height)
			overlay.placeWithLayer(region.offset(bounds, size, corner)) {
				alpha = if (moves && fixedPosition == null) protection.alpha else 1f
				clip = true
			}
		}
	}
}
