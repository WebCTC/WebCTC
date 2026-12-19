package pages

import utils.fetchRailGroupTree
import utils.toGraphInput
import utils.toDomain
import org.webctc.front.graphql.CreateFolderMutation
import org.webctc.front.graphql.CreateRailGroupMutation
import org.webctc.front.graphql.DeleteFolderMutation
import org.webctc.front.graphql.DeleteRailGroupMutation
import org.webctc.front.graphql.SaveFolderMutation
import org.webctc.front.graphql.SaveRailGroupMutation
import utils.useEditRails
import utils.useEditSignals
import utils.useRailGroupDefinitions
import utils.useRailGroupFolders
import utils.useWaypoints
import utils.executeMutation
import components.Header
import components.map.MapPanzoomSvg
import components.map.WRailHover
import components.map.WSignalGroup
import components.map.toSignalState
import components.map.WWayPoint
import components.railgroup.*
import emotion.react.Global
import emotion.react.styles
import js.coroutines.awaitCancellation
import kotlinx.browser.window
import mui.material.*
import mui.material.Size
import mui.system.sx
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupFolder
import org.webctc.common.types.signal.SignalData
import org.webctc.common.types.waypoint.WayPoint
import react.*
import react.dom.events.ChangeEvent
import react.dom.html.ReactHTML.h1
import react.dom.onChange
import react.dom.svg.ReactSVG.g
import utils.useAction
import web.cssom.*
import web.html.HTMLInputElement
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid

val RailGroupManager = FC {
    val railList by useEditRails()
    val signalList by useEditSignals()
    val waypointList by useWaypoints()
    val (railGroups, setRailGroups) = useRailGroupDefinitions()
    val (folders, setFolders) = useRailGroupFolders()
    var searchText by useState("")
    val searchResult = useMemo(searchText, railGroups) {
        railGroups.filter { it.name.contains(searchText, ignoreCase = true) }
    }

    var selectedRails by useState<Set<PosInt>>(setOf())

    var isShiftKeyDown by useState(false)

    var activeRailGroupUUID by useState<Uuid?>(null)
    var selectedUUIDs by useState<Set<Uuid>>(setOf())
    var lastClickedUuid by useState<Uuid?>(null)
    var moveError by useState<String?>(null)
    val moving = useRef(false)

    val activeRailGroup = useMemo(
        activeRailGroupUUID, railGroups
    ) { railGroups.find { it.uuid == activeRailGroupUUID } }

    val createRailGroup = useAction {
        val railGroup: RailGroup = executeMutation(CreateRailGroupMutation()).createRailGroup.railGroupFields.toDomain()
        setRailGroups { it.toMutableList().apply { add(railGroup) } }
        activeRailGroupUUID = railGroup.uuid
    }

    val deleteRailGroup = useAction<Uuid> { uuid ->
        executeMutation(DeleteRailGroupMutation(uuid.toString()))
        setRailGroups { it.toMutableList().apply { removeAll { it.uuid == uuid } } }
    }

    val createFolder = useAction<Uuid?> { parentUuid ->
        val folder: RailGroupFolder = executeMutation(CreateFolderMutation()).createFolder.folderFields.toDomain()
        if (parentUuid != null) {
            val updated = folder.copy(parentUuid = parentUuid)
            executeMutation(SaveFolderMutation(folder.uuid.toString(), updated.toGraphInput()))
            setFolders { it + updated }
        } else {
            setFolders { it + folder }
        }
    }

    val renameFolder = useAction<RailGroupFolder, String> { folder, newName ->
        val updated = folder.copy(name = newName)
        executeMutation(SaveFolderMutation(folder.uuid.toString(), updated.toGraphInput()))
        setFolders {
            it.toMutableList().apply {
                val idx = indexOfFirst { f -> f.uuid == folder.uuid }
                if (idx >= 0) set(idx, updated)
            }
        }
    }

    val deleteFolder = useAction<RailGroupFolder> { folder ->
        executeMutation(DeleteFolderMutation(folder.uuid.toString()))
        setFolders {
            it.toMutableList().apply {
                forEach { f -> if (f.parentUuid == folder.uuid) f.parentUuid = folder.parentUuid }
                removeAll { f -> f.uuid == folder.uuid }
            }
        }
        setRailGroups {
            it.map { rg ->
                if (rg.folderUuid == folder.uuid) rg.also { it.folderUuid = folder.parentUuid }
                else rg
            }
        }
    }

    val onSave = { _: RailGroup ->
        setRailGroups { it.toMutableList() }
    }

    val toggleSelect = { uuid: Uuid ->
        selectedUUIDs = if (uuid in selectedUUIDs) selectedUUIDs - uuid else selectedUUIDs + uuid
        lastClickedUuid = uuid
    }

    val rangeSelect = { from: Uuid, to: Uuid ->
        val flat = flattenTree(buildTree(folders, railGroups, null))
        val uuids = flat.map { it.uuid() }
        val i1 = uuids.indexOf(from)
        val i2 = uuids.indexOf(to)
        if (i1 >= 0 && i2 >= 0) {
            selectedUUIDs = selectedUUIDs + uuids.subList(minOf(i1, i2), maxOf(i1, i2) + 1).toSet()
        }
        lastClickedUuid = to
    }

    val move = useAction<Set<Uuid>, Uuid?> { ids, destination ->
        if (moving.current == true) return@useAction
        moving.current = true
        moveError = null
        try {
            ids.mapNotNull { id -> folders.find { it.uuid == id } }.forEach { folder ->
                val id = folder.uuid
                if (destination != null && isDescendantOf(folders, id, destination)) return@forEach
                val input = folder.copy(parentUuid = destination).toGraphInput()
                val saved = executeMutation(SaveFolderMutation(id.toString(), input)).saveFolder.folderFields.toDomain()
                setFolders { current -> current.map { if (it.uuid == saved.uuid) saved else it } }
            }
            ids.mapNotNull { id -> railGroups.find { it.uuid == id } }.forEach { group ->
                val id = group.uuid
                val input = group.copy(folderUuid = destination).toGraphInput()
                val saved = executeMutation(SaveRailGroupMutation(id.toString(), input)).saveRailGroup.railGroupFields.toDomain()
                setRailGroups { current -> current.map { if (it.uuid == saved.uuid) saved else it } }
            }
            selectedUUIDs = emptySet()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            error.printStackTrace()
            moveError = "Could not complete the move. Refreshing the list…"
            try {
                val saved = fetchRailGroupTree()
                setFolders { saved.railGroupFolders.map { it.folderFields.toDomain() } }
                setRailGroups { saved.railGroupDefinitions.map { it.railGroupFields.toDomain() } }
                moveError = "Could not confirm all moves. The list shows the current saved locations."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (refreshError: Exception) {
                refreshError.printStackTrace()
                moveError = "Could not complete the move or refresh the list. Reload the page to check the saved locations."
            }
        } finally {
            moving.current = false
        }
    }

    useLayoutEffectOnce {
        window.onkeydown = { if (it.key == "Shift") isShiftKeyDown = true }
        window.onkeyup = { if (it.key == "Shift") isShiftKeyDown = false }

        awaitCancellation {
            window.onkeydown = null
            window.onkeyup = null
        }
    }


    CssBaseline {}

    Box {
        sx {
            height = 100.vh
            display = Display.flex
            flexDirection = FlexDirection.column
        }

        Header {}

        Box {
            sx {
                display = Display.flex
                flex = number(1.0)
                overflowY = Auto.auto
            }
            MapPanzoomSvg {
                g {
                    stroke = "white"
                    railList.forEach {
                        WRailHover {
                            largeRailData = it
                            onClick = {
                                selectedRails = selectedRails.toMutableSet().apply {
                                    if (size == 1 && first() == it.pos) {
                                        clear()
                                    } else {
                                        if (!isShiftKeyDown) clear()
                                        if (it.pos in this) remove(it.pos) else add(it.pos)
                                    }
                                }
                            }
                        }
                    }
                }
                g {
                    stroke = "lightgray"
                    strokeWidth = 0.5
                    signalList.groupBy { "${it.pos.x},${it.pos.z}-${it.rotation}" }
                        .forEach { (_, signals) -> WSignalGroup { this.signals = signals.map(SignalData::toSignalState) } }
                }
                g {
                    waypointList.forEach {
                        WWayPoint {
                            wayPoint = it
                        }
                    }
                }
            }
            Box {
                sx {
                    background = Color("whitesmoke")
                    paddingInline = 16.px
                    paddingBottom = 16.px
                    display = Display.flex
                    flexDirection = FlexDirection.column
                    gap = 8.px
                }
                h1 {
                    +"RailGroups"
                }
                moveError?.let { message ->
                    Alert {
                        severity = AlertColor.error.unsafeCast<mui.system.Union>()
                        +message
                    }
                }

                Box {
                    TextField {
                        label = ReactNode("Search Box")
                        fullWidth = true
                        size = Size.small
                        value = searchText
                        this.onChange = { formEvent ->
                            val event = formEvent.unsafeCast<ChangeEvent<HTMLInputElement, HTMLInputElement>>()
                            val target = event.target
                            val value = target.value
                            searchText = value
                        }
                    }
                }
                Box {
                    sx {
                        display = Display.flex
                        gap = 8.px
                    }
                    Button {
                        variant = ButtonVariant.contained
                        sx { textTransform = None.none }
                        onClick = { createRailGroup() }
                        +"Create RailGroup"
                    }
                    Button {
                        variant = ButtonVariant.contained
                        sx { textTransform = None.none }
                        onClick = { createFolder(null) }
                        +"Create Folder"
                    }
                }
                Paper {
                    sx {
                        flex = number(1.0)
                        overflowY = Auto.auto
                    }
                    if (searchText.isEmpty()) {
                        RailGroupTreeView {
                            this.folders = folders
                            this.railGroups = railGroups
                            this.activeUUID = activeRailGroupUUID
                            this.selectedUUIDs = selectedUUIDs
                            this.lastClickedUuid = lastClickedUuid
                            this.onSelectRailGroup = { uuid ->
                                activeRailGroupUUID = uuid
                                selectedUUIDs = setOf(uuid)
                                lastClickedUuid = uuid
                            }
                            this.onToggleSelect = { toggleSelect(it) }
                            this.onRangeSelect = { from, to -> rangeSelect(from, to) }
                            this.onCreateFolder = { parentUuid -> createFolder(parentUuid) }
                            this.onRenameFolder = { folder, newName -> renameFolder(folder, newName) }
                            this.onDeleteFolder = { folder -> deleteFolder(folder) }
                            this.onMove = move
                        }
                    } else {
                        List {
                            dense = true
                            disablePadding = true
                            searchResult.sortedBy { it.name }.forEach { rg ->
                                RailGroupNodeComponent {
                                    selected = rg.uuid == activeRailGroupUUID
                                    onClick = { _ -> activeRailGroupUUID = rg.uuid }
                                    name = rg.name
                                    count = rg.railPosList.size
                                    key = Key(rg.uuid.toString())
                                }
                            }
                        }
                    }
                }
            }
            Box {
                sx {
                    width = 25.pct
                    background = Color("silver")
                    paddingInline = 16.px
                    overflowY = Auto.auto
                }
                h1 {
                    +"Detail"
                }
                activeRailGroup?.let {
                    RailGroupDetail {
                        key = Key(it.uuid.toString())
                        this.railGroup = it
                        this.deleteRailGroup = { deleteRailGroup(it) }
                        this.selectedRails = selectedRails
                        this.folders = folders
                        this.onSave = onSave
                    }
                }
            }
        }
    }

    Global {
        styles {
            selectedRails.forEach {
                "g#rail\\,${it.x}\\,${it.y}\\,${it.z}" {
                    set(CustomPropertyName("stroke"), "lightblue")
                }
            }
        }
    }
}
