package org.webctc.common.types.trains

import kotlinx.serialization.Serializable
import org.webctc.common.types.PosDouble

@Serializable
data class FormationState(
    val id: Long,
    val carCount: Int,
    val controlCar: ControlCarState?,
    val driver: String,
    val speed: Float,
)

@Serializable
data class ControlCarState(
    val pos: PosDouble,
    val name: String,
    val driver: String,
    val doorOpen: Boolean,
)
