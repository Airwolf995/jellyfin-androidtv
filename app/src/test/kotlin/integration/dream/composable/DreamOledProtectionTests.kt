package org.jellyfin.androidtv.integration.dream.composable

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.jellyfin.androidtv.integration.dream.model.DreamContent
import org.jellyfin.androidtv.preference.UserPreferences
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class DreamOledProtectionTests : FunSpec({
	test("OLED protection is disabled by default") {
		UserPreferences.screensaverOledProtection.defaultValue shouldBe false
	}

	test("the cycle starts in the original corner and follows the requested order") {
		val protection = DreamOledProtection(DreamContent.Logo)
		val cycle = generateSequence(protection.position) { it.next() }.take(5).toList()

		cycle shouldBe listOf(
			DreamOledPosition.TOP_RIGHT,
			DreamOledPosition.BOTTOM_RIGHT,
			DreamOledPosition.BOTTOM_LEFT,
			DreamOledPosition.TOP_LEFT,
			DreamOledPosition.TOP_RIGHT,
		)
		DreamOledRegion.MUSIC_CLOCK.corner(protection.position) shouldBe DreamOledPosition.TOP_RIGHT
		DreamOledRegion.MUSIC_METADATA.corner(protection.position) shouldBe DreamOledPosition.BOTTOM_LEFT
	}

	test("a restarted screensaver uses the start corner and a fresh interval") {
		val first = DreamContent.LibraryShowcase(mockk(), mockk(), null)
		val second = DreamContent.LibraryShowcase(mockk(), mockk(), null)
		val content = mutableStateOf<DreamContent>(first)
		val clock = TestTimeSource()
		val protection = DreamOledProtection(first)
		val session = launch(start = CoroutineStart.UNDISPATCHED) { protection.trackContent(content, clock) }

		try {
			clock += 120.seconds
			Snapshot.withMutableSnapshot { content.value = second }
			protection.awaitPresentation(second).libraryPosition shouldBe DreamOledPosition.BOTTOM_RIGHT
		} finally {
			session.cancelAndJoin()
		}

		val restartedSession = launch(start = CoroutineStart.UNDISPATCHED) { protection.trackContent(content, clock) }
		try {
			protection.presentation.libraryPosition shouldBe DreamOledPosition.TOP_RIGHT
			clock += 119.seconds
			Snapshot.withMutableSnapshot { content.value = first }
			protection.awaitPresentation(first).libraryPosition shouldBe DreamOledPosition.TOP_RIGHT
		} finally {
			restartedSession.cancelAndJoin()
		}
	}

	test("library rotation requires a regular backdrop change after at least 120 seconds") {
		val clock = TestTimeSource()
		val timing = DreamOledTiming(clock)
		val first = DreamContent.LibraryShowcase(mockk(), mockk(), null)
		val second = DreamContent.LibraryShowcase(mockk(), mockk(), null)

		clock += 119_999.milliseconds
		timing.moveOnBackdropChange(first, second) shouldBe false
		clock += 1.milliseconds
		timing.moveOnBackdropChange(first, first.copy(item = mockk())) shouldBe false
		timing.moveOnBackdropChange(DreamContent.Logo, second) shouldBe false
		timing.moveOnBackdropChange(first, DreamContent.Logo) shouldBe false
		timing.startStaticContent()
		clock += 30.seconds
		timing.moveOnBackdropChange(first, second) shouldBe true
		timing.recordMove()
		timing.moveOnBackdropChange(second, first) shouldBe false
	}

	test("non-library movement can use the minimum interval without a content change") {
		val clock = TestTimeSource()
		val timing = DreamOledTiming(clock)
		timing.remainingForStaticContent() shouldBe 120.seconds
		clock += 119_999.milliseconds
		timing.remainingForStaticContent() shouldBe 1.milliseconds
		clock += 1.milliseconds
		timing.remainingForStaticContent() shouldBe Duration.ZERO
		timing.startStaticContent()
		timing.remainingForStaticContent() shouldBe 120.seconds
		clock += 120.seconds
		timing.recordMove()
		timing.remainingForStaticContent() shouldBe 120.seconds
	}

	test("an overdue library stays in place until another backdrop is actually delivered") {
		runTest {
			val first = DreamContent.LibraryShowcase(mockk(), mockk(), null)
			val next = DreamContent.LibraryShowcase(mockk(), mockk(), null)
			val content = mutableStateOf<DreamContent>(first)
			val protection = DreamOledProtection(first)
			backgroundScope.launch { protection.trackContent(content, testScheduler.timeSource) }
			runCurrent()
			advanceTimeBy(600_000)
			runCurrent()

			protection.presentation.libraryPosition shouldBe DreamOledPosition.TOP_RIGHT
			Snapshot.withMutableSnapshot { content.value = next }
			runCurrent()
			protection.presentation.content shouldBe next
			protection.presentation.libraryPosition shouldBe DreamOledPosition.BOTTOM_RIGHT
		}
	}

	test("stopping during a static fade restores opacity and a restart uses the original corner") {
		runTest {
			val content = mutableStateOf<DreamContent>(DreamContent.Logo)
			val protection = DreamOledProtection(content.value)
			val frames = BroadcastFrameClock()
			val session = backgroundScope.launch(frames) { protection.trackContent(content, testScheduler.timeSource) }
			runCurrent()
			advanceTimeBy(120_000)
			runCurrent()
			frames.sendFrame(0)
			runCurrent()
			frames.sendFrame(140_000_000)
			runCurrent()

			(protection.alpha > 0f && protection.alpha < 1f) shouldBe true
			session.cancelAndJoin()
			protection.alpha shouldBe 1f
			advanceTimeBy(240_000)
			protection.position shouldBe DreamOledPosition.TOP_RIGHT
			backgroundScope.launch(frames) { protection.trackContent(content, testScheduler.timeSource) }
			runCurrent()
			protection.position shouldBe DreamOledPosition.TOP_RIGHT
			protection.alpha shouldBe 1f
		}
	}

	test("a library backdrop arriving during a static fade keeps the current corner") {
		runTest {
			val content = mutableStateOf<DreamContent>(DreamContent.Logo)
			val protection = DreamOledProtection(content.value)
			val frames = BroadcastFrameClock()
			backgroundScope.launch(frames) { protection.trackContent(content, testScheduler.timeSource) }
			runCurrent()
			advanceTimeBy(120_000)
			runCurrent()
			frames.sendFrame(0)
			runCurrent()
			val backdrop = DreamContent.LibraryShowcase(mockk(), mockk(), null)
			content.value = backdrop
			// End the fade before the snapshot observer is notified of the new backdrop.
			frames.sendFrame(300_000_000)
			runCurrent()
			protection.position shouldBe DreamOledPosition.TOP_RIGHT
			Snapshot.sendApplyNotifications()
			runCurrent()

			protection.presentation.content shouldBe backdrop
			protection.presentation.libraryPosition shouldBe DreamOledPosition.TOP_RIGHT
			protection.alpha shouldBe 1f
		}
	}

	test("music and logo share a static interval, then the library adopts the current corner") {
		runTest {
			val first = DreamContent.LibraryShowcase(mockk(), mockk(), null)
			val music = DreamContent.NowPlaying(mockk(), mockk())
			val content = mutableStateOf<DreamContent>(first)
			val protection = DreamOledProtection(first)
			val frames = BroadcastFrameClock()
			backgroundScope.launch(frames) { protection.trackContent(content, testScheduler.timeSource) }
			runCurrent()
			advanceTimeBy(119_000)
			Snapshot.withMutableSnapshot { content.value = music }
			runCurrent()
			protection.presentation.content shouldBe music

			advanceTimeBy(60_000)
			Snapshot.withMutableSnapshot { content.value = DreamContent.Logo }
			runCurrent()
			protection.presentation.content shouldBe DreamContent.Logo
			advanceTimeBy(59_999)
			runCurrent()
			protection.alpha shouldBe 1f
			protection.position shouldBe DreamOledPosition.TOP_RIGHT

			advanceTimeBy(1)
			runCurrent()
			frames.sendFrame(0)
			runCurrent()
			frames.sendFrame(280_000_000)
			runCurrent()
			protection.position shouldBe DreamOledPosition.BOTTOM_RIGHT

			Snapshot.withMutableSnapshot { content.value = first }
			runCurrent()
			protection.presentation.libraryPosition shouldBe DreamOledPosition.BOTTOM_RIGHT
			protection.alpha shouldBe 1f
		}
	}

	test("the foreground fade is reserved for a new corner or layout") {
		val first = DreamPresentation(DreamContent.LibraryShowcase(mockk(), mockk(), null), DreamOledPosition.TOP_RIGHT)
		val next = DreamPresentation(DreamContent.LibraryShowcase(mockk(), mockk(), null), DreamOledPosition.TOP_RIGHT)
		first.requiresForegroundFade(next) shouldBe false
		first.requiresForegroundFade(next.copy(libraryPosition = DreamOledPosition.BOTTOM_RIGHT)) shouldBe true
		first.requiresForegroundFade(DreamPresentation(DreamContent.Logo)) shouldBe true
	}

	test("the music cover is measured as a square that fits short, wide regions") {
		dreamCoverConstraints(Constraints(maxWidth = 380, maxHeight = 65), 128) shouldBe Constraints.fixed(65, 65)
		dreamCoverConstraints(Constraints(maxWidth = 600, maxHeight = 220), 128) shouldBe Constraints.fixed(128, 128)
		dreamCoverConstraints(Constraints(maxWidth = 160, maxHeight = 120), 128) shouldBe Constraints.fixed(40, 40)
		dreamCoverConstraints(Constraints(maxWidth = 380, maxHeight = 0), 128) shouldBe Constraints.fixed(0, 0)
	}

	test("library clock and title use the four specified opposite corners") {
		val cornerPairs = listOf(
			DreamOledPosition.TOP_RIGHT to DreamOledPosition.BOTTOM_LEFT,
			DreamOledPosition.BOTTOM_RIGHT to DreamOledPosition.TOP_LEFT,
			DreamOledPosition.BOTTOM_LEFT to DreamOledPosition.TOP_RIGHT,
			DreamOledPosition.TOP_LEFT to DreamOledPosition.BOTTOM_RIGHT,
		)
		val positionPairs = DreamOledPosition.entries.map {
			DreamOledRegion.CLOCK.corner(it) to DreamOledRegion.LIBRARY_TITLE.corner(it)
		}
		positionPairs shouldBe cornerPairs

		for (screen in safeAreas) {
			for (position in DreamOledPosition.entries) {
				val clock = placedRect(DreamOledRegion.CLOCK, screen, IntSize(14, 12), position)
				val title = largestPlacedRect(DreamOledRegion.LIBRARY_TITLE, screen, position)
				assertCorner(clock, screen, position)
				assertCorner(title, screen, position.opposite)
				(clock.overlaps(title)) shouldBe false
			}
		}
	}

	test("long and short overlays fit within their screen regions") {
		for (screen in safeAreas + listOf(IntSize.Zero, IntSize(1, 1))) {
			for (layer in DreamOledRegion.entries) {
				for (position in DreamOledPosition.entries) {
					val bounds = layer.bounds(screen, layer.corner(position))
					val largestOverlay = IntSize(layer.maxWidth(bounds), bounds.height)
					val smallOverlay = IntSize(largestOverlay.width / 3, largestOverlay.height / 3)
					for (size in listOf(smallOverlay, largestOverlay)) {
						val overlay = placedRect(layer, screen, size, position)
						(overlay.left >= 0 && overlay.top >= 0) shouldBe true
						(overlay.right <= screen.width && overlay.bottom <= screen.height) shouldBe true
						(overlay.left >= bounds.left && overlay.top >= bounds.top) shouldBe true
						(overlay.right <= bounds.right && overlay.bottom <= bounds.bottom) shouldBe true
					}
				}
			}
		}
	}

	test("clock, lyrics and metadata never overlap, including at maximum measured size") {
		for (screen in safeAreas) {
			for (position in DreamOledPosition.entries) {
				val clock = largestPlacedRect(DreamOledRegion.MUSIC_CLOCK, screen, position)
				val lyrics = largestPlacedRect(DreamOledRegion.LYRICS, screen, position)
				val metadata = largestPlacedRect(DreamOledRegion.MUSIC_METADATA, screen, position)

				(clock.bottom <= lyrics.top && lyrics.bottom <= metadata.top) shouldBe true
				assertCorner(clock, screen, position.musicClock)
				assertCorner(metadata, screen, position.musicClock.opposite)
				(position.musicClock != position.next().musicClock) shouldBe true
			}
		}
	}

	test("start logo moves between corners opposite the clock") {
		for (screen in safeAreas) {
			for (position in DreamOledPosition.entries) {
				val clock = largestPlacedRect(DreamOledRegion.CLOCK, screen, position)
				val logo = largestPlacedRect(DreamOledRegion.LOGO, screen, position)
				assertCorner(logo, screen, position.opposite)
				(clock.overlaps(logo)) shouldBe false
			}
		}
	}
})

private suspend fun DreamOledProtection.awaitPresentation(content: DreamContent) = withTimeout(5.seconds) {
	// This JVM test has no Compose frame loop to publish the controller's snapshot changes.
	while (presentation.content != content) delay(1.milliseconds)
	presentation
}

private val safeAreas = listOf(
	IntSize(224, 186),
	IntSize(544, 306),
	IntSize(1184, 666),
	IntSize(1824, 1026),
	IntSize(3744, 2106),
)

private fun largestPlacedRect(layer: DreamOledRegion, screen: IntSize, position: DreamOledPosition): IntRect {
	val region = layer.bounds(screen, layer.corner(position))
	return placedRect(layer, screen, IntSize(layer.maxWidth(region), region.height), position)
}

private fun placedRect(layer: DreamOledRegion, screen: IntSize, size: IntSize, position: DreamOledPosition): IntRect {
	val corner = layer.corner(position)
	val offset = layer.offset(layer.bounds(screen, corner), size, corner)
	return IntRect(offset.x, offset.y, offset.x + size.width, offset.y + size.height)
}

private fun assertCorner(rect: IntRect, screen: IntSize, corner: DreamOledPosition) {
	(if (corner.left) rect.left else rect.right) shouldBe if (corner.left) 0 else screen.width
	(if (corner.top) rect.top else rect.bottom) shouldBe if (corner.top) 0 else screen.height
}
