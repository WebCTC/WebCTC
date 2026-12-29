package org.webctc.adapter.minecraft

import kotlinx.coroutines.CoroutineDispatcher
import org.koin.core.annotation.Singleton
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext

@Singleton(binds = [CoroutineDispatcher::class])
internal class ServerTickDispatcher : CoroutineDispatcher() {
    private val pending = ConcurrentLinkedQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        pending.add(block)
    }

    fun runPending() {
        repeat(pending.size) { pending.poll()?.run() }
    }
}
