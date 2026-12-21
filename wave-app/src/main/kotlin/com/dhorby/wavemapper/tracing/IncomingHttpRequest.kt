package com.dhorby.wavemapper.tracing

import org.http4k.core.Uri
import org.http4k.events.Event

data class IncomingHttpRequest(
    val uri: Uri,
    val status: Int,
    val duration: Long,
) : Event
