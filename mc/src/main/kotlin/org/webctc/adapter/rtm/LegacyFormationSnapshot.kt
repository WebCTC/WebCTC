package org.webctc.adapter.rtm

import jp.ngt.rtm.entity.train.util.Formation
import jp.ngt.rtm.entity.train.util.FormationManager
import net.minecraft.entity.player.EntityPlayer
import org.webctc.common.types.PosInt
import org.webctc.common.types.trains.FormationData
import org.webctc.common.types.trains.FormationEntityData
import org.webctc.common.types.trains.TrainData
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles

private val directionGetter: MethodHandle = Formation::class.java
    .getDeclaredField("direction")
    .apply { isAccessible = true }
    .let { MethodHandles.lookup().unreflectGetter(it) }

private fun Formation.toData(): FormationData {
    val controlCar = this.getControlCar()
    val driver = controlCar?.riddenByEntity as? EntityPlayer
    return FormationData(

        this.id,
        this.entries?.mapNotNull {
            FormationEntityData(
                it.train?.entityId ?: 0,
                it.entryId,
                it.dir
            )
        } ?: listOf(),
        controlCar?.toData(),
        driver?.commandSenderName ?: "",
        directionGetter.invokeExact(this) as Byte,
        controlCar?.speed ?: 0f,
        readRailSnapshot(getCurrentRailObj())?.pos
    )
}

internal fun readLegacyFormations(): List<FormationData> =
    getServerFormationManager().formations.values.mapNotNull { it.toData() }

internal fun readLegacyFormation(id: Long): FormationData? = getServerFormationManager().getFormation(id)?.toData()

internal fun readLegacyFormationTrains(id: Long): List<TrainData>? =
    getServerFormationManager().getFormation(id)?.entries?.mapNotNull { it.train.toData() }

internal fun readTrainName(railPositions: Set<PosInt>): String {
    val formation = FormationManager.getInstance().formations.values
        .find { readRailSnapshot(it?.getCurrentRailObj())?.pos in railPositions }
    return formation?.getControlCar()?.resourceState?.name ?: "?"
}
