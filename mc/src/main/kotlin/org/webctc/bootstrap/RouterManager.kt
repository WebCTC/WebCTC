package org.webctc.bootstrap

import org.webctc.adapter.http.AbstractRouter

class RouterManager {
    companion object {
        val routerMap = mutableMapOf<String, AbstractRouter>()

        fun registerRouter(path: String, router: AbstractRouter) {
            routerMap[path] = router
        }
    }
}