package org.jellyfin.androidtv.integration.dream.composable

import android.content.SharedPreferences
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.ClockBehavior
import org.jellyfin.preference.store.SharedPreferenceStore

class DreamDisplayPreferencesTests : FunSpec({
	test("existing installations show the clock by default") {
		val display = DreamDisplayPreferences(preferenceStore(mockSharedPreferences()))
		display.showClock shouldBe true
		display.oledProtectionEnabled shouldBe false
	}

	for (showClock in listOf(true, false)) {
		for (oledProtection in listOf(true, false)) {
			test("clock $showClock and OLED protection $oledProtection are stored independently") {
				val sharedPreferences = mockSharedPreferences()
				val store = preferenceStore(sharedPreferences)
				store[UserPreferences.screensaverShowClock] = showClock
				store[UserPreferences.screensaverOledProtection] = oledProtection

				val display = DreamDisplayPreferences(preferenceStore(sharedPreferences))
				display.showClock shouldBe showClock
				display.oledProtectionEnabled shouldBe oledProtection
			}
		}
	}

	test("enabling the screensaver clock preserves the global clock rules") {
		val store = preferenceStore(mockSharedPreferences())
		store[UserPreferences.screensaverShowClock] = true
		store[UserPreferences.screensaverOledProtection] = true

		for (behavior in ClockBehavior.entries) {
			store[UserPreferences.clockBehavior] = behavior

			val display = DreamDisplayPreferences(store)
			display.showClock shouldBe (behavior == ClockBehavior.ALWAYS || behavior == ClockBehavior.IN_MENUS)
			display.oledProtectionEnabled shouldBe true
		}
	}
})

private fun preferenceStore(sharedPreferences: SharedPreferences) = object : SharedPreferenceStore(sharedPreferences) {}

private fun mockSharedPreferences(): SharedPreferences {
	val values = mutableMapOf<String, Any>()
	val editor = mockk<SharedPreferences.Editor>()
	every { editor.putBoolean(any(), any()) } answers {
		values[firstArg()] = secondArg<Boolean>()
		editor
	}
	every { editor.putString(any(), any()) } answers {
		values[firstArg()] = secondArg<String>()
		editor
	}
	justRun { editor.apply() }

	return mockk {
		every { edit() } returns editor
		every { getBoolean(any(), any()) } answers { values[firstArg()] as? Boolean ?: secondArg() }
		every { getString(any(), any()) } answers { values[firstArg()] as? String ?: secondArg() }
	}
}
