package org.webctc.adapter.graphql.type

import org.webctc.common.types.PosInt

internal data class Position(val x: Int, val y: Int, val z: Int)

internal fun PosInt.toGraphPosition() = Position(x, y, z)
