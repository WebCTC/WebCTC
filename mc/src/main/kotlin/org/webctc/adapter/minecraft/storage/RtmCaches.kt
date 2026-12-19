package org.webctc.adapter.minecraft.storage

import org.webctc.application.port.WorldSnapshotCache
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.signal.SignalData

/** Access to the world-owned caches without exposing the NBT/WorldSavedData API to RTM. */
internal class RtmCaches(private val rails: RailCacheData, private val signals: SignalCacheData) : WorldSnapshotCache {
    override fun rails() = rails.snapshot()
    override fun signals() = signals.snapshot()

    override fun replaceRails(snapshot: Map<PosInt, LargeRailData>) = rails.replace(snapshot)
    override fun replaceSignals(snapshot: Map<PosInt, SignalData>) = signals.replace(snapshot)

    fun scheduleSave() {
        rails.markDirty()
        signals.markDirty()
    }
}
