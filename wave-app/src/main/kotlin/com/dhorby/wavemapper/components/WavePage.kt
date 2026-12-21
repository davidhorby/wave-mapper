package com.dhorby.wavemapper.components

import org.http4k.template.ViewModel

data class WavePage(
    val waveData: String,
    val mapsApiKey: String,
    val template: String,
) : ViewModel {
    override fun template(): String = template
}
