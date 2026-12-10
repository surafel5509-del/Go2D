package com.go2d.test

/** Registers every test suite in the JVM pipeline. */
object AllSuites {
    fun registerAll() {
        registerMathTests()
        registerDataTests()
        registerRenderTests()
        registerPhysicsTests()
        registerAnimationTests()
        registerAssetTests()
        registerInputTests()
        registerAudioTests()
        registerScriptTests()
        registerSceneTests()
    }
}
