package components.map

import js.coroutines.awaitCancellation
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.webctc.common.types.AppliedStates
import org.webctc.common.types.PosInt
import org.webctc.common.types.StateBatch
import org.webctc.common.types.StateEntry
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.rail.RailMapSwitchData
import org.webctc.front.graphql.WatchRailFramesSubscription
import react.FC
import react.Key
import react.Props
import react.dom.svg.ReactSVG.g
import react.dom.svg.ReactSVG.path
import react.memo
import react.useEffectOnce
import react.useMemo
import react.useState
import utils.collectApolloSubscription
import utils.positionInput
import utils.toDrawingEntries
import kotlin.math.floor

private const val TILE_SIZE = 256.0

private data class RailTile(val x: Int, val z: Int)

private fun PosInt.railTile() = RailTile(floor(x / TILE_SIZE).toInt(), floor(z / TILE_SIZE).toInt())

private data class RailPaths(val clear: String, val inactive: String, val occupied: String)

internal data class RailDrawing(val occupied: Boolean, val segments: List<RailSegment>)

internal data class RailSegment(
    val startX: Double,
    val startZ: Double,
    val endX: Double,
    val endZ: Double,
    val inactive: Boolean,
)

private fun LargeRailData.toDrawing() = RailDrawing(isTrainOnRail, railMaps.map { segment ->
    RailSegment(
        segment.startRP.posX, segment.startRP.posZ, segment.endRP.posX, segment.endRP.posZ,
        segment is RailMapSwitchData && segment.isNotActive,
    )
})

private fun railPaths(rails: Collection<RailDrawing>): RailPaths {
    val clear = StringBuilder()
    val inactive = StringBuilder()
    val occupied = StringBuilder()
    for (rail in rails) {
        for (segment in rail.segments) {
            val target = when {
                segment.inactive -> inactive
                rail.occupied -> occupied
                else -> clear
            }
            // Each segment starts a separate subpath, as with the original SVG lines.
            target.append('M').append(segment.startX).append(' ').append(segment.startZ)
                .append('L').append(segment.endX).append(' ').append(segment.endZ)
        }
    }
    return RailPaths(clear.toString(), inactive.toString(), occupied.toString())
}

private class RailTiles {
    private val railsByTile = mutableMapOf<RailTile, MutableMap<PosInt, RailDrawing>>()
    private val paths = mutableMapOf<RailTile, RailPaths>()

    fun update(snapshot: Boolean, entries: Collection<StateEntry<PosInt, RailDrawing>>): Map<RailTile, RailPaths> {
        if (snapshot) {
            railsByTile.clear()
            paths.clear()
        }
        val dirty = mutableSetOf<RailTile>()
        for ((key, _, rail) in entries) {
            val tile = key.railTile()
            if (rail == null) {
                val rails = railsByTile[tile] ?: continue
                if (rails.remove(key) != null) dirty.add(tile)
                if (rails.isEmpty()) railsByTile.remove(tile)
            } else {
                railsByTile.getOrPut(tile) { mutableMapOf() }[key] = rail
                dirty.add(tile)
            }
        }
        for (tile in dirty) {
            val rails = railsByTile[tile]
            if (rails == null) paths.remove(tile) else paths[tile] = railPaths(rails.values)
        }
        // Keep unchanged path objects for React memoization and publish a stable snapshot.
        return paths.toMap()
    }
}

private external interface TileProps : Props {
    var paths: RailPaths
}

private val RailTileView = memo(FC<TileProps> { props ->
    val paths = props.paths
    if (paths.clear.isNotEmpty()) path {
        d = paths.clear
        stroke = "white"
    }
    if (paths.inactive.isNotEmpty()) path {
        d = paths.inactive
        stroke = "gray"
    }
    if (paths.occupied.isNotEmpty()) path {
        d = paths.occupied
        stroke = "red"
    }
})

private external interface RailLayerProps : Props {
    var tiles: Map<RailTile, RailPaths>
}

private val RailLayer = FC<RailLayerProps> { props ->
    g {
        fill = "none"
        props.tiles.forEach { (tile, railPaths) ->
            RailTileView {
                key = Key("${tile.x},${tile.z}")
                paths = railPaths
            }
        }
    }
}

internal val LiveRailLayer = memo(FC<Props> {
    var tilePaths by useState(emptyMap<RailTile, RailPaths>())
    useEffectOnce {
        val tiles = RailTiles()
        val job = MainScope().launch {
            var applied = AppliedStates<PosInt, RailDrawing>(null)
            var snapshot: RailSnapshot? = null
            collectApolloSubscription(operation = {
                if (snapshot != null) {
                    // Provisional frames were displayed but never committed as a resume cursor.
                    snapshot = null
                    tilePaths = tiles.update(true, emptyList())
                }
                WatchRailFramesSubscription(applied.subscription().positionInput())
            }) { data ->
                val frame = data.railFrames
                val entries = frame.toDrawingEntries()
                val offset = frame.snapshotOffset
                if (offset == null) {
                    check(snapshot == null && !frame.snapshotComplete)
                    val changes = applied.apply(StateBatch(frame.epoch, false, entries))
                    if (changes.isNotEmpty()) tilePaths = tiles.update(false, changes)
                } else {
                    if (offset == 0) {
                        check(snapshot == null)
                        applied = AppliedStates(null)
                        snapshot = RailSnapshot(frame.epoch)
                    }
                    val pending = checkNotNull(snapshot)
                    check(pending.epoch == frame.epoch && offset == pending.entries.size)
                    pending.entries.addAll(entries)
                    if (frame.snapshotComplete) {
                        applied.apply(StateBatch(frame.epoch, true, pending.entries))
                        snapshot = null
                    }
                    tilePaths = tiles.update(offset == 0, entries)
                }
            }
        }
        awaitCancellation { job.cancel() }
    }
    RailLayer { tiles = tilePaths }
})

private class RailSnapshot(val epoch: String) {
    val entries = mutableListOf<StateEntry<PosInt, RailDrawing>>()
}

internal external interface StaticRailLayerProps : Props {
    var rails: List<LargeRailData>
}

internal val StaticRailLayer = memo(FC<StaticRailLayerProps> { props ->
    val tiles = useMemo(props.rails) {
        props.rails.groupBy({ it.pos.railTile() }, LargeRailData::toDrawing)
            .mapValues { (_, rails) -> railPaths(rails) }
    }
    RailLayer { this.tiles = tiles }
})
