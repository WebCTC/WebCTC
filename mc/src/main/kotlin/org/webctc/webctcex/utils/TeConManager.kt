package org.webctc.webctcex.utils

import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.TeConOperateRequest
import org.webctc.common.types.tecon.TeConOperateResponse
import org.webctc.common.types.tecon.TeConRuntimeState
import org.webctc.bootstrap.NashornRuntime
import kotlin.uuid.Uuid

class TeConManager {
    companion object {
        @JvmStatic
        fun getTeCon(uuid: String): TeCon? {
            return NashornRuntime.getTeCon(Uuid.parse(uuid))
        }

        @JvmStatic
        fun getRuntimeState(uuid: String): TeConRuntimeState? {
            return NashornRuntime.getTeConState(Uuid.parse(uuid))
        }

        @JvmStatic
        fun operate(uuid: String, request: TeConOperateRequest): TeConOperateResponse? {
            return NashornRuntime.operateTeCon(Uuid.parse(uuid), request)
        }
    }
}