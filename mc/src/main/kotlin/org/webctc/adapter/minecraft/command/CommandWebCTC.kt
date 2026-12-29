package org.webctc.adapter.minecraft.command

import net.minecraft.command.CommandBase
import net.minecraft.command.ICommandSender
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.event.ClickEvent
import net.minecraft.util.ChatComponentText
import org.webctc.application.service.WayPointService
import org.webctc.common.types.PosDouble
import org.webctc.application.service.LoginIdentity
import org.webctc.application.service.PlayerLoginKeys
import org.webctc.application.service.ServerWebLinks
import kotlin.uuid.toKotlinUuid

internal class CommandWebCTC(
    private val loginKeys: PlayerLoginKeys,
    private val links: ServerWebLinks,
    private val wayPoints: () -> WayPointService,
) : CommandBase() {

    override fun getCommandName() = "webctc"

    override fun getCommandUsage(sender: ICommandSender) = "/webctc waypoint create <identifier> <displayName>"

    override fun processCommand(sender: ICommandSender, args: Array<String>) {
        if (sender is EntityPlayer) {
            if (args.isNotEmpty()) {
                when (args[0]) {
                    "waypoint" -> {
                        if (args.size >= 2) {
                            if (args[1] == "create" && args.size >= 4) {
                                val pos = PosDouble(sender.posX, sender.posY, sender.posZ)
                                wayPoints().createAt(args[2], args.drop(3).joinToString(" "), pos)
                                sender.addChatMessage(ChatComponentText("Waypoint created."))
                            } else if (args[1] == "delete" && args.size >= 3) {
                                if (wayPoints().deleteExisting(args[2])) {
                                    sender.addChatMessage(ChatComponentText("Waypoint deleted."))
                                } else {
                                    sender.addChatMessage(ChatComponentText("Waypoint not found."))
                                }
                            }
                        }
                    }

                    "auth" -> {
                        val sessionKey = loginKeys.issue(LoginIdentity(sender.commandSenderName, sender.uniqueID.toKotlinUuid()))
                        val text = ChatComponentText("URL: ")

                        val url = ChatComponentText(links.login(sessionKey))
                        url.chatStyle.chatClickEvent =
                            ClickEvent(ClickEvent.Action.OPEN_URL, url.chatComponentText_TextValue)
                        text.appendSibling(url)
                        sender.addChatMessage(text)
                    }

                    "swagger" -> {
                        val text = ChatComponentText("URL: ")

                        val url = ChatComponentText(links.swagger)
                        url.chatStyle.chatClickEvent =
                            ClickEvent(ClickEvent.Action.OPEN_URL, url.chatComponentText_TextValue)
                        text.appendSibling(url)
                        sender.addChatMessage(text)
                    }
                }
            }
        } else {
            sender.addChatMessage(ChatComponentText(("[WebCTC] Sorry! This command can only be executed by player.")))
        }
    }

    override fun addTabCompletionOptions(sender: ICommandSender, args: Array<String>): List<String>? {
        return when (args.size) {
            1 -> listOf("auth", "swagger", "waypoint").filter { it.startsWith(args[0]) }
            2 -> if (args[0] == "waypoint") listOf("create", "delete").filter { it.startsWith(args[1]) } else null
            3 -> if (args[1] == "delete") wayPoints().idsStartingWith(args[2]) else null
            else -> null
        }
    }
}
