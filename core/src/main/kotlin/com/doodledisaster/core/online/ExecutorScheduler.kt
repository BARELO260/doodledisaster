package com.doodledisaster.core.online

import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Scheduler real (JVM y Android) con un único hilo demonio. */
class ExecutorScheduler : Scheduler {
    private val ex = ScheduledThreadPoolExecutor(1) { r -> Thread(r, "doodle-scheduler").apply { isDaemon = true } }
        .apply { removeOnCancelPolicy = true }

    override fun schedule(delayMs: Long, task: () -> Unit): Cancellable {
        val f = ex.schedule({ try { task() } catch (_: Throwable) { } }, delayMs, TimeUnit.MILLISECONDS)
        return object : Cancellable { override fun cancel() { f.cancel(false) } }
    }

    fun shutdown() = ex.shutdownNow()
}
