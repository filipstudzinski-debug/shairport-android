package com.hkfuertes.shairport

import android.os.Bundle

/** The current track, from ReceiverService to PlayerActivity (same process); main thread only. */
object PlayerState {
    var data: Bundle = Bundle.EMPTY
        private set
    var remote: (Int) -> Unit = {}
        private set
    var listener: (() -> Unit)? = null
    var visible = false

    fun publish(data: Bundle, remote: (Int) -> Unit) {
        this.data = data
        this.remote = remote
        listener?.invoke()
    }
}
