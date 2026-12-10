// Go2D root build script.
//
// The engine is split into three pure-KVM modules (:core, :engine, :tools) that
// compile and unit-test on a desktop JVM, plus :app which is the Android Studio
// editor. The JVM modules can be verified without an Android SDK by running
// ./build-core.sh (see docs/BUILDING.md).

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.android.application) apply false
}

allprojects {
    group = "com.go2d"
    version = "0.1.0"
}

tasks.register("clean", Delete::class) {
    delete(rootProject.layout.buildDirectory)
}
