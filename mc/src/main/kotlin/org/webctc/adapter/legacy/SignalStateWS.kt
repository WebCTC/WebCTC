package org.webctc.adapter.legacy

import io.ktor.server.websocket.WebSocketServerSession
import io.ktor.server.websocket.sendSerialized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.webctc.common.types.PosInt
import org.webctc.common.types.signal.SignalState

internal class SignalStateWS(val pos: PosInt, private val connection: WebSocketServerSession) {
    private var lastState: SignalState? = null

    fun send(state: SignalState) {
        if (state == lastState) return
        lastState = state
        MainScope().launch(Dispatchers.IO) { connection.sendSerialized(state) }
    }
}
