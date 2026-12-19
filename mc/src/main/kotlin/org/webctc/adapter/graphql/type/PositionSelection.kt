package org.webctc.adapter.graphql.type

import org.webctc.adapter.graphql.scalar.GraphLong

internal data class PositionSelectionEntry(val key: Position, val seq: GraphLong, val value: GraphLong?)

internal data class PositionSelectionBatch(val epoch: String, val snapshot: Boolean, val entries: List<PositionSelectionEntry>)
