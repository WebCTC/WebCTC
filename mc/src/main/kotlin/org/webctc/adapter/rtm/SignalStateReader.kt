package org.webctc.adapter.rtm

import jp.ngt.rtm.electric.TileEntitySignal
import org.webctc.common.types.PosInt
import org.webctc.common.types.signal.SignalData
import java.lang.invoke.MethodHandles
import jp.ngt.rtm.RTMBlock
import jp.ngt.rtm.electric.BlockSignal
import net.minecraft.block.Block

private fun TileEntitySignal.toDataClass(): SignalData {
    return SignalData(
        PosInt(this.xCoord, this.yCoord, this.zCoord),
        this.rotation,
        this.signalLevel,
        this.blockDirection,
        this.modelName
    )
}

private val signalLevelGetter = TileEntitySignal::class.java
    .getDeclaredField("signalLevel")
    .apply { isAccessible = true }
    .let { MethodHandles.lookup().unreflectGetter(it) }

internal val TileEntitySignal.signalLevel: Int
    get() = signalLevelGetter.invokeExact(this) as Int

internal fun Block.isRtmPositionSignal(): Boolean = this == RTMBlock.signal

internal fun Block.isRtmSignalBlock(): Boolean = this is BlockSignal

internal fun List<*>.rtmSignalSnapshots(): Map<PosInt, SignalData> =
    filterIsInstance<TileEntitySignal>().associate { PosInt(it.xCoord, it.yCoord, it.zCoord) to it.toDataClass() }
