package org.jellyfin.androidtv.integration.dream

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class DreamServiceLifecycleTests : FunSpec({
	test("destruction permits the platform to deliver its last stop before clearing the store") {
		val owner = TestDreamOwner()
		val store = ViewModelStore()
		val model = TestDreamViewModel()
		store.put("test", model)
		owner.lifecycle.currentState = Lifecycle.State.STARTED

		owner.lifecycle.destroyDream(store) {
			// DreamService.onDestroy() dispatches onDreamingStopped() when still attached.
			owner.lifecycle.currentState = Lifecycle.State.CREATED
			model.cleared shouldBe false
		}

		owner.lifecycle.currentState shouldBe Lifecycle.State.DESTROYED
		model.cleared shouldBe true
	}

	test("duplicate callbacks and rapid restarts cannot revive a destroyed dream") {
		val owner = TestDreamOwner()
		owner.lifecycle.currentState = Lifecycle.State.CREATED
		repeat(3) {
			owner.lifecycle.setDreaming(true)
			owner.lifecycle.setDreaming(true)
			owner.lifecycle.currentState shouldBe Lifecycle.State.STARTED
			owner.lifecycle.setDreaming(false)
			owner.lifecycle.setDreaming(false)
			owner.lifecycle.currentState shouldBe Lifecycle.State.CREATED
		}

		owner.lifecycle.destroyDream(ViewModelStore()) {}
		owner.lifecycle.setDreaming(false)
		owner.lifecycle.setDreaming(true)
		owner.lifecycle.currentState shouldBe Lifecycle.State.DESTROYED
	}
})

private class TestDreamOwner : LifecycleOwner {
	override val lifecycle = LifecycleRegistry.createUnsafe(this)
}

private class TestDreamViewModel : ViewModel() {
	var cleared = false
		private set

	override fun onCleared() {
		cleared = true
	}
}
