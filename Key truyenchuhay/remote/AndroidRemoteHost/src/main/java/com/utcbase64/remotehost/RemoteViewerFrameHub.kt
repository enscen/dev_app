package com.utcbase64.remotehost

import java.util.concurrent.CopyOnWriteArraySet

object RemoteViewerFrameHub {
    private val listeners = CopyOnWriteArraySet<(ByteArray) -> Unit>()
    @Volatile private var latestFrame: ByteArray? = null

    fun addListener(listener: (ByteArray) -> Unit) {
        listeners.add(listener)
        latestFrame?.let { listener(it) }
    }

    fun removeListener(listener: (ByteArray) -> Unit) {
        listeners.remove(listener)
    }

    fun publish(frame: ByteArray) {
        latestFrame = frame
        listeners.forEach { it(frame) }
    }

    fun clear() {
        latestFrame = null
    }
}
