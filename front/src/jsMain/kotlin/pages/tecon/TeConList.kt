package pages.tecon

import org.webctc.front.graphql.CreateTeConMutation
import utils.useTeCons
import utils.executeMutation
import components.Header
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import mui.icons.material.Edit
import mui.material.*
import mui.system.Breakpoint
import mui.system.sx
import org.webctc.common.types.tecon.TeCon
import react.FC
import react.ReactNode
import react.create
import react.dom.html.ReactHTML.h1
import tanstack.react.router.useNavigate
import tanstack.router.core.RoutePath
import web.cssom.px

val TeConList = FC {
    val teconList by useTeCons()
    val navigate = useNavigate()

    CssBaseline {}
    Header {}
    Container {
        maxWidth = Breakpoint.md
        Card {
            sx {
                padding = 16.px
            }
            h1 {
                +"TeCon List"
            }

            Box {
                Button {
                    +"Add"
                    variant = ButtonVariant.outlined
                    onClick = {
                        MainScope().launch {
                            val new = executeMutation(CreateTeConMutation()).createTeCon
                            navigate { to = RoutePath("edit/${new.uuid}") }
                        }
                    }
                }
            }

            Paper {
                List {
                    teconList.sortedBy { it.name }.forEach { tecon ->
                        ListItem {
                            disablePadding = true
                            secondaryAction = IconButton.create {
                                Edit {}
                                onClick = { navigate { to = RoutePath("edit/${tecon.uuid}") } }
                            }
                            ListItemButton {
                                ListItemText { primary = ReactNode(tecon.name) }
                                onClick = { navigate { to = RoutePath("view/${tecon.uuid}") } }
                            }
                        }
                    }
                }
            }
        }
    }
}