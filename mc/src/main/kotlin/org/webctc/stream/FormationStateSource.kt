package org.webctc.stream

import jp.ngt.rtm.entity.train.util.Formation
import jp.ngt.rtm.entity.train.util.TrainState.TrainStateType
import net.minecraft.entity.player.EntityPlayer
import org.webctc.WebCTCCore
import org.webctc.common.types.PosDouble
import org.webctc.common.types.trains.ControlCarState
import org.webctc.common.types.trains.FormationState
import org.webctc.router.api.getControlCar
import org.webctc.router.api.getServerFormationManager

internal fun resetFormationStates() {
    formationStateStream.reset(readFormationStates().orEmpty())
}

internal fun updateFormationStates() {
    readFormationStates()?.let(formationStateStream::publish)
}

private fun readFormationStates(): Map<Long, FormationState>? {
    return try {
        getServerFormationManager().formations.values.filterNotNull().associate { it.id to it.toFormationState() }
    } catch (failure: Exception) {
        WebCTCCore.INSTANCE.server.logWarning("WebCTC could not read map formations: ${failure.message}")
        null
    }
}

private fun Formation.toFormationState(): FormationState {
    val train = getControlCar()
    val rider = train?.riddenByEntity
    return FormationState(
        id = id,
        carCount = entries?.size ?: 0,
        controlCar = train?.let {
            ControlCarState(
                pos = PosDouble(it.posX, it.posY, it.posZ),
                name = it.resourceState.name,
                driver = rider?.commandSenderName.orEmpty(),
                doorOpen = it.getTrainStateData(TrainStateType.State_Door.id) != 0.toByte(),
            )
        },
        driver = (rider as? EntityPlayer)?.commandSenderName.orEmpty(),
        speed = train?.speed ?: 0f,
    )
}
