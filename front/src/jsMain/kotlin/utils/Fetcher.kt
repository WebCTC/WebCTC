package utils

import client
import io.ktor.client.call.*
import io.ktor.client.request.*
import js.coroutines.awaitCancellation
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import react.StateInstance
import react.useEffect
import react.useState

inline fun <reified R : Any> useData(url: String?, notFound: () -> Unit = {}): StateInstance<R?> {
    val stateInstance = useState<R>()
    val (data, setData) = stateInstance
    useEffect(url) {
        if (url.isNullOrEmpty()) {
            setData { null }
            return@useEffect
        }
        var ignore = false
        MainScope().launch {
            val res: R = client.get(url).body()
            if (ignore) return@launch
            setData { res }
        }
        awaitCancellation {
            ignore = true
        }
    }
    return stateInstance
}

fun useAction(block: suspend () -> Unit): () -> Unit =
    { MainScope().launch { block() } }

fun <P> useAction(block: suspend (P) -> Unit): (P) -> Unit =
    { param -> MainScope().launch { block(param) } }

fun <P1, P2> useAction(block: suspend (P1, P2) -> Unit): (P1, P2) -> Unit =
    { p1, p2 -> MainScope().launch { block(p1, p2) } }
