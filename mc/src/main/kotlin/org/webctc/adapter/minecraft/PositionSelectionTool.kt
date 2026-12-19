package org.webctc.adapter.minecraft

import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.nbt.NBTTagList
import net.minecraft.server.MinecraftServer
import net.minecraft.util.ChatComponentText
import net.minecraft.util.EnumChatFormatting.GOLD
import net.minecraft.util.EnumChatFormatting.WHITE
import kotlin.uuid.toJavaUuid
import org.koin.core.annotation.Singleton
import org.webctc.WebCTCCore
import org.webctc.application.port.PositionToolPreparation
import org.webctc.domain.PositionTool
import kotlin.uuid.Uuid

@Singleton(binds = [PositionToolPreparation::class])
internal class MinecraftPositionToolPreparation : PositionToolPreparation {
    override fun prepare(player: Uuid, tool: PositionTool, reuseExisting: Boolean) =
        preparePosSetter(player, tool, reuseExisting)
}

private fun preparePosSetter(playerUUID: Uuid, tool: PositionTool, reuseExisting: Boolean): Boolean {
    val player = MinecraftServer.getServer().entityWorld.playerEntities
        .filterIsInstance<EntityPlayer>()
        .find { it.uniqueID == playerUUID.toJavaUuid() } ?: return false
    val itemName = tool.itemName
    val itemStack = ItemStack(tool.item).apply {
        tagCompound = NBTTagCompound().apply {
            setTag("ench", NBTTagList().apply {
                appendTag(NBTTagCompound().apply {
                    setShort("id", 255)
                    setShort("lvl", 0)
                })
            })
        }
        setStackDisplayName(itemName)
    }
    val matches = { stack: ItemStack? ->
        ItemStack.areItemStacksEqual(stack, itemStack) && ItemStack.areItemStackTagsEqual(stack, itemStack)
    }
    val inventory = player.inventory.mainInventory
    val hasTool = if (reuseExisting) inventory.any(matches) else inventory.all(matches)
    if (!hasTool) player.inventory.addItemStackToInventory(itemStack)
    player.entityWorld.playSoundAtEntity(player, "random.levelup", 1.0f, 1.0f)
    player.addChatComponentMessage(ChatComponentText(
        "${WebCTCCore.IN_CHAT_LOGO} ${WHITE}Click block with $GOLD$itemName ${WHITE}to send pos to the web client."
    ))
    return true
}

internal fun selectedPositionTool(stack: ItemStack?): PositionTool? {
    if (stack?.isItemEnchanted != true) return null
    return PositionTool.entries.firstOrNull { stack.item == it.item && stack.displayName == it.itemName }
}

private val PositionTool.item: Item
    get() = when (this) {
        PositionTool.BLOCK -> Items.stick
        PositionTool.SIGNAL -> Items.blaze_rod
    }

private val PositionTool.itemName: String
    get() = when (this) {
        PositionTool.BLOCK -> "BlockPosSetter"
        PositionTool.SIGNAL -> "SignalPosSetter"
    }
