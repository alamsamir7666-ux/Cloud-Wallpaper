package com.cloudimage.core.data.navigation

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * UI-audit R15: the scroll-to-top gesture's hand-off point.
 *
 * A re-tap on the bottom bar's already-selected tab means "take me back to
 * the top" — the gesture every list app has and this one lacked. The bar
 * lives in the app shell while the scrollable list lives in the screen,
 * and the shell cannot reach into a screen to scroll it; the two sides
 * need a mailbox, not a reference.
 *
 * The shape deliberately mirrors the swipe-through
 * [com.cloudimage.core.data.viewer.ViewerSession]: a @Singleton the shell
 * fires and the screens observe. Each tick is a monotonically increasing
 * number, so a screen that comes and goes (process death, tab switches)
 * simply acts on the latest tick it sees — no replay, no double scroll.
 * The app shell filters [ticks] per destination before handing a screen
 * its share, so no screen ever learns a route that is not its own, and
 * the screen decides what "top" means: the browse home scrolls its
 * active section tab's grid, the library its active page.
 */
@Singleton
class TabReselectionSignal
    @Inject
    constructor() {
        /** One tick; [value] only ever grows, so "newer than what I handled" is a comparison. */
        data class Tick(
            val route: String,
            val value: Long,
        ) {
            /** A tick for a different destination is not this screen's business. */
            fun isFor(targetRoute: String): Boolean = route == targetRoute
        }

        private var nextValue = 0L

        private val _ticks =
            MutableSharedFlow<Tick>(
                replay = 0,
                extraBufferCapacity = 1,
                onBufferOverflow = BufferOverflow.DROP_OLDEST,
            )
        private val ticksFlow: SharedFlow<Tick> = _ticks.asSharedFlow()

        /** Every tick the shell has fired; buffered ticks survive a busy collector. */
        val ticks: SharedFlow<Tick> get() = ticksFlow

        /**
         * The shell fires one tick per re-tap of the [route] it is already
         * showing. [tryEmit] always succeeds — the buffer is one tick deep
         * and drops the older one, so a double-tap lands as one scroll to
         * the latest tick rather than two — and a fire while nobody
         * collects is simply dropped, which is the correct semantics: the
         * tab can only be re-tapped while its screen is on top and
         * collecting.
         */
        @Synchronized
        fun fire(route: String): Tick {
            nextValue += 1
            val tick = Tick(route = route, nextValue)
            _ticks.tryEmit(tick)
            return tick
        }
    }
