package org.webctc.adapter.minecraft

import cpw.mods.fml.common.eventhandler.SubscribeEvent
import org.webctc.WebCTCCore
import cpw.mods.fml.common.gameevent.TickEvent
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.ChatComponentText
import net.minecraft.util.EnumChatFormatting.RED
import net.minecraft.util.EnumChatFormatting.WHITE
import net.minecraft.world.WorldServer
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.event.world.BlockEvent
import org.webctc.common.types.PosInt
import org.webctc.domain.PositionTool
import org.webctc.application.service.GameUpdateService
import java.util.*
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

internal class WebCTCEventHandler(
    private val game: GameUpdateService,
    private val dispatcher: ServerTickDispatcher,
    private val worldEvents: WorldEventSource,
) {
    @SubscribeEvent
    fun onPlayerInteract(event: PlayerInteractEvent) {
        if (event.world !is WorldServer || event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK) return
        val player = event.entityPlayer
        val tool = selectedPositionTool(player.heldItem) ?: return
        if (tool == PositionTool.SIGNAL && !worldEvents.acceptsSignal(event.world.getBlock(event.x, event.y, event.z))) return
        sendPosition(player, player.uniqueID.toKotlinUuid(), tool, PosInt(event.x, event.y, event.z))
    }

    private fun sendPosition(player: EntityPlayer, uuid: Uuid, tool: PositionTool, pos: PosInt) {
        game.publishPosition(uuid, tool, pos) { notifyPositionSent(player, pos) }
    }

    @SubscribeEvent
    fun onBreakBlock(event: BlockEvent.BreakEvent) {
        val pos = worldEvents.railCorePosition(event.world.getTileEntity(event.x, event.y, event.z))
        if (pos != null) {
            val groups = game.groupsUsingRail(pos)
            if (groups.isNotEmpty()) {
                val player = event.player
                player.addChatComponentMessage(ChatComponentText("${RED}This rail is managed by WebCTC(RailGroup)."))
                val uuids = groups.joinToString(transform = Uuid::toString)

                player.addChatComponentMessage(
                    ChatComponentText("${RED}If you want to break this rail, first remove it from $uuids.")
                )
                event.isCanceled = true
            }
        }
    }

    @SubscribeEvent
    fun onServerTick(event: TickEvent.ServerTickEvent) {
        game.advanceClock()
        if (event.phase == TickEvent.Phase.END) {
            dispatcher.runPending()
            game.updateWorld()
        }
    }
}

private fun notifyPositionSent(player: EntityPlayer, pos: PosInt) {
    player.addChatComponentMessage(ChatComponentText("${WebCTCCore.IN_CHAT_LOGO} $WHITE$pos was sent to web client."))
    player.worldObj.playSoundAtEntity(player, "random.bow", 0.5f, 0.4f / (Random().nextFloat() * 0.4f + 0.8f))
}
