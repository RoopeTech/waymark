package com.waymark.meshcore.transport

import com.waymark.meshcore.model.ConnectionState
import com.waymark.meshcore.model.TransportType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface MeshTransport {
    val type: TransportType
    val connectionState: StateFlow<ConnectionState>
    val incomingFrames: Flow<ByteArray>
    val statusMessage: StateFlow<String?>

    suspend fun connect(): Boolean
    suspend fun sendFrame(frame: ByteArray): Boolean
    suspend fun disconnect()
}
