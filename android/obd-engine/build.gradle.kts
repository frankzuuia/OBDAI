import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover)
    alias(libs.plugins.pitest)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

kover {
    reports {
        filters {
            excludes {
                classes("*$\$serializer*")
            }
        }
        verify {
            rule("MinimumLineAndInstructionCoverage") {
                minBound(90)
            }
        }
    }
}

pitest {
    pitestVersion.set(libs.versions.pitestCore.get())
    junit5PluginVersion.set(libs.versions.pitestJunit5.get())
    targetClasses.set(
        listOf(
            "com.frkqr.obdai.engine.fingerprint.*",
            "com.frkqr.obdai.engine.protocol.*",
            "com.frkqr.obdai.engine.physics.*",
            "com.frkqr.obdai.engine.scanner.*",
            "com.frkqr.obdai.engine.clear.*",
            "com.frkqr.obdai.engine.blackbox.*",
            "com.frkqr.obdai.engine.transport.*",
            "com.frkqr.obdai.engine.voice.*"
        )
    )
    excludedClasses.set(
        listOf(
            "*$\$serializer*",
            "*Companion*"
        )
    )
    excludedMethods.set(
        listOf(
            "hashCode",
            "toString",
            "equals",
            "copy",
            "copy\$default"
        )
    )
    targetTests.set(listOf("com.frkqr.obdai.engine.*"))
    threads.set(4)
    timeoutConstInMillis.set(750)
    outputFormats.set(listOf("XML", "HTML"))
    timestampedReports.set(false)
    mutationThreshold.set(85)
    avoidCallsTo.set(
        listOf(
            "kotlin.jvm.internal",
            "kotlin.ResultKt",
            "kotlinx.coroutines",
            "kotlinx.serialization"
        )
    )
}
