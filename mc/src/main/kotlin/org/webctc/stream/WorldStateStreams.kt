package org.webctc.stream

import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.railgroup.RailGroupState
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.trains.FormationState
import kotlin.uuid.Uuid

internal val railStateStream = StateStream<PosInt, LargeRailData>()
internal val railGroupStateStream = StateStream<Uuid, RailGroupState>()
internal val signalStateStream = StateStream<PosInt, SignalData>()
internal val formationStateStream = StateStream<Long, FormationState>()
