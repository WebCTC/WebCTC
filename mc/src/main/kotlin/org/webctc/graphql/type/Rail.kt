package org.webctc.graphql.type

import org.webctc.graphql.scalar.GraphJson
import org.webctc.graphql.scalar.GraphLong

internal data class RailState(val pos: Position, val isTrainOnRail: Boolean, val railMaps: List<GraphJson>, val turning: Boolean)

internal data class RailStateEntry(val key: Position, val seq: GraphLong, val value: RailState?)

internal data class RailStateBatch(val epoch: String, val snapshot: Boolean, val entries: List<RailStateEntry>)
