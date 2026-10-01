package net.youcansing.learn2sing.audio

/** The JNI surface of the C++ audio core (src/main/cpp): the low-latency synthesiser
 *  that plays the exercises, and the microphone pitch detector. */
object NativeAudio {
    init {
        System.loadLibrary("learn2sing_audio")
    }

    external fun playerCreate(): Long
    external fun playerDestroy(handle: Long)
    external fun playerBegin(handle: Long, deviceId: Int): Boolean
    external fun playerPause(handle: Long)
    external fun playerResume(handle: Long)
    external fun playerStop(handle: Long)
    external fun playerSetInstrument(handle: Long, kind: Int)
    external fun playerSetCustomSample(handle: Long, samples: FloatArray, rate: Int, baseFrequency: Double)
    external fun playerSetClickMode(handle: Long, on: Boolean)
    external fun playerSetClickSample(handle: Long, samples: FloatArray, rate: Int)
    external fun playerSchedule(handle: Long, seconds: DoubleArray, pitches: IntArray, ons: BooleanArray,
                                finishSeconds: Double)
    external fun playerCancelAll(handle: Long)
    /** NaN while the clock isn't anchored. */
    external fun playerCurrentBeat(handle: Long, bpm: Double, leadIn: Double): Double
    external fun playerBeatForTime(handle: Long, timeNs: Long, bpm: Double, leadIn: Double): Double
    external fun playerPollFinished(handle: Long): Boolean

    external fun detectorCreate(): Long
    external fun detectorDestroy(handle: Long)
    external fun detectorStart(handle: Long, deviceId: Int, detection: Int, lowLatency: Boolean): Boolean
    external fun detectorStop(handle: Long)
    external fun detectorUse(handle: Long, detection: Int)
    /** NaN while no pitch is heard. */
    external fun detectorPitch(handle: Long): Double
    external fun detectorHasReceivedAudio(handle: Long): Boolean
    external fun detectorSetDetectClaps(handle: Long, on: Boolean)
    /** Clap onsets since the last call, CLOCK_MONOTONIC ns (System.nanoTime's clock). */
    external fun detectorDrainClaps(handle: Long): LongArray

    /** Runs the pitch analysis over a recording, one estimate per `hop` samples. */
    external fun analyzeBuffer(samples: FloatArray, sampleRate: Int, detection: Int, hop: Int): DoubleArray
}
