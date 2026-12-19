package org.webctc.bootstrap

import net.minecraft.server.MinecraftServer
import org.webctc.adapter.minecraft.MinecraftRedstone
import org.webctc.adapter.rtm.RtmRailGroupWorld
import org.webctc.adapter.minecraft.storage.RailCacheData
import org.webctc.adapter.minecraft.storage.SignalCacheData
import org.webctc.adapter.minecraft.storage.RtmCaches
import org.webctc.application.service.RailGroupRuntimeService
import org.webctc.application.service.EditorDefinitions
import org.webctc.application.service.RailGroupDefinitions
import org.webctc.application.service.TeConDefinitions
import org.webctc.application.service.WayPointDefinitions
import org.webctc.application.service.TeConService
import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.TeConOperateRequest
import kotlin.uuid.Uuid

/** Synchronous bridge for the original static API. Installed only for the live Forge server. */
internal class NashornRuntime(
    private val server: MinecraftServer,
    private val railWorld: RtmRailGroupWorld,
    private val groups: RailGroupRuntimeService,
    private val teCons: TeConService,
) {
    fun install() {
        active = this
    }

    fun close() {
        if (active === this) active = null
    }

    companion object {
        @Volatile
        private var active: NashornRuntime? = null
        private val emptyRailGroups by lazy {
            val definitions = EditorDefinitions(RailGroupDefinitions(), WayPointDefinitions(), TeConDefinitions())
            val cache = RtmCaches(RailCacheData("inactive"), SignalCacheData("inactive"))
            RailGroupRuntimeService(definitions, RtmRailGroupWorld(MinecraftRedstone(), cache))
        }

        val railGroups: RailGroupRuntimeService get() = active?.groups ?: emptyRailGroups

        fun isTurningAt(x: Int, y: Int, z: Int): Boolean = checkNotNull(active).let {
            it.railWorld.isTurningAt(it.server, x, y, z)
        }

        // The static accessor historically returns the stored definition itself.
        fun getTeCon(id: Uuid): TeCon? = active?.teCons?.legacyDefinition(id)

        fun getTeConState(id: Uuid) = active?.teCons?.legacyRuntime(id)

        fun operateTeCon(id: Uuid, request: TeConOperateRequest) = active?.teCons?.legacyOperate(id, request)
    }
}
