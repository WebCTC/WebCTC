package org.webctc.adapter.graphql.type

import org.webctc.common.types.PosDouble

internal data class WorldPosition(val x: Double, val y: Double, val z: Double)

internal fun PosDouble.toGraphPosition() = WorldPosition(x, y, z)
