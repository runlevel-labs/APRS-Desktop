import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import java.util.Properties

plugins {
    kotlin("jvm") version "2.4.21"
    application
}

group = "runlevel.aprs"
val versionFile = layout.projectDirectory.file("gradle/version.properties")
val applicationVersion = Properties().apply {
    versionFile.asFile.inputStream().use(::load)
}.getProperty("version")
version = applicationVersion

tasks.distZip { archiveClassifier.set("Public") }
tasks.distTar { archiveClassifier.set("Public") }

tasks.processResources {
    inputs.property("applicationVersion", applicationVersion)
    from(versionFile)
    filesMatching("web/index.html") {
        filter { line -> line.replace("@APP_VERSION@", applicationVersion) }
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":aprs-decoder"))
    implementation("io.ktor:ktor-server-cio-jvm:3.6.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    runtimeOnly("org.slf4j:slf4j-jdk14:2.0.20")

    testImplementation("org.junit.jupiter:junit-jupiter-api:5.14.4")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.14.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.14.4")
}

application {
    mainClass = "runlevel.aprs.MainKt"
}

tasks.test {
    useJUnitPlatform()
}

tasks.check {
    dependsOn(":aprs-decoder:check")
}

val distributionNotices = copySpec {
    from("LICENSE", "NOTICE", "THIRD_PARTY_LICENSES", "THIRD-PARTY.md")
    from("licenses") { into("licenses") }
    from("src/main/resources/web/vendor/leaflet/LICENSE") {
        into("licenses")
        rename { "leaflet-LICENSE.txt" }
    }
}

distributions {
    main {
        contents { with(distributionNotices) }
    }
}

tasks.register<Sync>("stageWindowsApp") {
    group = "distribution"
    description = "Prepares the application classpath and notices for the portable Windows package."
    into(layout.buildDirectory.dir("windows/staging"))
    into("app-input") {
        from(tasks.jar)
        from(configurations.runtimeClasspath)
    }
    into("notices") {
        with(distributionNotices)
        from("packaging/windows/TEMURIN-RUNTIME.md") { into("licenses") }
    }
}

tasks.register("dependencyInventory") {
    group = "verification"
    description = "Lists resolved module coordinates for license review."

    val scopes = mapOf(
        "runtime" to listOf(configurations.runtimeClasspath.get(), configurations.compileClasspath.get()),
        "test" to listOf(configurations.testRuntimeClasspath.get(), configurations.testCompileClasspath.get()),
        "build" to listOf(buildscript.configurations.getByName("classpath")) + listOf(
            "kotlinCompilerClasspath",
            "kotlinBuildToolsApiClasspath",
            "kotlinCompilerPluginClasspathMain",
            "kotlinCompilerPluginClasspathTest",
        ).map { configurations.getByName(it) },
    )
    doLast {
        for ((scope, classpaths) in scopes) {
            val modules = classpaths.flatMap { classpath ->
                classpath.incoming.resolutionResult.allComponents.mapNotNull { module ->
                    (module.id as? ModuleComponentIdentifier)?.displayName
                }
            }.toSortedSet()
            for (module in modules) println("$scope $module")
        }
    }
}
