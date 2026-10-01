// The Kotlin side's handle on the audio engine. Every object lives behind a jlong
// handle owned by a Kotlin wrapper (see audio/NativeAudio.kt), which releases it.
#include <jni.h>
#include <cmath>
#include <vector>
#include "exercise_player.h"
#include "pitch_detector.h"
#include "pitch_analyzer.h"

using namespace l2s;

namespace {
ExercisePlayer* player(jlong handle) { return reinterpret_cast<ExercisePlayer*>(handle); }
PitchDetector* detector(jlong handle) { return reinterpret_cast<PitchDetector*>(handle); }
}  // namespace

extern "C" {

// MARK: - Player

JNIEXPORT jlong JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerCreate(JNIEnv*, jobject) {
    return reinterpret_cast<jlong>(new ExercisePlayer());
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerDestroy(JNIEnv*, jobject, jlong handle) {
    delete player(handle);
}

JNIEXPORT jboolean JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerBegin(JNIEnv*, jobject, jlong handle, jint deviceId) {
    return player(handle)->begin(deviceId) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerPause(JNIEnv*, jobject, jlong handle) {
    player(handle)->pauseForBackground();
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerResume(JNIEnv*, jobject, jlong handle) {
    player(handle)->resumeFromBackground();
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerStop(JNIEnv*, jobject, jlong handle) {
    player(handle)->stop();
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerSetInstrument(JNIEnv*, jobject, jlong handle, jint kind) {
    player(handle)->setInstrument(InstrumentKind(kind));
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerSetCustomSample(JNIEnv* env, jobject, jlong handle,
                                                                      jfloatArray samples, jint rate,
                                                                      jdouble baseFrequency) {
    jsize count = env->GetArrayLength(samples);
    std::vector<float> buffer(count);
    env->GetFloatArrayRegion(samples, 0, count, buffer.data());
    player(handle)->setCustomSample(buffer.data(), count, rate, baseFrequency);
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerSetClickMode(JNIEnv*, jobject, jlong handle, jboolean on) {
    player(handle)->setClickMode(on == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerSetClickSample(JNIEnv* env, jobject, jlong handle,
                                                                     jfloatArray samples, jint rate) {
    jsize count = env->GetArrayLength(samples);
    std::vector<float> buffer(count);
    env->GetFloatArrayRegion(samples, 0, count, buffer.data());
    player(handle)->setClickSample(buffer.data(), count, rate);
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerSchedule(JNIEnv* env, jobject, jlong handle,
                                                               jdoubleArray seconds, jintArray pitches,
                                                               jbooleanArray ons, jdouble finishSeconds) {
    jsize count = env->GetArrayLength(seconds);
    std::vector<double> s(count);
    std::vector<jint> p(count);
    std::vector<jboolean> o(count);
    env->GetDoubleArrayRegion(seconds, 0, count, s.data());
    env->GetIntArrayRegion(pitches, 0, count, p.data());
    env->GetBooleanArrayRegion(ons, 0, count, o.data());
    std::vector<ScheduledEvent> events;
    events.reserve(count);
    for (jsize i = 0; i < count; ++i) events.push_back(ScheduledEvent{s[i], 0, p[i], o[i] == JNI_TRUE});
    player(handle)->schedule(events, finishSeconds);
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerCancelAll(JNIEnv*, jobject, jlong handle) {
    player(handle)->cancelAll();
}

/// The beat being heard, or NaN while the clock isn't anchored.
JNIEXPORT jdouble JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerCurrentBeat(JNIEnv*, jobject, jlong handle,
                                                                  jdouble bpm, jdouble leadIn) {
    double beat = 0;
    return player(handle)->currentBeat(bpm, leadIn, &beat) ? beat : NAN;
}

JNIEXPORT jdouble JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerBeatForTime(JNIEnv*, jobject, jlong handle, jlong timeNs,
                                                                  jdouble bpm, jdouble leadIn) {
    double beat = 0;
    return player(handle)->beatForTime(timeNs, bpm, leadIn, &beat) ? beat : NAN;
}

JNIEXPORT jboolean JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_playerPollFinished(JNIEnv*, jobject, jlong handle) {
    return player(handle)->pollFinished() ? JNI_TRUE : JNI_FALSE;
}

// MARK: - Pitch detector

JNIEXPORT jlong JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorCreate(JNIEnv*, jobject) {
    return reinterpret_cast<jlong>(new PitchDetector());
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorDestroy(JNIEnv*, jobject, jlong handle) {
    delete detector(handle);
}

JNIEXPORT jboolean JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorStart(JNIEnv*, jobject, jlong handle, jint deviceId,
                                                              jint detection, jboolean lowLatency) {
    return detector(handle)->start(deviceId, PitchDetection(detection), lowLatency == JNI_TRUE)
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorStop(JNIEnv*, jobject, jlong handle) {
    detector(handle)->stop();
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorUse(JNIEnv*, jobject, jlong handle, jint detection) {
    detector(handle)->use(PitchDetection(detection));
}

JNIEXPORT jdouble JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorPitch(JNIEnv*, jobject, jlong handle) {
    return detector(handle)->currentPitch();
}

JNIEXPORT jboolean JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorHasReceivedAudio(JNIEnv*, jobject, jlong handle) {
    return detector(handle)->hasReceivedAudio() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorSetDetectClaps(JNIEnv*, jobject, jlong handle, jboolean on) {
    detector(handle)->setDetectClaps(on == JNI_TRUE);
}

JNIEXPORT jlongArray JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_detectorDrainClaps(JNIEnv* env, jobject, jlong handle) {
    std::vector<int64_t> claps = detector(handle)->drainClaps();
    jlongArray result = env->NewLongArray(jsize(claps.size()));
    if (!claps.empty()) {
        std::vector<jlong> values(claps.begin(), claps.end());
        env->SetLongArrayRegion(result, 0, jsize(values.size()), values.data());
    }
    return result;
}

// MARK: - Offline analysis (tests and the vocal-range check)

/// Runs the analyzer over a buffer and returns the pitch after every hop of
/// `hopSamples` (NaN where nothing was found).
JNIEXPORT jdoubleArray JNICALL
Java_net_youcansing_learn2sing_audio_NativeAudio_analyzeBuffer(JNIEnv* env, jobject, jfloatArray samples,
                                                               jint sampleRate, jint detection, jint hopSamples) {
    jsize count = env->GetArrayLength(samples);
    std::vector<float> buffer(count);
    env->GetFloatArrayRegion(samples, 0, count, buffer.data());
    PitchAnalyzer analyzer(sampleRate, PitchDetection(detection));
    std::vector<jdouble> out;
    for (jsize i = 0; i < count; i += hopSamples) {
        int n = std::min<int>(hopSamples, count - i);
        analyzer.process(buffer.data() + i, n);
        out.push_back(analyzer.pitch());
    }
    jdoubleArray result = env->NewDoubleArray(jsize(out.size()));
    env->SetDoubleArrayRegion(result, 0, jsize(out.size()), out.data());
    return result;
}

}  // extern "C"
