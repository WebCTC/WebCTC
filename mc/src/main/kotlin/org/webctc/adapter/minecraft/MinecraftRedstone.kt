package org.webctc.adapter.minecraft

import net.minecraft.init.Blocks
import net.minecraft.server.MinecraftServer
import org.koin.core.annotation.Singleton
import org.webctc.application.port.RedstoneBlocks
import org.webctc.application.port.RedstoneOutput
import org.webctc.common.types.PosInt

@Singleton(binds = [RedstoneBlocks::class, RedstoneOutput::class])
internal class MinecraftRedstone : RedstoneBlocks {
    override fun set(positions: Set<PosInt>, powered: Boolean) {
        val world = MinecraftServer.getServer().entityWorld
        val block = if (powered) Blocks.redstone_block else Blocks.stained_glass
        positions.forEach { world.setBlock(it.x, it.y, it.z, block, 14, 3) }
    }

    override fun refreshInputs(positions: Set<PosInt>) {
        val world = MinecraftServer.getServer().entityWorld
        positions.forEach {
            val block = world.getBlock(it.x, it.y, it.z)
            world.setBlock(it.x, it.y, it.z, block, 14, 3)
        }
    }
}
