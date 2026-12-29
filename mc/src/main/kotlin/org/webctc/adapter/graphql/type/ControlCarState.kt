package org.webctc.adapter.graphql.type

internal data class ControlCarState(val pos: WorldPosition, val name: String, val driver: String, val doorOpen: Boolean)
