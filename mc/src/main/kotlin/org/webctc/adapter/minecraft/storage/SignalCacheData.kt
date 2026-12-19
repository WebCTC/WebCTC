package org.webctc.adapter.minecraft.storage

import org.webctc.common.types.PosInt
import org.webctc.common.types.signal.SignalData

class SignalCacheData(mapName: String) : PosCacheData<SignalData>(mapName, SignalData::class) {
    override val TAG_NAME: String
        get() = "SignalCache"
}
