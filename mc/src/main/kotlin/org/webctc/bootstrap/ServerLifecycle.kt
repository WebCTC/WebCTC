package org.webctc.bootstrap

import cpw.mods.fml.common.FMLCommonHandler
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import net.minecraftforge.common.MinecraftForge
import org.koin.core.KoinApplication
import org.webctc.adapter.minecraft.ServerTickDispatcher
import org.webctc.adapter.minecraft.storage.RtmCaches
import org.webctc.adapter.minecraft.storage.WebCTCSavedData
import org.webctc.adapter.minecraft.WebCTCEventHandler
import org.webctc.application.service.WorldStateStreams
import net.minecraft.server.MinecraftServer
import org.webctc.adapter.rtm.RtmWorldEvents
import org.webctc.application.service.PlayerLoginKeys
import org.webctc.application.service.RailGroupRuntimeService
import org.webctc.application.service.GameUpdateService
import org.webctc.application.service.TeConService
import org.webctc.application.service.WayPointService

internal class ServerLifecycle private constructor(
    val engine: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>,
    private val components: KoinApplication,
    private val handler: WebCTCEventHandler,
    private val dispatcher: ServerTickDispatcher,
    private val streams: WorldStateStreams,
    val wayPoints: WayPointService,
    val railGroups: RailGroupRuntimeService,
    private val nashorn: NashornRuntime,
    private val loginKeys: PlayerLoginKeys,
    private val cache: RtmCaches,
) {
    fun close(saveCaches: Boolean = true) {
        try {
            try {
                unregister(handler)
            } finally {
                engine.stop()
            }
            dispatcher.runPending()
        } finally {
            try {
                streams.close()
            } finally {
                try {
                    nashorn.close()
                    loginKeys.clear()
                } finally {
                    try {
                        components.close()
                    } finally {
                        if (saveCaches) cache.scheduleSave()
                    }
                }
            }
        }
    }

    companion object {
        fun start(
            port: Int,
            server: MinecraftServer,
            savedData: WebCTCSavedData,
            loginKeys: PlayerLoginKeys,
        ): ServerLifecycle {
            val components = serverApplication(savedData, loginKeys)
            var starting: ServerLifecycle? = null
            try {
                val koin = components.koin
                val dispatcher = koin.get<ServerTickDispatcher>()
                val streams = koin.get<WorldStateStreams>()
                val railGroups = koin.get<RailGroupRuntimeService>()
                val teCons = koin.get<TeConService>()
                val cache = koin.get<RtmCaches>()
                val worldEvents = RtmWorldEvents(server, cache)
                val nashorn = NashornRuntime(server, koin.get(), railGroups, teCons)
                val game = GameUpdateService(koin.get(), railGroups, streams, teCons::tick, koin.get(), worldEvents)
                val handler = WebCTCEventHandler(game, dispatcher, worldEvents)
                game.initialize(cache)
                val routes = serverRoutes(components) + RouterManager.routerMap
                val engine = embeddedServer(Netty, port = port) {
                    PluginManager.pluginList.forEach { it(this) }
                    routing {
                        routes.forEach { (path, router) -> route(path, router.install(this)) }
                    }
                }
                starting = ServerLifecycle(engine, components, handler, dispatcher, streams, koin.get(), railGroups, nashorn, loginKeys, cache)
                nashorn.install()
                engine.start()
                FMLCommonHandler.instance().bus().register(handler)
                MinecraftForge.EVENT_BUS.register(handler)
                return starting
            } catch (failure: Throwable) {
                try {
                    if (starting == null) {
                        loginKeys.clear()
                        components.close()
                    } else {
                        starting.close(saveCaches = false)
                    }
                } catch (cleanup: Throwable) {
                    failure.addSuppressed(cleanup)
                }
                throw failure
            }
        }

        private fun unregister(handler: WebCTCEventHandler) {
            try {
                FMLCommonHandler.instance().bus().unregister(handler)
            } finally {
                MinecraftForge.EVENT_BUS.unregister(handler)
            }
        }
    }
}
