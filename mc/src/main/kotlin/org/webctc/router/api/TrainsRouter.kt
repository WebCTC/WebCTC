package org.webctc.router.api

import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import jp.ngt.rtm.entity.train.EntityTrainBase
import jp.ngt.rtm.entity.train.parts.EntityFloor
import jp.ngt.rtm.entity.vehicle.EntityVehicleBase
import org.webctc.WebCTCCore
import org.webctc.common.types.PosDouble
import org.webctc.common.types.trains.CustomButtonData
import org.webctc.common.types.trains.TrainData
import org.webctc.openapi.OpenApiRoute
import org.webctc.router.WebCTCRouter
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles

class TrainsRouter : WebCTCRouter() {

    override fun install(application: Route): Route.() -> Unit = {
        @OpenApiRoute(summary = "List trains", response = TrainData::class, responseList = true)
        get {
            call.respond(
                WebCTCCore.INSTANCE.server.entityWorld.loadedEntityList
                    .filterIsInstance<EntityTrainBase>().map(EntityTrainBase::toData)
            )
        }
        @OpenApiRoute(summary = "Get a train", response = TrainData::class)
        get("/{EntityId}") {
            val eId = call.parameters["EntityId"]?.toInt()
            val entity = eId?.let { WebCTCCore.INSTANCE.server.entityWorld.getEntityByID(it) }

            if (entity == null) {
                call.respond(HttpStatusCode.NotFound)
            } else {
                call.respond(entity.let { (it as EntityTrainBase).toData() })
            }
        }
    }
}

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

fun EntityTrainBase.toData() = TrainData(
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
    getByteArray,
    this.resourceState.name,
    this.modelSet.config.customButtons.mapIndexed { i, list ->
        val value = this.resourceState.dataMap.getInt("Button$i")
        val text = if (list.size > value) list[value] else null
        CustomButtonData(value, text)
    },
    this.resourceState.dataMap.entries.map { (key, value) -> key to value.toString() }.toMap()
)