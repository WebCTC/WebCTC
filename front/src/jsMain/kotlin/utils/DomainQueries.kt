package utils

import com.apollographql.apollo.api.Mutation
import com.apollographql.apollo.api.Query
import js.coroutines.awaitCancellation
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import org.webctc.front.graphql.*
import react.StateInstance
import react.useEffect
import react.useState
import kotlin.coroutines.cancellation.CancellationException

private fun <D : Query.Data, T> useGraphQuery(
    query: Query<D>?,
    initial: T,
    result: (D) -> T,
    key: String? = null,
    refresh: MutableStateFlow<Long>? = null,
): StateInstance<T> {
    val state = useState(initial)
    val (_, setData) = state
    useEffect(query?.name(), key) {
        setData { initial }
        if (query == null) return@useEffect
        val job = MainScope().launch {
            suspend fun load() {
                try {
                    val data = apollo.query(query).execute().dataOrThrow()
                    ensureActive()
                    val value = result(data)
                    setData { value }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    ensureActive()
                    error.printStackTrace()
                }
            }
            if (refresh == null) load() else refresh.collectLatest { load() }
        }
        awaitCancellation { job.cancel() }
    }
    return state
}

internal fun useEditRails() = useGraphQuery(EditRailsQuery(), emptyList(), { data -> data.editRails.map { it.railFields.toDomain() } })
internal fun useEditSignals() = useGraphQuery(EditSignalsQuery(), emptyList(), { data -> data.editSignals.map { it.signalFields.toDomain() } })
internal fun useRailGroupDefinitions() =
    useGraphQuery(RailGroupDefinitionsQuery(), emptyList(), { data -> data.railGroupDefinitions.map { it.railGroupFields.toDomain() } })
internal fun useRailGroupDefinition(id: String?) =
    useGraphQuery(id?.let(::RailGroupDefinitionQuery), null, { it.railGroupDefinition?.railGroupFields?.toDomain() },
        key = id, refresh = railGroupChanges)
internal fun useRailGroupFolders() =
    useGraphQuery(RailGroupFoldersQuery(), emptyList(), { data -> data.railGroupFolders.map { it.folderFields.toDomain() } })

internal suspend fun fetchRailGroupTree(): RailGroupTreeQuery.Data {
    val response = apollo.query(RailGroupTreeQuery()).execute()
    check(response.errors.isNullOrEmpty()) { response.errors.orEmpty().joinToString { it.message } }
    return response.dataOrThrow()
}
internal fun useWaypoints() = useGraphQuery(WaypointsQuery(), emptyList(), { data -> data.waypoints.map { it.waypointFields.toDomain() } })
internal fun useTeCons() = useGraphQuery(TeConsQuery(), emptyList(), TeConsQuery.Data::teCons)

internal fun useTeCon(id: String, notFound: () -> Unit) =
    useGraphQuery(TeConQuery(id), null, { it.teCon?.teConFields?.toDomain().also { teCon -> if (teCon == null) notFound() } }, key = id)

private val railGroupChanges = MutableStateFlow(0L)

internal suspend fun <D : Mutation.Data> executeMutation(mutation: Mutation<D>): D {
    val response = apollo.mutation(mutation).execute()
    check(response.errors.isNullOrEmpty()) { response.errors.orEmpty().joinToString { it.message } }
    val data = response.dataOrThrow()
    when (mutation) {
        is SaveRailGroupMutation, is DeleteRailGroupMutation, is DeleteFolderMutation -> railGroupChanges.update { it + 1 }
        else -> Unit
    }
    return data
}
