// Go2D root build script.
//
// Modules are split so that everything that can be platform-independent lives in
// :core / :testkit and can be compiled and unit-tested on a plain JVM.
// LibGDX / Box2D / Android backed modules (:render, :physics, :audio, :assets,
// :runtime, :editor, :app) follow the standard Android/Gradle toolchain.

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

allprojects {
    group = "io.go2d"
    version = "0.1.0"
}

subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            allWarningsAsErrors.set(false)
            freeCompilerArgs.add("-opt-in=kotlin.RequiresOptIn")
        }
    }
}
