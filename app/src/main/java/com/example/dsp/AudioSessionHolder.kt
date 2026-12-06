package com.example.dsp

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared runtime coordinator holding the active ExoPlayer / StemAudioTrack session ID,
 * DspEngine, and AudioVisualizerController so foreground Service and ViewModel stay synchronized.
 */
object AudioSessionHolder {

    @Volatile
    private var dspEngine: DspEngine? = null

    @Volatile
    private var visualizerController: AudioVisualizerController? = null

    private val _activeSessionId = MutableStateFlow(0)
    val activeSessionId: StateFlow<Int> = _activeSessionId.asStateFlow()

    @Synchronized
    fun ensureInitialized(context: Context): Pair<DspEngine, AudioVisualizerController> {
        val dsp = dspEngine ?: DspEngine().also { dspEngine = it }
        val vis = visualizerController ?: AudioVisualizerController(context.applicationContext).also {
            visualizerController = it
        }
        return dsp to vis
    }

    fun getDspEngine(context: Context): DspEngine = ensureInitialized(context).first

    fun getVisualizerController(context: Context): AudioVisualizerController =
        ensureInitialized(context).second

    fun onSessionIdUpdated(context: Context, sessionId: Int) {
        if (sessionId <= 0) return
        _activeSessionId.value = sessionId
        val (dsp, vis) = ensureInitialized(context)
        dsp.attachToSession(sessionId)
        vis.attachToSession(sessionId)
    }
}
