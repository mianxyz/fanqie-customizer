package io.github.mianxyz.fanqiecustomizer

import io.github.libxposed.api.XposedModule
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicLong

object AsyncLog {
    class Dispatcher(capacity: Int) {
        private val queue = ArrayBlockingQueue<Runnable>(capacity)

        @JvmField
        val dropped = AtomicLong()

        @JvmField
        val worker: Thread = Thread({
            while (!Thread.currentThread().isInterrupted) {
                try {
                    val task = queue.take()
                    try {
                        task.run()
                    } catch (_: Throwable) {
                    }
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        }, "Pulp-async-log").apply {
            isDaemon = true
            start()
        }

        fun offer(task: Runnable?): Boolean {
            if (task == null) return false
            val accepted = queue.offer(task)
            if (!accepted) dropped.incrementAndGet()
            return accepted
        }

        fun pending(): Int = queue.size
    }

    private val dispatcher = Dispatcher(256)

    @JvmStatic
    fun log(module: XposedModule?, priority: Int, tag: String?, message: String?) {
        if (module == null || message.isNullOrEmpty()) return
        val resolvedTag = tag ?: "FanqieCustomizer"
        dispatcher.offer { module.log(priority, resolvedTag, message) }
    }

    @JvmStatic
    fun dropped(): Long = dispatcher.dropped.get()
}
