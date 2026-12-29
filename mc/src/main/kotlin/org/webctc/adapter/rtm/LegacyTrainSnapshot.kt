package org.webctc.adapter.rtm

import jp.ngt.rtm.entity.train.EntityTrainBase
import jp.ngt.rtm.entity.train.parts.EntityFloor
import jp.ngt.rtm.entity.vehicle.EntityVehicleBase
import net.minecraft.entity.Entity
import org.webctc.common.types.PosDouble
import org.webctc.common.types.trains.CustomButtonData
import org.webctc.common.types.trains.TrainData
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles

private val vehicleFloorsGetter: MethodHandle = EntityVehicleBase::class.java
    .getDeclaredField("vehicleFloors")
    .apply { isAccessible = true }
    .let { MethodHandles.lookup().unreflectGetter(it) }

@Suppress("UNCHECKED_CAST")
private val EntityVehicleBase<*>.vehicleFloors: List<EntityFloor>
    get() = vehicleFloorsGetter.invokeExact(this) as List<EntityFloor>

private val getByteArrayMethod: MethodHandle = EntityTrainBase::class.java
    .getDeclaredMethod("getByteArray")
    .apply { isAccessible = true }
    .let { MethodHandles.lookup().unreflect(it) }

private val EntityTrainBase.getByteArray: ByteArray
    get() = getByteArrayMethod.invokeExact(this) as ByteArray

internal fun EntityTrainBase.toData() = TrainData(
    this.formation?.id,
    this.entityId,
    this.speed,
    this.notch,
    this.modelName,
    this.isControlCar,
    this.signal,
    this.riddenByEntity?.commandSenderName ?: "",
    vehicleFloors.map { it.riddenByEntity?.commandSenderName } ?: emptyList(),
    PosDouble(this.posX, this.posY, this.posZ),
    getByteArray.copyOf(),
    this.resourceState.name,
    this.modelSet.config.customButtons.mapIndexed { i, list ->
        val value = this.resourceState.dataMap.getInt("Button$i")
        val text = if (list.size > value) list[value] else null
        CustomButtonData(value, text)
    },
    this.resourceState.dataMap.entries.map { (key, value) -> key to value.toString() }.toMap()
)

internal fun List<*>.rtmTrainSnapshots(): List<TrainData> =
    filterIsInstance<EntityTrainBase>().map { it.toData() }

internal fun Entity.rtmTrainSnapshot(): TrainData = (this as EntityTrainBase).toData()
