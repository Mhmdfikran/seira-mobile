import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
    id("org.gradle.test-retry")
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // api: :app consumes CompanionJson / StateFlow / Session types directly
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    api("com.squareup.okhttp3:okhttp:4.12.0")
    // HPKE for the credential card. Lightweight API only: no JCA provider is registered.
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")

    testImplementation(kotlin("test"))
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

sourceSets.test {
    resources.srcDir(rootProject.projectDir.resolve("../ios/Tests/CompanionCoreTests/Fixtures"))
}

tasks.test {
    useJUnitPlatform()
}

// A shared CI runner can stall a test past any fixed wait. CI runs a failed
// test again, up to two times. A test that fails on each attempt still fails
// the build. Local runs never retry, so a new flaky test shows up here first.
tasks.withType<Test>().configureEach {
    retry {
        if (providers.environmentVariable("CI").orNull == "true") {
            maxRetries.set(2)
            maxFailures.set(10)
        }
        failOnPassedAfterRetry.set(false)
    }
}
