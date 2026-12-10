// Go2D root build script.
//
// The engine is split into three pure-KVM modules (:core, :engine, :tools) that
// compile and unit-test on a desktop JVM, plus :app which is the Android Studio
// editor. The JVM modules can be verified without an Android SDK by running
// ./build-core.sh (see docs/BUILDING.md).

// Only the Android plugin is declared here. The Kotlin plugins are applied by
// the individual modules: declaring both `kotlin-jvm` and `kotlin-android` in
// the root puts the Kotlin Gradle Plugin on the root classpath, and Gradle then
// rejects the subproject request for `kotlin-android` with
// "already on the classpath with an unknown version".
plugins {
    alias(libs.plugins.android.application) apply false
}

allprojects {
    group = "com.go2d"
    version = "0.1.0"
}

tasks.register("clean", Delete::class) {
    delete(rootProject.layout.buildDirectory)
}
