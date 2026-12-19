package org.webctc.adapter.minecraft

import net.minecraft.block.Block
import net.minecraft.tileentity.TileEntity
import org.webctc.common.types.PosInt

/** Translates native blocks and tiles at the event boundary. */
internal interface WorldEventSource {
    fun acceptsSignal(block: Block): Boolean
    fun railCorePosition(tile: TileEntity?): PosInt?
}
