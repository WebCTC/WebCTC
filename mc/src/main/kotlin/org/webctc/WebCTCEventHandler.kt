package org.webctc

import cpw.mods.fml.common.eventhandler.SubscribeEvent
import cpw.mods.fml.common.gameevent.TickEvent
import io.ktor.server.websocket.*
import jp.ngt.rtm.RTMBlock
import jp.ngt.rtm.rail.TileEntityLargeRailBase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Items
import net.minecraft.util.ChatComponentText
import net.minecraft.util.EnumChatFormatting.RED
import net.minecraft.util.EnumChatFormatting.WHITE
import net.minecraft.world.WorldServer
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.event.world.BlockEvent
import org.webctc.common.types.PosInt
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.railgroup.RailGroupData
import org.webctc.railgroup.RailGroupStateWS
import org.webctc.railgroup.getState
import org.webctc.railgroup.tick
import org.webctc.railgroup.update
import org.webctc.router.api.Connection
import org.webctc.router.api.RailGroupRouter
import org.webctc.signal.SignalStateWS
import org.webctc.stream.railGroupStateStream
import org.webctc.stream.PositionTool
import org.webctc.stream.positionSelections
import org.webctc.stream.updateFormationStates
import org.webctc.tecon.TeConRuntimeManager
import java.util.*
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

class WebCTCEventHandler {
    @SubscribeEvent
    fun onPlayerInteract(event: PlayerInteractEvent) {
        val player = event.entityPlayer
        val itemStack = player.heldItem
        if (event.world is WorldServer &&
            event.action == PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK &&
            itemStack?.isItemEnchanted == true
        ) {
            val item = itemStack.item
            val uuid = player.uniqueID.toKotlinUuid()
            val pos = PosInt(event.x, event.y, event.z)
            if (item == Items.stick && itemStack.displayName == "BlockPosSetter") {
                val legacy = RailGroupRouter.blockPosConnection[uuid]
                val sent = positionSelections.publish(uuid, PositionTool.BLOCK, pos)
                legacy?.trySendBlockPos(player, pos)
                if (sent && legacy == null) player.notifyPositionSent(pos)
            } else if (item == Items.blaze_rod && itemStack.displayName == "SignalPosSetter" && event.targetBlock() == RTMBlock.signal) {
                val legacy = RailGroupRouter.signalPosConnection[uuid]
                val sent = positionSelections.publish(uuid, PositionTool.SIGNAL, pos)
                legacy?.trySendBlockPos(player, pos)
                if (sent && legacy == null) player.notifyPositionSent(pos)
            }
        }
    }

    @SubscribeEvent
    fun onBreakBlock(event: BlockEvent.BreakEvent) {
        val tile = event.world.getTileEntity(event.x, event.y, event.z)
        if (tile is TileEntityLargeRailBase) {
            val core = tile.railCore
            val pos = PosInt(core.xCoord, core.yCoord, core.zCoord)
            val usedByWebCTC = RailGroupData.railGroupList.map { it.railPosList }.flatten().any { it == pos }
            if (usedByWebCTC) {
                val player = event.player
                player.addChatComponentMessage(ChatComponentText("${RED}This rail is managed by WebCTC(RailGroup)."))

                val uuids = RailGroupData.railGroupList
                    .filter { it.railPosList.contains(pos) }
                    .map(RailGroup::uuid)
                    .joinToString(transform = Uuid::toString)

                player.addChatComponentMessage(
                    ChatComponentText("${RED}If you want to break this rail, first remove it from $uuids.")
                )
                event.isCanceled = true
            }
        }
    }


    private var tickCount = 0
    private var formationTicks = 0

    @SubscribeEvent
    fun onServerTick(event: TickEvent.ServerTickEvent) {
        tickCount++
        if (event.phase.equals(TickEvent.Phase.END)) {
            // RTM exposes formations on the game thread but has no change notification for map fields.
            if (++formationTicks >= 60) {
                formationTicks = 0
                updateFormationStates()
            }
            if (tickCount == 20) {
                WebCTCCore.INSTANCE.railData.update()
                WebCTCCore.INSTANCE.signalData.update()
                positionSelections.expire()
                RailGroupData.railGroupList.forEach { it.update() }
                tickCount = 0
            }
            RailGroupData.railGroupList.forEach { it.tick() }
            RailGroupData.updateLocks()
            TeConRuntimeManager.tick()
            railGroupStateStream.publish(RailGroupData.railGroupList.associate { it.uuid to it.getState() })
            SignalStateWS.sendAll()
            RailGroupStateWS.sendAll()
        }
    }
}

fun PlayerInteractEvent.targetBlock(): Block {
    return this.world.getBlock(this.x, this.y, this.z)
}

fun Connection.trySendBlockPos(player: EntityPlayer, pos: PosInt) {
    MainScope().launch(Dispatchers.IO) {
        session.sendSerialized(pos)
        player.notifyPositionSent(pos)
    }
}

private fun EntityPlayer.notifyPositionSent(pos: PosInt) {
    addChatComponentMessage(ChatComponentText("${WebCTCCore.IN_CHAT_LOGO} $WHITE$pos was sent to web client."))
    playSoundAtEntity("random.bow", 0.5f, 0.4f / (Random().nextFloat() * 0.4f + 0.8f))
}

private fun EntityPlayer.playSoundAtEntity(name: String, volute: Float, pitch: Float) {
    this.worldObj.playSoundAtEntity(this, name, volute, pitch)
}
