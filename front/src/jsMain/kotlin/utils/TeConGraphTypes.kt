package utils

import com.apollographql.apollo.api.Optional
import org.webctc.common.types.PosInt
import org.webctc.common.types.PosInt2D
import org.webctc.common.types.railgroup.RailGroupChain
import org.webctc.common.types.tecon.*
import org.webctc.common.types.tecon.operation.*
import org.webctc.common.types.tecon.shape.*
import org.webctc.front.graphql.fragment.TeConFields
import org.webctc.front.graphql.fragment.TeConPointFields
import org.webctc.front.graphql.fragment.TeConSideFields
import org.webctc.front.graphql.type.*
import kotlin.uuid.Uuid

internal fun TeConFields.toDomain() = TeCon(Uuid.parse(uuid), name, parts.map { it.toDomain() })
internal fun TeCon.toGraphInput() = TeConInput(name, parts.map { it.toGraphInput() })

private fun TeConFields.Part.toDomain(): IShape {
    val point = pos.teConPointFields.toPoint()
    fun startPoint() = requireNotNull(start).teConPointFields.toPoint()
    fun endPoint() = requireNotNull(end).teConPointFields.toPoint()
    fun railGroups() = requireNotNull(railGroupIds).map(Uuid::parse).toSet()
    return when (kind) {
        TeConShapeKind.RAIL_LINE -> RailLine(point, startPoint(), endPoint(), railGroups(), zIndex)
        TeConShapeKind.RAIL_POLY_LINE -> RailPolyLine(point,
            requireNotNull(points).map { it.teConPointFields.toPoint() }, railGroups(), zIndex)
        TeConShapeKind.RECT_BOX -> RectBox(point, startPoint(), endPoint(), zIndex)
        TeConShapeKind.FREE_TEXT -> FreeText(point, requireNotNull(text), requireNotNull(size),
            requireNotNull(color), requireNotNull(anchor), zIndex)
        TeConShapeKind.SIGNAL -> Signal(point, requireNotNull(signalPos).blockPosition.toPos(), rotation, zIndex)
        TeConShapeKind.TRAIN_NUMBER -> TrainNumber(point, startPoint(), endPoint(), railGroups(),
            requireNotNull(size), requireNotNull(anchor), zIndex)
        TeConShapeKind.LEVER -> TeConLever(point, requireNotNull(id), requireNotNull(name), requireNotNull(rotation),
            requireNotNull(left).teConSideFields.toDomain(), requireNotNull(right).teConSideFields.toDomain(), zIndex)
        TeConShapeKind.ROUTE -> Route(point, requireNotNull(id), requireNotNull(name), zIndex)
        TeConShapeKind.UNKNOWN__ -> error("Unknown TeCon shape")
    }
}

private fun IShape.toGraphInput(): TeConShapeInput {
    val point = pos.toInput()
    return when (this) {
        is RailLine -> TeConShapeInput(TeConShapeKind.RAIL_LINE, point, zIndex,
            start = Optional.Present(start.toInput()), end = Optional.Present(end.toInput()),
            railGroupIds = Optional.Present(railGroupList.map(Uuid::toString)))
        is RailPolyLine -> TeConShapeInput(TeConShapeKind.RAIL_POLY_LINE, point, zIndex,
            points = Optional.Present(points.map(PosInt2D::toInput)), railGroupIds = Optional.Present(railGroupList.map(Uuid::toString)))
        is RectBox -> TeConShapeInput(TeConShapeKind.RECT_BOX, point, zIndex,
            start = Optional.Present(start.toInput()), end = Optional.Present(end.toInput()))
        is FreeText -> TeConShapeInput(TeConShapeKind.FREE_TEXT, point, zIndex, text = Optional.Present(text),
            size = Optional.Present(size), color = Optional.Present(color), anchor = Optional.Present(anchor))
        is Signal -> TeConShapeInput(TeConShapeKind.SIGNAL, point, zIndex,
            signalPos = Optional.Present(signalPos.toInput()), rotation = Optional.Present(rotation))
        is TrainNumber -> TeConShapeInput(TeConShapeKind.TRAIN_NUMBER, point, zIndex, start = Optional.Present(start.toInput()),
            end = Optional.Present(end.toInput()), railGroupIds = Optional.Present(railGroupList.map(Uuid::toString)),
            size = Optional.Present(size), anchor = Optional.Present(anchor))
        is TeConLever -> TeConShapeInput(TeConShapeKind.LEVER, point, zIndex, rotation = Optional.Present(rotation),
            id = Optional.Present(id), name = Optional.Present(name), left = Optional.Present(left.toGraphInput()),
            right = Optional.Present(right.toGraphInput()))
        is Route -> TeConShapeInput(TeConShapeKind.ROUTE, point, zIndex, id = Optional.Present(id), name = Optional.Present(name))
        else -> error("Unsupported TeCon shape")
    }
}

private fun TeConSideFields.toDomain(): TeConLeverSideConfig = when (kind) {
    TeConSideKind.DISABLED -> DisabledLeverSide()
    TeConSideKind.DIRECT -> DirectLeverSide(actions.single().toDomain())
    TeConSideKind.SELECT -> SelectLeverSide(actions.map { it.toDomain() }.toSet())
    TeConSideKind.UNKNOWN__ -> error("Unknown TeCon lever side")
}

private fun TeConSideFields.Action.toDomain() = TeConAction(
    routeId, name, requireNoTrainToCancel, operations.map { it.toDomain() }.toSet(),
)

private fun TeConSideFields.Operation.toDomain(): ITeConOperation = when (kind) {
    TeConOperationKind.RESERVE -> {
        val railChain = requireNotNull(chain)
        ReserveOperation(RailGroupChain(railChain.railGroupIds.mapTo(linkedSetOf(), Uuid::parse), railChain.key), requireNotNull(key),
            requireNotNull(reservedRedStonePosSet).map { it.blockPosition.toPos() }.toSet(),
            requireNotNull(lockedRedStonePosSet).map { it.blockPosition.toPos() }.toSet())
    }
    TeConOperationKind.REDSTONE -> RedStoneOperation(requireNotNull(redStonePosSet).map { it.blockPosition.toPos() }.toSet())
    TeConOperationKind.JAVASCRIPT -> JavaScriptOperation(requireNotNull(script))
    TeConOperationKind.UNKNOWN__ -> error("Unknown TeCon operation")
}

private fun TeConLeverSideConfig.toGraphInput(): TeConSideInput = when (this) {
    is DisabledLeverSide -> TeConSideInput(TeConSideKind.DISABLED, emptyList())
    is DirectLeverSide -> TeConSideInput(TeConSideKind.DIRECT, listOf(action.toGraphInput()))
    is SelectLeverSide -> TeConSideInput(TeConSideKind.SELECT, actions.map { it.toGraphInput() })
    else -> error("Unsupported TeCon lever side")
}

private fun TeConAction.toGraphInput() = TeConActionInput(
    name = name, requireNoTrainToCancel = requireNoTrainToCancel,
    operations = operations.map { it.toGraphInput() }, routeId = Optional.Present(routeId),
)

private fun ITeConOperation.toGraphInput(): TeConOperationInput = when (this) {
    is ReserveOperation -> TeConOperationInput(TeConOperationKind.RESERVE,
        chain = Optional.Present(TeConRailChainInput(chain.chain.map(Uuid::toString), chain.key)), key = Optional.Present(key),
        reservedRedStonePosSet = Optional.Present(reservedRedStonePosSet.map(PosInt::toInput)),
        lockedRedStonePosSet = Optional.Present(lockedRedStonePosSet.map(PosInt::toInput)))
    is RedStoneOperation -> TeConOperationInput(TeConOperationKind.REDSTONE, redStonePosSet = Optional.Present(redStonePosSet.map(PosInt::toInput)))
    is JavaScriptOperation -> TeConOperationInput(TeConOperationKind.JAVASCRIPT, script = Optional.Present(script))
    else -> error("Unsupported TeCon operation")
}

internal fun TeConOperateRequest.toGraphInput() = TeConOperateInput(
    leverId = leverId,
    side = when (side) {
        TeConLeverSide.L -> TeConRuntimeSide.L
        TeConLeverSide.R -> TeConRuntimeSide.R
    },
    routeId = Optional.Present(routeId),
    actionType = when (actionType) {
        TeConOperateActionType.REQUEST -> TeConActionKind.REQUEST
        TeConOperateActionType.RETURN -> TeConActionKind.RETURN
    },
)

private fun TeConPointFields.toPoint() = PosInt2D(x, y)
private fun PosInt2D.toInput() = TeConPointInput(x, y)
