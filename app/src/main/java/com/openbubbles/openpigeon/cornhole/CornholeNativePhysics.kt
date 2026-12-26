package com.openbubbles.openpigeon.cornhole

internal object CornholeNativePhysics {
    init {
        System.loadLibrary("openbubblesextension")
    }

    external fun throwBag(
        bags: FloatArray,
        velocityX: Float,
        velocityZ: Float,
        version: Int,
    ): FloatArray?
}
