package org.webctc.application.port

import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.trains.FormationData
import org.webctc.common.types.trains.TrainData
import kotlin.uuid.Uuid

internal interface WorldRepository {
    fun cachedRails(): List<LargeRailData>
    fun cachedSignals(): List<SignalData>
    fun signal(pos: PosInt): SignalData?
    suspend fun rail(pos: PosInt): LargeRailData?
    suspend fun formations(): List<FormationData>
    suspend fun formation(id: Long): FormationData?
    suspend fun formationTrains(id: Long): List<TrainData>?
    suspend fun trains(): List<TrainData>
    suspend fun train(id: Int): TrainData?
}

internal data class EditorActor(val name: String, val player: Uuid)
