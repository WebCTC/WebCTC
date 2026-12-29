package components.railgroup.detail

import js.coroutines.awaitCancellation
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import mui.icons.material.Delete
import mui.material.*
import mui.system.sx
import org.webctc.common.types.AppliedStates
import org.webctc.common.types.PosInt
import org.webctc.front.graphql.type.PositionTool
import react.*
import utils.beginPositionSelection
import utils.collectApolloState
import utils.positionSelectionSource
import utils.removeAtNew
import web.cssom.px
import kotlin.uuid.Uuid

external interface DialogReceivePosProps : Props {
    var title: String
    var positionTool: String
    var uuid: Uuid?
    var onSave: (list: Set<PosInt>) -> Unit
    var onClose: () -> Unit
}

val DialogReceivePos = FC<DialogReceivePosProps> { props ->
    val title = props.title
    val positionTool = props.positionTool
    val uuid = props.uuid
    val open = uuid != null
    val onSave = props.onSave
    val onClose = props.onClose

    var (data, setData) = useState(setOf<PosInt>())

    useEffect(uuid, positionTool) {
        if (!open) {
            return@useEffect
        }
        setData { emptySet() }
        val selectionId = Uuid.random().toString()
        val tool = PositionTool.valueOf(positionTool)
        val applied = AppliedStates<PosInt, Long>(null)
        val job = MainScope().launch {
            collectApolloState(
                source = positionSelectionSource(selectionId, tool),
                request = applied::subscription,
                beforeSubscribe = { it.beginPositionSelection(selectionId, tool) },
            ) { batch ->
                val previous = if (batch.epoch == applied.epoch) applied.valuesByKey() else emptyMap()
                applied.apply(batch)
                val additions = applied.valuesByKey().filter { (pos, clicks) -> clicks != previous[pos] }.keys
                setData { it + additions }
            }
        }
        awaitCancellation { job.cancel() }
    }

    Dialog {
        this.open = open
        this.onClose = { _, _ -> onClose() }
        DialogTitle { +"Minecraft Click Handler($title)" }
        DialogContent {
            List {
                disablePadding = true
                data.forEachIndexed { index, pos ->
                    ListItem {
                        sx { paddingRight = 72.px }
                        disablePadding = true
                        secondaryAction = IconButton.create {
                            Delete {}
                            onClick = { setData { it.removeAtNew(index) } }
                        }
                        ListItemPosInt {
                            this.pos = pos
                        }
                    }
                }
            }
        }
        DialogActions {
            Button {
                +"Save"
                onClick = { onSave(data) }
            }
            Button {
                +"Close"
                onClick = { onClose() }
            }
        }
    }
}
