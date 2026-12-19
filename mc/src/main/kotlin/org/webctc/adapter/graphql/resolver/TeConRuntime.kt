package org.webctc.adapter.graphql.resolver

import kotlinx.coroutines.flow.map
import org.webctc.common.types.StateCursor
import org.webctc.common.types.StateSubscription
import org.webctc.adapter.graphql.scalar.GraphId
import org.webctc.adapter.graphql.scalar.GraphLong
import org.webctc.adapter.graphql.type.TeConRuntimeBatch
import org.webctc.adapter.graphql.type.TeConRuntimeEntry
import org.webctc.adapter.graphql.type.toGraphLever
import org.webctc.application.port.StateFeed
import kotlin.uuid.Uuid

internal fun StateFeed.teConRuntimeBatches(target: GraphId, epoch: String?, seq: GraphLong?) =
    Uuid.parse(target).let { key ->
        val request = StateSubscription(setOf(key), epoch, seq?.let { listOf(StateCursor(key, it)) }.orEmpty())
        teConRuntime(request).map { batch ->
            TeConRuntimeBatch(key.toString(), batch.epoch, batch.snapshot, batch.entries.map { entry ->
                TeConRuntimeEntry(entry.seq, entry.value?.leverStates?.map { it.toGraphLever() })
            })
        }
    }
