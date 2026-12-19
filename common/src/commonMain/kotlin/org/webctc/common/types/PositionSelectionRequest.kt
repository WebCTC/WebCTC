package org.webctc.common.types

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class PositionSelectionRequest(
    val selectionId: Uuid,
    val state: StateSubscription<PosInt>,
)
