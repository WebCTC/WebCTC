package org.webctc.adapter.graphql.type

import com.apollographql.apollo.api.Optional
import org.webctc.common.types.PosInt2D
import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.shape.*
import org.webctc.adapter.graphql.input.PositionInput
import org.webctc.adapter.graphql.input.toPos
import org.webctc.adapter.graphql.scalar.GraphId
import kotlin.uuid.Uuid

internal class TeConDefinition(private val teCon: TeCon) {
    val uuid: GraphId get() = teCon.uuid.toString()
    val name get() = teCon.name
    val parts get() = teCon.parts.map(IShape::toGraphShape)
}

internal data class TeConPoint(val x: Int, val y: Int)
data class TeConPointInput(val x: Int, val y: Int)

enum class TeConShapeKind { RAIL_LINE, RAIL_POLY_LINE, RECT_BOX, FREE_TEXT, SIGNAL, TRAIN_NUMBER, LEVER, ROUTE }

internal data class TeConShape(
    val kind: TeConShapeKind,
    val pos: TeConPoint,
    val zIndex: Int,
    val start: TeConPoint? = null,
    val end: TeConPoint? = null,
    val points: List<TeConPoint>? = null,
    val railGroupIds: List<GraphId>? = null,
    val text: String? = null,
    val size: Int? = null,
    val color: String? = null,
    val anchor: String? = null,
    val signalPos: Position? = null,
    val rotation: Int? = null,
    val id: String? = null,
    val name: String? = null,
    val left: TeConSide? = null,
    val right: TeConSide? = null,
)

data class TeConShapeInput(
    val kind: TeConShapeKind,
    val pos: TeConPointInput,
    val zIndex: Int,
    val start: Optional<TeConPointInput?>,
    val end: Optional<TeConPointInput?>,
    val points: Optional<List<TeConPointInput>?>,
    val railGroupIds: Optional<List<GraphId>?>,
    val text: Optional<String?>,
    val size: Optional<Int?>,
    val color: Optional<String?>,
    val anchor: Optional<String?>,
    val signalPos: Optional<PositionInput?>,
    val rotation: Optional<Int?>,
    val id: Optional<String?>,
    val name: Optional<String?>,
    val left: Optional<TeConSideInput?>,
    val right: Optional<TeConSideInput?>,
)

data class TeConInput(val name: String, val parts: List<TeConShapeInput>)

internal fun TeConInput.toDomain(id: Uuid) = TeCon(id, name, parts.map(TeConShapeInput::toDomain))

private fun IShape.toGraphShape(): TeConShape {
    val point = pos.toGraphPoint()
    return when (this) {
        is RailLine -> TeConShape(TeConShapeKind.RAIL_LINE, point, zIndex,
            start = start.toGraphPoint(), end = end.toGraphPoint(), railGroupIds = railGroupList.map(Uuid::toString))
        is RailPolyLine -> TeConShape(TeConShapeKind.RAIL_POLY_LINE, point, zIndex,
            points = points.map(PosInt2D::toGraphPoint), railGroupIds = railGroupList.map(Uuid::toString))
        is RectBox -> TeConShape(TeConShapeKind.RECT_BOX, point, zIndex, start = start.toGraphPoint(), end = end.toGraphPoint())
        is FreeText -> TeConShape(TeConShapeKind.FREE_TEXT, point, zIndex, text = text, size = size, color = color, anchor = anchor)
        is Signal -> TeConShape(TeConShapeKind.SIGNAL, point, zIndex, signalPos = signalPos.toGraphPosition(), rotation = rotation)
        is TrainNumber -> TeConShape(TeConShapeKind.TRAIN_NUMBER, point, zIndex, start = start.toGraphPoint(),
            end = end.toGraphPoint(), railGroupIds = railGroupList.map(Uuid::toString), size = size, anchor = anchor)
        is TeConLever -> TeConShape(TeConShapeKind.LEVER, point, zIndex, rotation = rotation,
            id = id, name = name, left = left.toGraphSide(), right = right.toGraphSide())
        is Route -> TeConShape(TeConShapeKind.ROUTE, point, zIndex, id = id, name = name)
        else -> error("Unsupported TeCon shape")
    }
}

private fun TeConShapeInput.toDomain(): IShape {
    val point = pos.toPoint()
    fun startPoint() = requireNotNull(start.getOrNull()).toPoint()
    fun endPoint() = requireNotNull(end.getOrNull()).toPoint()
    fun railGroups() = requireNotNull(railGroupIds.getOrNull()).map(Uuid::parse).toSet()
    return when (kind) {
        TeConShapeKind.RAIL_LINE -> RailLine(point, startPoint(), endPoint(), railGroups(), zIndex)
        TeConShapeKind.RAIL_POLY_LINE -> RailPolyLine(point,
            requireNotNull(points.getOrNull()).map(TeConPointInput::toPoint), railGroups(), zIndex)
        TeConShapeKind.RECT_BOX -> RectBox(point, startPoint(), endPoint(), zIndex)
        TeConShapeKind.FREE_TEXT -> FreeText(point, requireNotNull(text.getOrNull()), requireNotNull(size.getOrNull()),
            requireNotNull(color.getOrNull()), requireNotNull(anchor.getOrNull()), zIndex)
        TeConShapeKind.SIGNAL -> Signal(point, requireNotNull(signalPos.getOrNull()).toPos(), rotation.getOrNull(), zIndex)
        TeConShapeKind.TRAIN_NUMBER -> TrainNumber(point, startPoint(), endPoint(), railGroups(),
            requireNotNull(size.getOrNull()), requireNotNull(anchor.getOrNull()), zIndex)
        TeConShapeKind.LEVER -> TeConLever(point, requireNotNull(id.getOrNull()), requireNotNull(name.getOrNull()),
            requireNotNull(rotation.getOrNull()), requireNotNull(left.getOrNull()).toDomain(), requireNotNull(right.getOrNull()).toDomain(), zIndex)
        TeConShapeKind.ROUTE -> Route(point, requireNotNull(id.getOrNull()), requireNotNull(name.getOrNull()), zIndex)
    }
}

private fun PosInt2D.toGraphPoint() = TeConPoint(x, y)
private fun TeConPointInput.toPoint() = PosInt2D(x, y)
