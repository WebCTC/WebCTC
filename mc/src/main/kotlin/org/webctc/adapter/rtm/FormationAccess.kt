package org.webctc.adapter.rtm

import jp.ngt.rtm.CommonProxy
import jp.ngt.rtm.RTMCore
import jp.ngt.rtm.entity.train.EntityBogie
import jp.ngt.rtm.entity.train.EntityTrainBase
import jp.ngt.rtm.entity.train.util.Formation
import jp.ngt.rtm.entity.train.util.FormationManager
import jp.ngt.rtm.rail.TileEntityLargeRailCore
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles

private val fmGetter: MethodHandle = CommonProxy::class.java
    .getDeclaredField("fm")
    .apply { isAccessible = true }
    .let { MethodHandles.lookup().unreflectGetter(it) }

internal fun getServerFormationManager(): FormationManager {
    return fmGetter.invokeExact(RTMCore.proxy) as FormationManager
}

private val getControlCarMethod: MethodHandle = Formation::class.java
    .getDeclaredMethod("getControlCar")
    .apply { isAccessible = true }
    .let { MethodHandles.lookup().unreflect(it) }

private val currentRailObjGetter: MethodHandle = EntityBogie::class.java
    .getDeclaredField("currentRailObj")
    .apply { isAccessible = true }
    .let { MethodHandles.lookup().unreflectGetter(it) }

internal fun Formation.getControlCar() = getControlCarMethod.invokeExact(this) as EntityTrainBase?

internal fun Formation.getCurrentRailObj(controlCar: EntityTrainBase? = this.getControlCar()): TileEntityLargeRailCore? {
    val bogie0 = controlCar?.getBogie(0)
    val frontBogie = if (bogie0?.isFront == true) bogie0 else controlCar?.getBogie(1)

    return frontBogie?.let { bogie ->
        currentRailObjGetter.invokeExact(bogie) as TileEntityLargeRailCore?
    }
}
