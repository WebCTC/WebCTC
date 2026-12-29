package org.webctc.adapter.rtm

import org.koin.core.annotation.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import org.webctc.application.port.WorldRepository
import org.webctc.application.port.WorldSnapshotCache
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.trains.FormationData
import org.webctc.common.types.trains.TrainData

@Singleton(binds = [WorldRepository::class])
internal class RtmWorldRepository(
    private val dispatcher: CoroutineDispatcher,
    private val cache: WorldSnapshotCache,
) : WorldRepository {
    override fun cachedRails(): List<LargeRailData> = cache.rails().values.map { it.copy(railMaps = it.railMaps.toList()) }
    override fun cachedSignals(): List<SignalData> = cache.signals().values.toList()
    override fun signal(pos: PosInt): SignalData? = cache.signals()[pos]

    override suspend fun rail(pos: PosInt): LargeRailData? = withContext(dispatcher) {
        readRailSnapshot(MinecraftServer.getServer().entityWorld.getTileEntity(pos.x, pos.y, pos.z))
    }

    override suspend fun formations(): List<FormationData> = withContext(dispatcher) {
        readLegacyFormations()
    }

    override suspend fun formation(id: Long): FormationData? = withContext(dispatcher) {
        readLegacyFormation(id)
    }

    override suspend fun formationTrains(id: Long): List<TrainData>? = withContext(dispatcher) {
        readLegacyFormationTrains(id)
    }

    override suspend fun trains(): List<TrainData> = withContext(dispatcher) {
        MinecraftServer.getServer().entityWorld.loadedEntityList.rtmTrainSnapshots()
    }

    override suspend fun train(id: Int): TrainData? = withContext(dispatcher) {
        MinecraftServer.getServer().entityWorld.getEntityByID(id)?.rtmTrainSnapshot()
    }
}
