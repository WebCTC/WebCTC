package org.webctc.stream

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.net.URLClassLoader

class PackagedGraphQLTest : FunSpec({
    test("shaded jar parses requests and serializes responses") {
        val jar = File(requireNotNull(System.getProperty("webctc.shadedJar")))
        val kotlinStdlib = Unit::class.java.protectionDomain.codeSource.location
        URLClassLoader(arrayOf(jar.toURI().toURL(), kotlinStdlib), null).use { loader ->
            val bufferClass = loader.loadClass("org.webctc.shadow.okio.Buffer")
            val sourceClass = loader.loadClass("org.webctc.shadow.okio.BufferedSource")
            val sinkClass = loader.loadClass("org.webctc.shadow.okio.Sink")
            val execution = "org.webctc.shadow.com.apollographql.apollo.execution"
            val parser = loader.loadClass("$execution.GraphQLRequestKt")
            val query = "{ subscriptionService }"

            val input = bufferClass.getConstructor().newInstance()
            bufferClass.getMethod("writeUtf8", String::class.java).invoke(input, """{"query":"$query"}""")
            val request = parser.getMethod("parseAsGraphQLRequest", sourceClass).invoke(null, input)
            val requestClass = loader.loadClass("$execution.GraphQLRequest")
            requestClass.getMethod("getDocument").invoke(requestClass.cast(request)) shouldBe query

            val responseClass = loader.loadClass("$execution.GraphQLResponse")
            val response = responseClass.getConstructor(Any::class.java, List::class.java, Map::class.java)
                .newInstance(mapOf("subscriptionService" to true), null, null)
            val output = bufferClass.getConstructor().newInstance()
            responseClass.getMethod("serialize", sinkClass).invoke(response, output)
            bufferClass.getMethod("readUtf8").invoke(output) shouldBe """{"data":{"subscriptionService":true}}"""
        }
    }
})
