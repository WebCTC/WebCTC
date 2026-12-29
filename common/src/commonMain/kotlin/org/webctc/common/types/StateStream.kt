package org.webctc.common.types

import kotlinx.serialization.Serializable

@Serializable
data class StateSubscription<K>(
    val keys: Set<K>? = null,
    val epoch: String? = null,
    val cursors: List<StateCursor<K>> = emptyList(),
)

@Serializable
data class StateCursor<K>(val key: K, val seq: Long)

@Serializable
data class StateEntry<K, V>(val key: K, val seq: Long, val value: V?)

@Serializable
data class StateBatch<K, V>(val epoch: String, val snapshot: Boolean, val entries: List<StateEntry<K, V>>)

class AppliedStates<K, V : Any>(private val keys: Set<K>?) {
    var epoch: String? = null
        private set
    private var entries = mutableMapOf<K, StateEntry<K, V>>()

    fun subscription() = StateSubscription(keys, epoch, entries.values.map { StateCursor(it.key, it.seq) })

    fun valuesByKey(): Map<K, V> = buildMap {
        this@AppliedStates.entries.forEach { (key, entry) -> entry.value?.let { put(key, it) } }
    }

    /** Returns the entries accepted by this batch, after validating the entire batch. */
    fun apply(batch: StateBatch<K, V>): Collection<StateEntry<K, V>> {
        if (batch.snapshot) {
            val snapshot = batch.entries.associateByTo(mutableMapOf()) { it.key }
            require(snapshot.size == batch.entries.size && (keys == null || snapshot.keys == keys))
            entries = snapshot
            epoch = batch.epoch
            return batch.entries
        }

        require(batch.epoch == epoch)
        val updates = mutableMapOf<K, StateEntry<K, V>>()
        for (entry in batch.entries) {
            require(keys == null || entry.key in keys)
            val previous = (updates[entry.key] ?: entries[entry.key])?.seq ?: 0
            if (entry.seq <= previous) continue
            require(entry.seq == previous + 1)
            updates[entry.key] = entry
        }
        entries.putAll(updates)
        return updates.values
    }
}
