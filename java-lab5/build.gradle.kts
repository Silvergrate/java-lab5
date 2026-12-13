import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    java
    application
    alias(libs.plugins.kotlin.jvm)
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
        freeCompilerArgs.add("-Xjspecify-annotations=strict")
    }
}

application {
    mainClass.set("ua.kpi.comsys.java.HybridApp")
}

dependencies {
    implementation(libs.jspecify)
    implementation(libs.coroutines.core)
    implementation(libs.coroutines.jdk8)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.named<JavaExec>("run") {
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
}

tasks.test {
    useJUnitPlatform()
}

// IntelliJ IDEA runs the main class via the Gradle run task.
listOf("startScripts", "distTar", "distZip", "installDist").forEach { taskName ->
    tasks.named(taskName) {
        enabled = false
    }
}
