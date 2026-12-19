package org.webctc.graphql.type

import org.webctc.graphql.scalar.GraphLong

internal data class PositionSelectionEntry(val key: Position, val seq: GraphLong, val value: GraphLong?)

internal data class PositionSelectionBatch(val epoch: String, val snapshot: Boolean, val entries: List<PositionSelectionEntry>)
