package com.openbubbles.openpigeon.skeeball

internal object SkeeballNativePhysics {
    init {
        System.loadLibrary("openbubblesextension")
    }

    external fun rollBall(
        rings: FloatArray,
        velocityX: Float,
        velocityZ: Float,
        version: Int,
    ): FloatArray?
}
