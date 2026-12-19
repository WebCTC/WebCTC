package org.webctc.stream

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.net.URLClassLoader
import javax.script.ScriptEngine
import kotlin.reflect.KClass

class PackagedServerTest : FunSpec({
    test("shaded Koin resolves the server graph on Java 8 and closes each application independently") {
        System.getProperty("java.specification.version") shouldBe "1.8"
        withShadedServer { loader ->
            val composition = loader.loadClass("org.webctc.bootstrap.ServerApplicationKt")
            val savedData = loader.loadClass("org.webctc.adapter.minecraft.storage.WebCTCSavedData")
            val loginKeys = loader.loadClass("org.webctc.application.service.PlayerLoginKeys")
            val create = composition.getMethod("serverApplication", savedData, loginKeys)
            val routes = composition.getMethod("serverRoutes", create.returnType)
            val close = create.returnType.getMethod("close")
            val savedDataConstructor = savedData.constructors.single()
            fun start(): Triple<Any, Any, Any> {
                val worldData = savedDataConstructor.newInstance(*savedDataConstructor.parameterTypes.map {
                    it.getConstructor(String::class.java).newInstance("packaged-test")
                }.toTypedArray())
                val keys = loginKeys.getConstructor().newInstance()
                return Triple(create.invoke(null, worldData, keys), worldData, keys)
            }
            fun routeMap(application: Any) = routes.invoke(null, application) as Map<*, *>

            fun binding(application: Any, type: Class<*>): Any {
                val koin = application.javaClass.getMethod("getKoin").invoke(application)
                val get = koin.javaClass.methods.single {
                    it.name == "get" && it.parameterTypes.firstOrNull() == KClass::class.java
                }
                return get.invoke(koin, type.kotlin, null, null)
            }

            val (first, firstData, firstKeys) = start()
            val (second, secondData, secondKeys) = start()
            try {
                val dispatcher = loader.loadClass("org.webctc.adapter.minecraft.ServerTickDispatcher")
                val dispatcherPort = dispatcher.superclass
                val streams = loader.loadClass("org.webctc.application.service.WorldStateStreams")
                val feed = loader.loadClass("org.webctc.application.port.StateFeed")
                (binding(first, savedData) === firstData) shouldBe true
                (binding(first, loginKeys) === firstKeys) shouldBe true
                (binding(second, savedData) === secondData) shouldBe true
                (binding(second, loginKeys) === secondKeys) shouldBe true
                (binding(first, dispatcherPort) === binding(first, dispatcher)) shouldBe true
                (binding(first, feed) === binding(first, streams)) shouldBe true
                (binding(first, streams) === binding(second, streams)) shouldBe false
                routeMap(first).keys shouldBe setOf(
                    "/", "/api", "/api/formations", "/api/trains", "/api/rails", "/api/signals",
                    "/api/waypoints", "/api/railgroups", "/api/tecons", "/auth", "/graphql",
                )
                (routeMap(first)["/graphql"] === routeMap(second)["/graphql"]) shouldBe false
                close.invoke(first)
                shouldThrow<InvocationTargetException> { routeMap(first) }
                routeMap(second).containsKey("/graphql") shouldBe true
            } finally {
                close.invoke(first)
                close.invoke(second)
            }
        }
    }

    test("shaded jar preserves the 34 Nashorn static entry points and Java.type dispatch") {
        withShadedServer { loader ->
            staticApi.forEach { (name, expected) ->
                val actual = loader.loadClass(name).declaredMethods.filter { method ->
                    Modifier.isPublic(method.modifiers) && Modifier.isStatic(method.modifiers) && !method.isSynthetic
                }.map { method ->
                    method.name + method.parameterTypes.joinToString(",", "(", ")") { it.name } + ":" + method.returnType.name
                }.toSet()
                actual shouldBe expected.lines().map(String::trim).filter(String::isNotEmpty).toSet()
            }
            val factory = Class.forName("jdk.nashorn.api.scripting.NashornScriptEngineFactory")
            val engine = factory.getMethod("getScriptEngine", ClassLoader::class.java)
                .invoke(factory.getConstructor().newInstance(), loader) as ScriptEngine
            engine.eval(
                """
                var Groups = Java.type('org.webctc.railgroup.RailGroupData');
                var TeCons = Java.type('org.webctc.webctcex.utils.TeConManager');
                var id = '00000000-0000-0000-0000-000000000001';
                Groups.isLocked(id) === false && TeCons.getTeCon(id) === null;
                """.trimIndent(),
            ) shouldBe true
        }
    }
})

private fun withShadedServer(use: (ClassLoader) -> Unit) {
    val jar = File(requireNotNull(System.getProperty("webctc.shadedJar")))
    val parent = requireNotNull(PackagedServerTest::class.java.classLoader)
    object : URLClassLoader(arrayOf(jar.toURI().toURL()), parent) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (!name.startsWith("org.webctc.")) return super.loadClass(name, resolve)
            return synchronized(getClassLoadingLock(name)) {
                (findLoadedClass(name) ?: findClass(name)).also { if (resolve) resolveClass(it) }
            }
        }
    }.use(use)
}

private val staticApi = mapOf(
    "org.webctc.railgroup.RailGroupData" to """
        setSignal(java.lang.String,int):void
        isTrainOnRail(java.lang.String):boolean
        hasReleaseFlag(java.lang.String):boolean
        reserve([Ljava.lang.String;,java.lang.String):boolean
        release([Ljava.lang.String;,java.lang.String):void
        unsafeRelease(java.lang.String):void
        unsafeRelease([Ljava.lang.String;):void
        isLocked(java.lang.String):boolean
        isLocked(java.lang.String,java.lang.String):boolean
        isLocked([Ljava.lang.String;,java.lang.String):boolean
        isReserved(java.lang.String):boolean
        isReserved(java.lang.String,java.lang.String):boolean
        isReserved([Ljava.lang.String;,java.lang.String):boolean
        isTurning(java.lang.String):boolean
        getReservedKey(java.lang.String):java.lang.String
    """,
    "org.webctc.webctcex.utils.RailGroupManager" to """
        setSignal(java.lang.String,int):void
        isTrainOnRail(java.lang.String):boolean
        reserve([Ljava.lang.String;,java.lang.String):boolean
        release([Ljava.lang.String;,java.lang.String):void
        unsafeRelease(java.lang.String):void
        unsafeRelease([Ljava.lang.String;):void
        isReserved(java.lang.String,java.lang.String):boolean
        isReserved([Ljava.lang.String;,java.lang.String):boolean
        isLocked(java.lang.String,java.lang.String):boolean
        isLocked([Ljava.lang.String;,java.lang.String):boolean
        isConverting(java.lang.String):boolean
        isTurning(java.lang.String):boolean
        isConverting(int,int,int):boolean
        isTurning(int,int,int):boolean
        getTrainName(java.lang.String):java.lang.String
    """,
    "org.webctc.webctcex.utils.TeConManager" to """
        getTeCon(java.lang.String):org.webctc.common.types.tecon.TeCon
        getRuntimeState(java.lang.String):org.webctc.common.types.tecon.TeConRuntimeState
        operate(java.lang.String,org.webctc.common.types.tecon.TeConOperateRequest):org.webctc.common.types.tecon.TeConOperateResponse
    """,
    "org.webctc.utils.TimerFunc" to """
        scheduleRun(kotlin.jvm.functions.Function0,long):void
    """,
)
