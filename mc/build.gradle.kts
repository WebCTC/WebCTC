import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    java
    `java-library`
    kotlin("jvm")
    kotlin("plugin.serialization")
    id("com.google.devtools.ksp")
    id("io.insert-koin.compiler.plugin") version "1.2.1"
    id("com.gtnewhorizons.gtnhconvention")
}

// RetroFuturaGradle already provides the official Forge Maven, including legacy Scala jars.
repositories.findByName("OvermindDL1 Forge repo mirror")?.let { repositories.remove(it) }

ksp {
    // The processor resolves its compiler dependencies separately from the Java 8 server runtime.
    arg("apolloService", "webctc")
    arg("apolloPackageName", "org.webctc.adapter.graphql.generated")
}

val generatedGraphqlSchema = layout.buildDirectory.file("generated/ksp/main/resources/webctcSchema.graphqls")
val graphqlSchemaSnapshot = rootProject.layout.projectDirectory.file("schema/webctc.graphqls")
val updateGraphqlSchemaCommand = "./gradlew :mc:updateGraphqlSchema"

fun readGraphqlSchema(file: File): String = file.readText().replace("\r\n", "\n")

fun readGeneratedGraphqlSchema(file: File): String {
    if (!file.isFile) {
        throw GradleException("KSP did not generate ${file.name}. Run ./gradlew :mc:kspKotlin --rerun and check the KSP output.")
    }
    return readGraphqlSchema(file)
}

val updateGraphqlSchema by tasks.registering {
    group = "build"
    description = "Updates the checked-in GraphQL SDL snapshot from KSP."
    dependsOn("kspKotlin")
    inputs.files(generatedGraphqlSchema)
    outputs.file(graphqlSchemaSnapshot)

    doLast {
        val sdl = readGeneratedGraphqlSchema(generatedGraphqlSchema.get().asFile)
        val snapshot = graphqlSchemaSnapshot.asFile
        snapshot.parentFile.mkdirs()
        snapshot.writeText(sdl)
    }
}

tasks.register("checkGraphqlSchema") {
    group = "verification"
    description = "Checks that the GraphQL SDL snapshot matches the current KSP output."
    dependsOn("kspKotlin")
    mustRunAfter(updateGraphqlSchema)
    inputs.files(generatedGraphqlSchema, graphqlSchemaSnapshot)

    doLast {
        val sdl = readGeneratedGraphqlSchema(generatedGraphqlSchema.get().asFile)
        val snapshot = graphqlSchemaSnapshot.asFile
        if (!snapshot.isFile || readGraphqlSchema(snapshot) != sdl) {
            throw GradleException("schema/webctc.graphqls is missing or differs from the generated SDL. Run $updateGraphqlSchemaCommand and commit the updated snapshot.")
        }
    }
}

val apolloExecutionSources by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    apolloExecutionSources("com.apollographql.execution:apollo-execution-runtime-jvm:0.1.2:sources")
}

// Apollo publishes the resolver DSL as Java 17 bytecode. Compile the official sources needed
// by the generated bindings with the mod's Java 8 target and its pinned Apollo execution engine.
val prepareApolloExecutionSources by tasks.registering(Sync::class) {
    from({ zipTree(apolloExecutionSources.singleFile) }) {
        include(
            "commonMain/com/apollographql/execution/CompositeResolver.kt",
            "commonMain/com/apollographql/execution/annotation/GraphQL*.kt",
        )
        eachFile { path = path.removePrefix("commonMain/") }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("generated/sources/apolloExecution"))
}

kotlin.sourceSets.named("main") {
    kotlin.srcDir(prepareApolloExecutionSources)
}

val minecraftVersion = "1.7.10-10.13.4.1614-1.7.10"

group = "org.webctc"
version = "1.7.10-SNAPSHOT"

val sourcesJar by tasks.named<Jar>("sourcesJar") {
    from(sourceSets["main"].allSource)
    archiveClassifier.set("sources")
}

val commonKotlin = project(":common").extensions.getByType<KotlinMultiplatformExtension>()
val commonJvmMain = commonKotlin.targets.getByName("jvm").compilations.getByName("main")
val commonSourceRoot = project(":common").layout.projectDirectory.dir("src/commonMain/kotlin")
val frontProductionExecutable = project(":front").layout.buildDirectory.dir("dist/js/productionExecutable")
val generatedOpenApi = layout.buildDirectory.file("generated/openapi/openapi.json")
evaluationDependsOn(":openapi-gen")

fun CopySpec.fromFrontendAssets() {
    from(frontProductionExecutable) {
        include("front.js", "index.html")
        into("assets/webctc/html")
    }
}

fun CopySpec.fromRootDocs() {
    from(rootDir) {
        include("README.md", "LICENSE")
    }
}

fun CopySpec.fromOpenApiAssets() {
    from(generatedOpenApi) {
        into("assets/webctc/html")
    }
}

val openApiGenProject = project(":openapi-gen")

val generateOpenApi by tasks.registering(JavaExec::class) {
    dependsOn(openApiGenProject.tasks.named("classes"))
    classpath(
        openApiGenProject.layout.buildDirectory.dir("classes/kotlin/main"),
        openApiGenProject.layout.buildDirectory.dir("resources/main"),
        openApiGenProject.configurations.named("runtimeClasspath")
    )
    mainClass.set("org.webctc.openapi.gen.OpenApiGeneratorKt")
    args(
        layout.projectDirectory.dir("src/main/kotlin").asFile.absolutePath,
        layout.projectDirectory.file("src/main/kotlin/org/webctc/bootstrap/ServerApplication.kt").asFile.absolutePath,
        generatedOpenApi.get().asFile.absolutePath,
        commonSourceRoot.asFile.absolutePath,
        layout.projectDirectory.dir("src/main/kotlin").asFile.absolutePath,
    )
    inputs.dir(layout.projectDirectory.dir("src/main/kotlin"))
    inputs.dir(commonSourceRoot)
    outputs.file(generatedOpenApi)
}

tasks.withType<Jar>().configureEach {
    exclude("module-info.class")
    exclude("META-INF/versions/**")
}

tasks.jar {
    dependsOn(":front:build")
    dependsOn(generateOpenApi)

    destinationDirectory.set(File(parent!!.buildDir, "libs"))

    duplicatesStrategy = DuplicatesStrategy.INCLUDE

    fromRootDocs()
    fromFrontendAssets()
    fromOpenApiAssets()
}

val shadedMod = tasks.named<ShadowJar>("shadowJar") {
    dependsOn(":front:build")
    dependsOn(generateOpenApi)
    dependsOn(project(":common").tasks.named("jvmMainClasses"))
    from(commonJvmMain.output.allOutputs)
    fromRootDocs()
    fromFrontendAssets()
    fromOpenApiAssets()
    relocate("org.koin", "org.webctc.shadow.org.koin")
    relocate("com.apollographql.execution", "org.webctc.shadow.com.apollographql.execution")

    minimize {
        // Apollo's JSON readers and writers are needed at runtime by the generated bindings.
        exclude(dependency("com.apollographql.apollo:.*:.*"))
        exclude(dependency("io.insert-koin:.*:.*"))
        exclude(dependency("co.touchlab:.*:.*"))
    }

    dependencies {
        exclude(dependency("org.jetbrains.kotlin:.*:.*"))
    }
}

tasks.test {
    useJUnitPlatform()
    val shadedJar = shadedMod.flatMap { it.archiveFile }
    val testedJar = providers.gradleProperty("webctcTestJar").orNull?.let(rootProject::file)
        ?: shadedJar.get().asFile
    inputs.file(shadedJar)
    inputs.file(testedJar)
    mustRunAfter("reobfJar")
    systemProperty("webctc.shadedJar", testedJar.absolutePath)
}

tasks.register<Jar>("slimJar") {
    dependsOn(tasks.classes)
    archiveClassifier.set("slim")
    from(sourceSets.main.get().output)

    from(rootDir) {
        include("README.md")
        include("LICENCE")
    }
}

tasks.assemble {
    dependsOn("slimJar")
}

artifacts {
    add("archives", tasks.named("slimJar"))
}

kotlin {
    compilerOptions {
        optIn.add("kotlin.uuid.ExperimentalUuidApi")
        jvmTarget.set(JvmTarget.JVM_1_8)
    }
}
