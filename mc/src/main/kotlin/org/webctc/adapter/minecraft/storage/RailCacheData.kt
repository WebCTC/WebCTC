package org.webctc.adapter.minecraft.storage

import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData

class RailCacheData(mapName: String) : PosCacheData<LargeRailData>(mapName, LargeRailData::class) {
    override val TAG_NAME: String
        get() = "RailCache"
}
