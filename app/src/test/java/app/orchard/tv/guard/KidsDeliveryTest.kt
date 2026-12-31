package app.orchard.tv.guard

import org.junit.Assert.*
import org.junit.Test

class KidsDeliveryTest {
    @Test fun unavailableReminderRetriesAtNextCheckAndStopsAfterPosting() {
        val delivery = KidsDelivery()
        var called = 0
        for (now in listOf(0L, 1_000L, 10_000L, 20_000L)) {
            delivery.attempt(now, KidsDelivery.Access(0, false), { error("unexpected launch") }) {
                if (++called == 1) "reminder_unavailable" else "notification_posted"
            }
        }
        assertEquals(2, called)
    }

    private val missing = KidsDelivery.Access(0, false)
    private val guard = KidsDelivery.Access(1, true)

    @Test fun deadlineRequestsHomeImmediatelyAndStopsAfterResume() {
        val route = KidsDelivery()
        var launches = 0
        route.attempt(900, guard, { launches++; "activity_requested" }, { error("too early for reminder") })
        assertEquals(1, launches)
        assertEquals("activity_requested", route.state)
        route.attempt(1_000, guard, { error("must wait for onResume") }, { error("duplicate reminder") })
        route.home()
        assertEquals("on_home", route.state)
    }

    @Test fun blockedRouteRemindsOnceAndRetriesOnceWhenTheGuardConnects() {
        val route = KidsDelivery()
        var notices = 0
        var launches = 0
        fun run(at: Long, access: KidsDelivery.Access) = route.attempt(at, access,
            { assertTrue(access.canLaunch); launches++; "activity_requested" }, { notices++; "toast_requested" })
        run(0, missing)
        run(2_000, missing)
        run(20_000, missing)
        assertEquals(1, notices)
        run(20_001, guard)
        run(22_001, guard)
        run(100_000, guard)
        assertEquals(2, launches)
        assertEquals(1, notices)
        run(100_001, guard.copy(binding = 2))
        assertEquals(3, launches)
    }

    @Test fun failedReturnPromptsTheViewerAndTheNextDeadlineStartsFresh() {
        val route = KidsDelivery()
        var notices = 0
        fun fail(at: Long) = route.attempt(at, guard, { "activity_denied" }, { notices++; "notification_posted" })
        fail(1)
        assertEquals("activity_denied/notification_posted", route.state)
        route.suspended()
        assertEquals("screen_off", route.state)
        fail(60_000)
        assertEquals(1, notices)
        route.clear()
        fail(120_000)
        assertEquals(2, notices)
    }

    @Test fun countsThePreviousForegroundIntervalWithoutChargingUnknownProcessSleep() {
        assertEquals(2_000L, watchedSinceLastTick(true, 2_000L, 20_000L))
        assertEquals(0L, watchedSinceLastTick(false, 2_000L, 20_000L))
        assertEquals(0L, watchedSinceLastTick(true, 90_000L, 20_000L))
    }
}
