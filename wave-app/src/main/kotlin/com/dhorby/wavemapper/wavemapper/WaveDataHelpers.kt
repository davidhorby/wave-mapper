package com.dhorby.wavemapper.wavemapper

import com.dhorby.wavemapper.model.GeoLocation
import com.dhorby.wavemapper.model.Location
import com.dhorby.wavemapper.model.PieceLocation
import com.dhorby.wavemapper.model.PieceType

fun sailMove(geoLocation: GeoLocation): GeoLocation =
    GeoLocation(
        geoLocation.lat + (0..5).random().toDouble(),
        geoLocation.lon + (0..10).random().toDouble(),
    )

fun MutableList<Location>.withAddedShark(): MutableList<Location> {
    this.add(
        PieceLocation(
            id = "1234",
            name = "Susan",
            geoLocation = GeoLocation(lat = 53.506397, lon = 0.928163),
            pieceType = PieceType.SHARK,
        ),
    )
    this.add(
        PieceLocation(
            id = "12345",
            name = "Alan",
            geoLocation = GeoLocation(lat = 51.108184, lon = -5.016133),
            pieceType = PieceType.SHARK,
        ),
    )
    return this
}

fun Float.mapWaveHeightToIcon(): String =
    when {
        this > 0.0 && this <= 0.4 -> "verysmall"
        this > 0.4 && this <= 0.8 -> "small"
        this > 0.8 && this <= 1.0 -> "medium"
        this > 1.0 && this <= 3.0 -> "big"
        this >= 3.0 -> "verybig"
        else -> "notavailable"
    }
