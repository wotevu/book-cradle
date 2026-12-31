package io.github.wotevu.bookcradle.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** Runs slow work beside the screen and delivers the result on it. */
object Work {
    private val scope = CoroutineScope(SupervisorJob() + beside)

    /** Tests replace these two to run everything at once. */
    var start: (suspend () -> Unit) -> Unit = { work -> scope.launch { work() } }
    var toScreen: (() -> Unit) -> Unit = { what -> scope.launch(Dispatchers.Main) { what() } }

    fun <T> run(work: suspend () -> T, fail: (Exception) -> Unit = {}, done: (T) -> Unit = {}) =
        start {
            try {
                val r = work()
                toScreen { done(r) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toScreen { fail(e) }
            }
        }

    /**
     * Ends what is running or waits. For tests: a window that was closed still saves its place a
     * little later, and the next test would begin there.
     */
    internal suspend fun end() =
        scope.coroutineContext.job.children.toList().forEach { it.cancelAndJoin() }

    /** Something to be done on the screen after a while, unless it is cancelled before. */
    class Later internal constructor(private val job: Job) {
        fun cancel() = job.cancel()
    }

    fun later(ms: Long, what: () -> Unit) =
        Later(
            scope.launch(Dispatchers.Main) {
                delay(ms)
                what()
            }
        )
}
