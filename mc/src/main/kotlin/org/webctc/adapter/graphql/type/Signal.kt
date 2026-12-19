package org.webctc.adapter.graphql.type

import org.webctc.common.types.signal.SignalData
import org.webctc.adapter.graphql.scalar.GraphLong

internal class SignalState(private val data: SignalData) {
    val pos get() = data.pos.toGraphPosition()
    val rotation get() = data.rotation.toDouble()
    val signalLevel get() = data.signalLevel
    val blockDirection get() = data.blockDirection
    val modelName get() = data.modelName
}

internal data class SignalStateEntry(val key: Position, val seq: GraphLong, val value: SignalState?)

internal data class SignalStateBatch(val epoch: String, val snapshot: Boolean, val entries: List<SignalStateEntry>)
