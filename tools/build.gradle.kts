plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(17)
}

sourceSets {
    main {
        kotlin.srcDirs("src/main/kotlin")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":engine"))
}

application {
    mainClass.set("com.go2d.tools.Go2DToolKt")
}
