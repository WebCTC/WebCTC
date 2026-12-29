package org.webctc

import cpw.mods.fml.common.Mod
import cpw.mods.fml.common.event.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import net.minecraft.server.MinecraftServer
import net.minecraft.util.EnumChatFormatting.*
import net.minecraftforge.common.config.Configuration
import org.webctc.adapter.http.installWebCTCServerPlugins
import org.webctc.adapter.minecraft.command.CommandRailGroup
import org.webctc.adapter.minecraft.command.CommandWebCTC
import org.webctc.application.service.PlayerLoginKeys
import org.webctc.bootstrap.PluginManager
import org.webctc.bootstrap.ServerLifecycle
import org.webctc.bootstrap.ServerWebConfiguration
import org.webctc.adapter.minecraft.storage.loadWebCTCSavedData

@Mod(modid = WebCTCCore.MODID, version = WebCTCCore.VERSION, name = WebCTCCore.MODID, acceptableRemoteVersions = "*")
class WebCTCCore {
    lateinit var server: MinecraftServer
    lateinit var applicationEngine: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>
    private var serverLifecycle: ServerLifecycle? = null
    private lateinit var webConfiguration: ServerWebConfiguration
    private var loginKeys: PlayerLoginKeys? = null

    @Mod.EventHandler
    fun preInit(event: FMLPreInitializationEvent) {
        webConfiguration = ServerWebConfiguration.load(Configuration(event.suggestedConfigurationFile))
    }

    @Mod.EventHandler
    fun init(event: FMLInitializationEvent) {
        PluginManager.registerPlugin(Application::installWebCTCServerPlugins)
    }

    @Mod.EventHandler
    fun postInit(event: FMLPostInitializationEvent) {
    }

    @Mod.EventHandler
    fun handleServerStaring(event: FMLServerStartingEvent) {
        val keys = PlayerLoginKeys()
        loginKeys = keys
        event.registerServerCommand(CommandWebCTC(keys, webConfiguration.links) { requireNotNull(serverLifecycle).wayPoints })
        event.registerServerCommand(CommandRailGroup { requireNotNull(serverLifecycle).railGroups })
    }

    @Mod.EventHandler
    fun onServerStart(event: FMLServerStartedEvent) {
        server = MinecraftServer.getServer()
        val keys = checkNotNull(loginKeys)
        val savedData = try {
            loadWebCTCSavedData(server.entityWorld)
        } catch (failure: Throwable) {
            keys.clear()
            loginKeys = null
            throw failure
        }

        val lifecycle = try {
            ServerLifecycle.start(webConfiguration.port, server, savedData, keys)
        } catch (failure: Throwable) {
            keys.clear()
            loginKeys = null
            throw failure
        }
        applicationEngine = lifecycle.engine
        serverLifecycle = lifecycle
    }

    @Mod.EventHandler
    fun onServerStop(event: FMLServerStoppingEvent) {
        val lifecycle = serverLifecycle
        serverLifecycle = null
        try {
            lifecycle?.close()
        } finally {
            loginKeys?.clear()
            loginKeys = null
        }
    }

    companion object {
        const val MODID = "webctc"
        const val VERSION = "1.2.0"

        val IN_CHAT_LOGO = "${GRAY}[${GREEN}Web${WHITE}CTC${GRAY}]"

        @Mod.Instance
        lateinit var INSTANCE: WebCTCCore
    }
}
