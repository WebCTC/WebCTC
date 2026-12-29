package org.webctc.adapter.legacy

import kotlinx.coroutines.CoroutineDispatcher
import org.webctc.application.service.DefinitionChange
import kotlin.coroutines.EmptyCoroutineContext

internal suspend fun DefinitionChange<*>.respondAndScheduleSave(
    dispatcher: CoroutineDispatcher,
    respond: suspend () -> Unit,
) {
    try {
        respond()
    } finally {
        // Netty can stop before the server drains its tick queue. Never await the queued save here.
        if (dispatcher.isDispatchNeeded(EmptyCoroutineContext)) {
            dispatcher.dispatch(EmptyCoroutineContext) { scheduleSave() }
        } else {
            scheduleSave()
        }
    }
}
