package org.webctc.domain

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flow
import org.webctc.common.types.StateBatch
import org.webctc.common.types.StateEntry
import org.webctc.common.types.StateSubscription
import java.util.UUID
import kotlin.collections.ArrayDeque

internal class StateStream<K, V : Any>(private val historyCapacity: Int = 4096) {
    private var epoch = UUID.randomUUID().toString()
    // Retain per-key cursors for the epoch, including tombstones for keys that can reappear.
    private val latest = mutableMapOf<K, StateEntry<K, V>>()
    private val history = ArrayDeque<StateEntry<K, V>>()
    private val seededKeys = mutableSetOf<K>()
    private var activeKeys = emptySet<K>()
    private val subscribers = mutableSetOf<Channel<Unit>>()

    @Synchronized
    fun reset(values: Map<K, V>) {
        val oldSubscribers = subscribers.toList()
        subscribers.clear()
        epoch = UUID.randomUUID().toString()
        history.clear()
        latest.clear()
        seededKeys.clear()
        seededKeys.addAll(values.keys)
        values.forEach { (key, value) -> latest[key] = StateEntry(key, 0, value) }
        activeKeys = values.keys.toSet()
        oldSubscribers.forEach {
            // Drop the queued wake and finish normally so the transport can signal completion.
            it.tryReceive()
            it.close()
        }
    }

    @Synchronized
    fun publish(values: Map<K, V>) {
        var changed = false
        fun record(key: K, value: V?) {
            val previous = latest[key]
            if (previous?.value == value) return
            val entry = StateEntry(key, (previous?.seq ?: 0) + 1, value)
            latest[key] = entry
            history.addLast(entry)
            if (history.size > historyCapacity) history.removeFirst()
            changed = true
        }

        values.forEach { (key, value) -> record(key, value) }
        activeKeys.filterNot(values::containsKey).forEach { record(it, null) }
        activeKeys = values.keys.toSet()
        if (changed) subscribers.forEach { it.trySend(Unit) }
    }

    @Synchronized
    fun subscribe(request: StateSubscription<K>): Pair<Channel<Unit>, StateBatch<K, V>?> {
        // Capture the initial batch and register for live updates within the same boundary.
        val wake = Channel<Unit>(Channel.CONFLATED)
        val batch = read(request.keys, request.epoch, request.cursors.associate { it.key to it.seq })
        subscribers.add(wake)
        return wake to batch
    }

    @Synchronized
    fun unsubscribe(wake: Channel<Unit>) {
        subscribers.remove(wake)
        wake.cancel()
    }

    @Synchronized
    fun read(keys: Set<K>?, previousEpoch: String?, cursors: Map<K, Long>): StateBatch<K, V>? {
        val current = keys?.map { latest[it] ?: StateEntry<K, V>(it, 0, null) } ?: latest.values.toList()
        fun snapshot() = StateBatch(epoch, true, current)

        if (previousEpoch != epoch) return snapshot()
        if (!hasValidBaseline(current, cursors, requiresExplicitCursors = keys != null)) return snapshot()

        val pending = current.filter { it.seq != (cursors[it.key] ?: 0) }
        if (pending.isEmpty()) return null

        val replay = continuousReplay(keys, cursors, pending) ?: return snapshot()
        return StateBatch(epoch, false, replay)
    }

    private fun hasValidBaseline(
        current: List<StateEntry<K, V>>,
        cursors: Map<K, Long>,
        requiresExplicitCursors: Boolean,
    ): Boolean = current.all { entry ->
        val seq = cursors[entry.key]
        // Explicit subscriptions and keys seeded at seq 0 require a cursor.
        val hasBaseline = seq != null || (!requiresExplicitCursors && entry.key !in seededKeys)
        hasBaseline && (seq ?: 0) in 0..entry.seq
    }

    private fun continuousReplay(
        keys: Set<K>?,
        cursors: Map<K, Long>,
        pending: List<StateEntry<K, V>>,
    ): List<StateEntry<K, V>>? {
        val keysAwaitingFirstEntry = pending.mapTo(mutableSetOf()) { it.key }
        val replay = mutableListOf<StateEntry<K, V>>()
        for (entry in history) {
            if (keys != null && entry.key !in keys) continue
            val seq = cursors[entry.key] ?: 0
            if (entry.seq <= seq) continue

            // Retained history is a suffix, so only the first entry of each key can have a gap.
            if (keysAwaitingFirstEntry.remove(entry.key) && entry.seq != seq + 1) return null
            replay.add(entry)
        }
        return replay.takeIf { keysAwaitingFirstEntry.isEmpty() }
    }
}

internal fun <K, V : Any> stateBatches(
    stream: StateStream<K, V>,
    request: StateSubscription<K>,
) = flow {
    val (wake, initial) = stream.subscribe(request)
    try {
        var epoch = request.epoch
        val cursors = request.cursors.associate { it.key to it.seq }.toMutableMap()
        suspend fun write(batch: StateBatch<K, V>) {
            emit(batch)
            if (batch.snapshot) cursors.clear()
            batch.entries.forEach { cursors[it.key] = it.seq }
            epoch = batch.epoch
        }
        initial?.let { write(it) }
        for (notification in wake) {
            stream.read(request.keys, epoch, cursors)?.let { write(it) }
        }
    } finally {
        stream.unsubscribe(wake)
    }
}
