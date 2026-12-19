package components.map

import org.webctc.common.types.PosInt
import org.webctc.common.types.signal.SignalData

data class SignalState(
    val pos: PosInt,
    val rotation: Float,
    val signalLevel: Int,
    val blockDirection: Int,
)

internal fun SignalData.toSignalState() = SignalState(pos, rotation, signalLevel, blockDirection)
