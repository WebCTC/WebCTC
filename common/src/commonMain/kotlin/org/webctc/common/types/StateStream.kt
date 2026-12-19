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
    private var entries = emptyMap<K, StateEntry<K, V>>()

    fun subscription() = StateSubscription(keys, epoch, entries.values.map { StateCursor(it.key, it.seq) })

    fun valuesByKey(): Map<K, V> = buildMap {
        this@AppliedStates.entries.forEach { (key, entry) -> entry.value?.let { put(key, it) } }
    }

    fun apply(batch: StateBatch<K, V>) {
        val next = if (batch.snapshot) {
            val snapshot = batch.entries.associateBy { it.key }
            require(snapshot.size == batch.entries.size && (keys == null || snapshot.keys == keys))
            snapshot
        } else {
            require(batch.epoch == epoch)
            val updated = entries.toMutableMap()
            for (entry in batch.entries) {
                require(keys == null || entry.key in keys)
                val previous = updated[entry.key]?.seq ?: 0
                if (entry.seq <= previous) continue
                require(entry.seq == previous + 1)
                updated[entry.key] = entry
            }
            updated
        }
        entries = next
        epoch = batch.epoch
    }
}
