package org.webctc.adapter.graphql.type

import com.apollographql.apollo.api.Optional
import org.webctc.common.types.railgroup.RailGroupChain
import org.webctc.common.types.tecon.*
import org.webctc.common.types.tecon.operation.*
import org.webctc.common.types.tecon.shape.*
import org.webctc.adapter.graphql.input.PositionInput
import org.webctc.adapter.graphql.input.toPos
import org.webctc.adapter.graphql.scalar.GraphId
import kotlin.uuid.Uuid

enum class TeConSideKind { DISABLED, DIRECT, SELECT }
enum class TeConActionKind { REQUEST, RETURN }
enum class TeConOperationKind { RESERVE, REDSTONE, JAVASCRIPT }

internal data class TeConSide(val kind: TeConSideKind, val actions: List<TeConActionDefinition>)
data class TeConSideInput(val kind: TeConSideKind, val actions: List<TeConActionInput>)

internal class TeConActionDefinition(private val action: TeConAction) {
    val routeId get() = action.routeId
    val name get() = action.name
    val requireNoTrainToCancel get() = action.requireNoTrainToCancel
    val operations get() = action.operations.map(ITeConOperation::toGraphOperation)
}

data class TeConActionInput(
    val routeId: Optional<String?>,
    val name: String,
    val requireNoTrainToCancel: Boolean,
    val operations: List<TeConOperationInput>,
)

internal data class TeConOperation(
    val kind: TeConOperationKind,
    val chain: TeConRailChain? = null,
    val key: String? = null,
    val reservedRedStonePosSet: List<Position>? = null,
    val lockedRedStonePosSet: List<Position>? = null,
    val redStonePosSet: List<Position>? = null,
    val script: String? = null,
)

data class TeConOperationInput(
    val kind: TeConOperationKind,
    val chain: Optional<TeConRailChainInput?>,
    val key: Optional<String?>,
    val reservedRedStonePosSet: Optional<List<PositionInput>?>,
    val lockedRedStonePosSet: Optional<List<PositionInput>?>,
    val redStonePosSet: Optional<List<PositionInput>?>,
    val script: Optional<String?>,
)

internal data class TeConRailChain(val railGroupIds: List<GraphId>, val key: String)
data class TeConRailChainInput(val railGroupIds: List<GraphId>, val key: String)

internal fun TeConLeverSideConfig.toGraphSide() = when (this) {
    is DisabledLeverSide -> TeConSide(TeConSideKind.DISABLED, emptyList())
    is DirectLeverSide -> TeConSide(TeConSideKind.DIRECT, listOf(TeConActionDefinition(action)))
    is SelectLeverSide -> TeConSide(TeConSideKind.SELECT, actions.map(::TeConActionDefinition))
    else -> error("Unsupported TeCon lever side")
}

internal fun TeConSideInput.toDomain(): TeConLeverSideConfig = when (kind) {
    TeConSideKind.DISABLED -> DisabledLeverSide()
    TeConSideKind.DIRECT -> DirectLeverSide(actions.single().toDomain())
    TeConSideKind.SELECT -> SelectLeverSide(actions.map(TeConActionInput::toDomain).toSet())
}

private fun TeConActionInput.toDomain() = TeConAction(
    routeId.getOrNull(), name, requireNoTrainToCancel, operations.map(TeConOperationInput::toDomain).toSet(),
)

private fun ITeConOperation.toGraphOperation(): TeConOperation = when (this) {
    is ReserveOperation -> TeConOperation(TeConOperationKind.RESERVE,
        TeConRailChain(chain.chain.map(Uuid::toString), chain.key), key,
        reservedRedStonePosSet.map { it.toGraphPosition() }, lockedRedStonePosSet.map { it.toGraphPosition() })
    is RedStoneOperation -> TeConOperation(TeConOperationKind.REDSTONE, redStonePosSet = redStonePosSet.map { it.toGraphPosition() })
    is JavaScriptOperation -> TeConOperation(TeConOperationKind.JAVASCRIPT, script = script)
    else -> error("Unsupported TeCon operation")
}

private fun TeConOperationInput.toDomain(): ITeConOperation = when (kind) {
    TeConOperationKind.RESERVE -> {
        val railChain = requireNotNull(chain.getOrNull())
        ReserveOperation(
            RailGroupChain(railChain.railGroupIds.mapTo(linkedSetOf(), Uuid::parse), railChain.key),
            requireNotNull(key.getOrNull()),
            requireNotNull(reservedRedStonePosSet.getOrNull()).map(PositionInput::toPos).toSet(),
            requireNotNull(lockedRedStonePosSet.getOrNull()).map(PositionInput::toPos).toSet(),
        )
    }
    TeConOperationKind.REDSTONE -> RedStoneOperation(requireNotNull(redStonePosSet.getOrNull()).map(PositionInput::toPos).toSet())
    TeConOperationKind.JAVASCRIPT -> JavaScriptOperation(requireNotNull(script.getOrNull()))
}

data class TeConOperateInput(
    val leverId: String,
    val side: TeConRuntimeSide,
    val routeId: Optional<String?>,
    val actionType: TeConActionKind,
)

internal class TeConOperateResult(private val response: TeConOperateResponse) {
    val ok get() = response.ok
    val message get() = response.message
    val leverStates get() = response.runtimeState.leverStates.map { it.toGraphLever() }
}

internal fun TeConOperateInput.toDomain() = TeConOperateRequest(
    leverId,
    when (side) {
        TeConRuntimeSide.L -> TeConLeverSide.L
        TeConRuntimeSide.R -> TeConLeverSide.R
    },
    routeId.getOrNull(),
    when (actionType) {
        TeConActionKind.REQUEST -> TeConOperateActionType.REQUEST
        TeConActionKind.RETURN -> TeConOperateActionType.RETURN
    },
)
