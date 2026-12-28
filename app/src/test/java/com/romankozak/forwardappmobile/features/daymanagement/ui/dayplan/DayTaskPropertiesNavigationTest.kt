package com.romankozak.forwardappmobile.features.daymanagement.ui.dayplan

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.core.navigation.NavTarget
import org.junit.Test

class DayTaskPropertiesNavigationTest {
    @Test fun `opens exact task screen before consuming old sheet selection`() {
        val calls = mutableListOf<Any>()
        openDayTaskProperties("task/id:? ü", calls::add, { calls.add("clear") })
        assertThat(calls).containsExactly(NavTarget.EditTask("task/id:? ü"), "clear").inOrder()
    }

    @Test fun `all future selection reaches the editor route while direct entry stays local`() {
        val calls = mutableListOf<NavTarget>()
        openDayTaskProperties("task", calls::add, {}, EditingMode.ALL_INSTANCES)
        val router = com.romankozak.forwardappmobile.core.navigation.NavTargetRouter
        assertThat(router.routeOf(calls.single())).isEqualTo("edit_task_screen/task?editFuture=true")
        assertThat(router.routeOf(NavTarget.EditTask("task"))).isEqualTo("edit_task_screen/task")
    }

    @Test fun `navigation failure does not discard selection`() {
        var cleared = false
        val result = runCatching { openDayTaskProperties("task", { error("Navigation unavailable") }, { cleared = true }) }
        assertThat(result.isFailure).isTrue()
        assertThat(cleared).isFalse()
    }
}
