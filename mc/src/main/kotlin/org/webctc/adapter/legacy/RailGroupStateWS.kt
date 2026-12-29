package org.webctc.adapter.legacy

import io.ktor.server.websocket.WebSocketServerSession
import io.ktor.server.websocket.sendSerialized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.webctc.common.types.railgroup.RailGroupState
import kotlin.uuid.Uuid

internal class RailGroupStateWS(
    val uuid: Uuid,
    val reader: () -> RailGroupState,
    private val connection: WebSocketServerSession,
) {
    private var lastState: RailGroupState? = null

    fun send(state: RailGroupState) {
        if (state == lastState) return
        lastState = state
        MainScope().launch(Dispatchers.IO) { connection.sendSerialized(state) }
    }
}
