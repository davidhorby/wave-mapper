package com.dhorby.wavemapper.wavemapper

fun Float.mapWaveHeightToIcon(): String =
    when {
        this > 0.0 && this <= 0.4 -> "verysmall"
        this > 0.4 && this <= 0.8 -> "small"
        this > 0.8 && this <= 1.0 -> "medium"
        this > 1.0 && this <= 3.0 -> "big"
        this >= 3.0 -> "verybig"
        else -> "notavailable"
    }
