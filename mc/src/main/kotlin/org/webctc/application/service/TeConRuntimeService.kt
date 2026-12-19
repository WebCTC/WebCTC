package org.webctc.application.service

import org.koin.core.annotation.Singleton
import org.webctc.application.port.EditorActor
import org.webctc.application.port.RedstoneOutput
import org.webctc.common.types.tecon.*
import org.webctc.common.types.tecon.operation.ITeConOperation
import org.webctc.common.types.tecon.operation.JavaScriptOperation
import org.webctc.common.types.tecon.operation.RedStoneOperation
import org.webctc.common.types.tecon.operation.ReserveOperation
import org.webctc.common.types.tecon.shape.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

@Singleton
internal class TeConRuntimeService(
    private val railGroups: RailGroupRuntimeService,
    private val redstone: RedstoneOutput,
) {
    private data class ActiveTeConAction(
        val leverId: String,
        val side: TeConLeverSide,
        val routeId: String?,
        val actionName: String,
    )

    private val activeActionMap = ConcurrentHashMap<Uuid, ConcurrentHashMap<String, ActiveTeConAction>>()

    fun getRuntimeState(teCon: TeCon): TeConRuntimeState {
        val leverStates = activeActionMap[teCon.uuid]
            ?.values
            ?.map { active ->
                active.toRuntimeState(teCon.findLever(active.leverId)?.findAction(active.side, active.routeId))
            }
            ?.sortedBy { it.leverId }
            ?: emptyList()
        return TeConRuntimeState(leverStates)
    }

    fun operate(teCon: TeCon, request: TeConOperateRequest, @Suppress("UNUSED_PARAMETER") actor: EditorActor?): TeConOperateResponse {
        val lever = teCon.findLever(request.leverId)
            ?: return TeConOperateResponse(false, "Lever not found", getRuntimeState(teCon))
        val sideConfig = lever.getSideConfig(request.side)
        val activeMap = activeActionMap.getOrPut(teCon.uuid) { ConcurrentHashMap() }
        val activeAction = activeMap[lever.id]

        return when (request.actionType) {
            TeConOperateActionType.REQUEST -> handleRequest(teCon, lever, sideConfig, request, activeAction)
            TeConOperateActionType.RETURN -> handleReturn(teCon, lever, request, activeAction)
        }
    }

    fun tick(findTeCon: (Uuid) -> TeCon?): Map<Uuid, TeConRuntimeState> {
        val runtimeStates = mutableMapOf<Uuid, TeConRuntimeState>()
        activeActionMap.entries.removeIf { (teConUuid, leverMap) ->
            val teCon = findTeCon(teConUuid)
            if (teCon == null) {
                leverMap.values.forEach { deactivateRedStone(it, findTeCon(teConUuid)) }
                true
            } else {
                val leverStates = mutableListOf<TeConLeverRuntimeState>()
                leverMap.entries.removeIf { (_, active) ->
                    val action = teCon.findLever(active.leverId)?.findAction(active.side, active.routeId)
                    if (action == null || !isActionStillActive(teCon, active, action)) {
                        deactivateRedStone(active, teCon)
                        true
                    } else {
                        updateActiveReserveRedStone(teCon, active, action)
                        leverStates.add(active.toRuntimeState(action))
                        false
                    }
                }
                if (leverStates.isNotEmpty()) runtimeStates[teConUuid] = TeConRuntimeState(leverStates.sortedBy { it.leverId })
                leverMap.isEmpty()
            }
        }
        return runtimeStates
    }

    private fun ActiveTeConAction.toRuntimeState(action: TeConAction?) =
        TeConLeverRuntimeState(leverId, side, routeId, actionName, action?.let(::canCancel) ?: false)

    private fun handleRequest(
        teCon: TeCon,
        lever: TeConLever,
        sideConfig: TeConLeverSideConfig,
        request: TeConOperateRequest,
        activeAction: ActiveTeConAction?,
    ): TeConOperateResponse {
        if (activeAction != null) {
            return TeConOperateResponse(false, "Lever already active", getRuntimeState(teCon))
        }

        val action = when (sideConfig) {
            is DirectLeverSide -> sideConfig.action.takeIf { request.routeId == null }
            is SelectLeverSide -> sideConfig.actions.find { it.routeId == request.routeId }
            is DisabledLeverSide -> null
            else -> null
        } ?: return TeConOperateResponse(false, "Action not found", getRuntimeState(teCon))

        val performed = mutableListOf<ITeConOperation>()

        try {
            action.operations.forEach { operation ->
                if (!executeOperation(teCon, lever, request.side, action, operation)) {
                    rollback(teCon, lever, request.side, action, performed)
                    return TeConOperateResponse(false, "Operation failed", getRuntimeState(teCon))
                }
                performed += operation
            }
        } catch (_: Throwable) {
            rollback(teCon, lever, request.side, action, performed)
            return TeConOperateResponse(false, "Operation failed", getRuntimeState(teCon))
        }

        activeActionMap.getOrPut(teCon.uuid) { ConcurrentHashMap() }[lever.id] = ActiveTeConAction(
            leverId = lever.id,
            side = request.side,
            routeId = action.routeId,
            actionName = action.name,
        )
        return TeConOperateResponse(true, "OK", getRuntimeState(teCon))
    }

    private fun handleReturn(
        teCon: TeCon,
        lever: TeConLever,
        request: TeConOperateRequest,
        activeAction: ActiveTeConAction?,
    ): TeConOperateResponse {
        if (activeAction == null || activeAction.side != request.side) {
            return TeConOperateResponse(false, "Active side not found", getRuntimeState(teCon))
        }

        val action = lever.findAction(activeAction.side, activeAction.routeId)
            ?: return TeConOperateResponse(false, "Action not found", getRuntimeState(teCon))

        if (!canCancel(action)) {
            return TeConOperateResponse(false, "Action is locked", getRuntimeState(teCon))
        }

        try {
            action.operations.reversed().forEach { operation ->
                executeReverseOperation(teCon, lever, activeAction.side, action, operation)
            }
        } catch (_: Throwable) {
            return TeConOperateResponse(false, "Return failed", getRuntimeState(teCon))
        }

        activeActionMap[teCon.uuid]?.remove(lever.id)
        if (activeActionMap[teCon.uuid]?.isEmpty() == true) {
            activeActionMap.remove(teCon.uuid)
        }
        return TeConOperateResponse(true, "OK", getRuntimeState(teCon))
    }

    private fun rollback(
        teCon: TeCon,
        lever: TeConLever,
        side: TeConLeverSide,
        action: TeConAction,
        performed: List<ITeConOperation>,
    ) {
        performed.asReversed().forEach {
            runCatching {
                executeReverseOperation(teCon, lever, side, action, it)
            }
        }
    }

    private fun executeOperation(
        teCon: TeCon,
        lever: TeConLever,
        side: TeConLeverSide,
        action: TeConAction,
        operation: ITeConOperation,
    ): Boolean {
        return when (operation) {
            is ReserveOperation -> {
                val uuids = operation.chain.chain.toTypedArray()
                val key = operation.resolveKey(teCon, lever, side, action)
                railGroups.reserve(uuids, key).also {
                    updateReserveRedStone(operation, key)
                }
            }

            is RedStoneOperation -> {
                redstone.set(operation.redStonePosSet, true)
                true
            }

            // Stored script operations remain inert during TeCon operation.
            is JavaScriptOperation -> true

            else -> false
        }
    }

    private fun executeReverseOperation(
        teCon: TeCon,
        lever: TeConLever,
        side: TeConLeverSide,
        action: TeConAction,
        operation: ITeConOperation,
    ) {
        when (operation) {
            is ReserveOperation -> {
                railGroups.release(
                    operation.chain.chain.toTypedArray(),
                    operation.resolveKey(teCon, lever, side, action)
                )
                clearReserveRedStone(operation)
            }

            is RedStoneOperation -> redstone.set(operation.redStonePosSet, false)
            else -> Unit
        }
    }

    private fun updateReserveRedStone(operation: ReserveOperation, key: String) {
        val uuids = operation.chain.chain.toTypedArray()
        val hasRailGroups = uuids.isNotEmpty()
        redstone.set(operation.reservedRedStonePosSet, hasRailGroups && railGroups.isReserved(uuids, key))
        redstone.set(operation.lockedRedStonePosSet, hasRailGroups && railGroups.isLocked(uuids, key))
    }

    private fun clearReserveRedStone(operation: ReserveOperation) {
        redstone.set(operation.reservedRedStonePosSet, false)
        redstone.set(operation.lockedRedStonePosSet, false)
    }

    private fun canCancel(action: TeConAction): Boolean {
        if (!action.requireNoTrainToCancel) {
            return true
        }
        val reserveOperations = action.operations.filterIsInstance<ReserveOperation>()
        return reserveOperations.all { reserve ->
            reserve.chain.chain.all { !railGroups.isOccupied(it) }
        }
    }

    private fun isActionStillActive(teCon: TeCon, active: ActiveTeConAction, action: TeConAction): Boolean {
        val lever = teCon.findLever(active.leverId) ?: return false
        val reserveOperations = action.operations.filterIsInstance<ReserveOperation>()
        if (reserveOperations.isEmpty()) {
            return true
        }
        return reserveOperations.all { reserve ->
            val uuids = reserve.chain.chain.toTypedArray()
            val key = reserve.resolveKey(teCon, lever, active.side, action)
            railGroups.isLocked(uuids, key) || railGroups.isReserved(uuids, key)
        }
    }

    private fun deactivateRedStone(active: ActiveTeConAction, teCon: TeCon?) {
        val action = teCon?.findLever(active.leverId)?.findAction(active.side, active.routeId) ?: return
        action.operations.filterIsInstance<ReserveOperation>().forEach(::clearReserveRedStone)
        action.operations.filterIsInstance<RedStoneOperation>().forEach { redstone.set(it.redStonePosSet, false) }
    }

    private fun updateActiveReserveRedStone(teCon: TeCon, active: ActiveTeConAction, action: TeConAction) {
        val lever = teCon.findLever(active.leverId) ?: return
        action.operations.filterIsInstance<ReserveOperation>().forEach {
            updateReserveRedStone(it, it.resolveKey(teCon, lever, active.side, action))
        }
    }
}

private fun TeCon.findLever(leverId: String): TeConLever? {
    return parts.filterIsInstance<TeConLever>().find { it.id == leverId }
}

private fun TeCon.operationKey(leverId: String, side: TeConLeverSide, routeId: String?): String {
    return listOf(uuid.toString(), leverId, side.name, routeId.orEmpty()).joinToString(":")
}

private fun ReserveOperation.resolveKey(
    teCon: TeCon,
    lever: TeConLever,
    side: TeConLeverSide,
    action: TeConAction,
): String {
    return key.ifBlank { teCon.operationKey(lever.id, side, action.routeId) }
}

private fun TeConLever.getSideConfig(side: TeConLeverSide): TeConLeverSideConfig {
    return if (side == TeConLeverSide.L) left else right
}

private fun TeConLever.findAction(side: TeConLeverSide, routeId: String?): TeConAction? {
    return when (val config = getSideConfig(side)) {
        is DirectLeverSide -> config.action.takeIf { routeId == null }
        is SelectLeverSide -> config.actions.find { it.routeId == routeId }
        is DisabledLeverSide -> null
        else -> null
    }
}
