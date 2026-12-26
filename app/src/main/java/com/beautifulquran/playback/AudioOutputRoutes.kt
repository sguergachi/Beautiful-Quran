package com.beautifulquran.playback

import android.media.AudioDeviceInfo
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Classic and LE Bluetooth media routes, and Bluetooth hearing aids. */
internal fun isBluetoothAudioOutput(deviceType: Int?): Boolean = when (deviceType) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_BROADCAST -> true
    else -> false
}

/** Actual media routing, including switches between devices that remain connected. */
class AudioOutputRoutes {
    private val handler = Handler(Looper.getMainLooper())
    private val current = MutableStateFlow<Int?>(null)
    val deviceId = current.asStateFlow()
    private var track: AudioTrack? = null
    private val listener = AudioRouting.OnRoutingChangedListener { routing ->
        if (routing === track) refresh(routing)
    }

    /** Watch only the player's current track; stale callbacks cannot change the route. */
    fun attach(audioTrack: AudioTrack) {
        handler.post {
            if (audioTrack.state != AudioTrack.STATE_INITIALIZED) return@post
            track?.removeOnRoutingChangedListener(listener)
            track = audioTrack
            audioTrack.addOnRoutingChangedListener(listener, handler)
            refresh(audioTrack)
        }
    }

    fun detach() {
        handler.post {
            track?.removeOnRoutingChangedListener(listener)
            track = null
        }
    }

    private fun refresh(routing: AudioRouting) {
        routing.routedDevice?.let {
            current.value = it.id
            routedBluetooth = isBluetoothAudioOutput(it.type)
        }
    }

    companion object {
        /**
         * Whether the player's routed output is Bluetooth: devices that are
         * merely connected do not count. The ink clock reads it every poll
         * ([com.beautifulquran.domain.OutputLatency.routeLeadMs]). False until
         * a route is known: the phone's own speaker is the usual first output.
         */
        @Volatile
        var routedBluetooth: Boolean = false
            private set
    }
}
