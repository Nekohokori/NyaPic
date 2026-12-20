package com.nyapic.core.data

object NativeBridge {
    init {
        System.loadLibrary("nyapic_ffi")
    }

    external fun call(request: String): String
}
