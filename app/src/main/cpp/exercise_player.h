// The exercise player: a low-latency Oboe output stream rendering a sample-accurate
// note schedule through the app's own synthesiser (the iOS ExercisePlayer, ported).
//
// The schedule is driven entirely from the audio callback, so note durations never
// drift with UI-thread load. The screen's clock is anchored to the moment sample 0
// of the schedule actually leaves the speaker — read from the stream's presentation
// timestamps — and then runs on the monotonic clock, so the notes scroll smoothly.
// If the audio stalls (a glitch, a route change) and falls behind that clock, the
// schedule is skipped forward to rejoin it, exactly as the iOS player does, so the
// notes keep their own timing and with it the scoring the singer is measured against.
#pragma once

#include <oboe/Oboe.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <vector>
#include "string_synth.h"

namespace l2s {

enum class InstrumentKind : int {
    Piano = 0,
    Sine = 1,
    Guitar = 2,
    Voice = 3,
    Custom = 4,
};

struct ScheduledEvent {
    double seconds;   // when it fires, from the start of the schedule
    int64_t sample;   // the same at the stream's sample rate
    int pitch;
    bool on;
};

/// A tiny spin lock: held by the render callback for one buffer, and by the other
/// threads only for a handful of assignments.
class SpinLock {
public:
    void lock() { while (flag_.test_and_set(std::memory_order_acquire)) {} }
    void unlock() { flag_.clear(std::memory_order_release); }
private:
    std::atomic_flag flag_ = ATOMIC_FLAG_INIT;
};

class ExercisePlayer : public oboe::AudioStreamDataCallback,
                       public oboe::AudioStreamErrorCallback {
public:
    ExercisePlayer();
    ~ExercisePlayer() override;

    /// Opens and starts the output stream on `deviceId` (0 = let the system route).
    bool begin(int deviceId);
    /// Pauses rendering, keeping the playhead.
    void pauseForBackground();
    /// Restarts and re-anchors the screen's clock to the audio playhead.
    void resumeFromBackground();
    /// Cancels the schedule and closes the stream.
    void stop();

    void setInstrument(InstrumentKind kind);
    /// A recorded sound to play the notes with, at `rate` Hz, recorded at
    /// `baseFrequency` Hz.
    void setCustomSample(const float* samples, int count, int rate, double baseFrequency);
    void setClickMode(bool on);
    void setClickSample(const float* samples, int count, int rate);

    void schedule(const std::vector<ScheduledEvent>& events, double finishSeconds);
    void cancelAll();

    /// The beat currently being heard, or false while the clock isn't anchored.
    bool currentBeat(double bpm, double leadIn, double* beat);
    /// The beat being heard at a CLOCK_MONOTONIC time in nanoseconds.
    bool beatForTime(int64_t timeNs, double bpm, double leadIn, double* beat);
    /// True once, when the schedule (and its one-beat tail) has played out.
    bool pollFinished();

    double sampleRate() const { return sampleRate_.load(); }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    static constexpr int kMaxVoices = 24;
    static constexpr double kDriftTolerance = 0.040;
    static constexpr int kLateChecksBeforeCatchUp = 3;
    static constexpr double kClickGain = 0.9;
    static constexpr float kSampleGain = 0.8f;

    struct Spec {
        double harmonics[8];
        int harmonicCount;
        double attack, decay, sustain, release, vibratoDepth, vibratoRate, gain;
    };
    static const Spec kSineSpec;
    static const Spec kVoiceSpec;

    struct Voice {
        int pitch = -1;
        double freq = 0;
        double phase = 0;
        double age = 0;
        bool released = false;
        double releaseAge = 0;
        bool active = false;
        int kind = 0;   // 0 spec, 1 string, 2 sample
        // Sample voices.
        double position = 0;
        double ratio = 1;
        int64_t sampleAge = 0;
        int64_t releaseSamples = 0;
    };

    bool openStream(int deviceId);
    void closeStream();
    void rebuildForRate(int rate);
    void resampleBuffers();
    void startVoiceLocked(int pitch);
    void releaseVoiceLocked(int pitch);
    void catchUpScheduleLocked(int64_t samples);
    bool estimateStartNs(int64_t* out, bool* accurate);
    static int64_t monotonicNs();

    std::mutex streamMutex_;
    std::shared_ptr<oboe::AudioStream> stream_;
    int deviceId_ = 0;
    std::atomic<bool> shouldRun_{false};
    std::atomic<bool> isSuspended_{false};
    std::atomic<double> sampleRate_{48000};

    SpinLock lock_;
    // Everything below is guarded by `lock_` (render state).
    std::vector<Voice> voices_;
    std::unique_ptr<StringVoiceBank> strings_;
    InstrumentKind kind_ = InstrumentKind::Piano;
    const Spec* spec_ = &kSineSpec;
    const StringInstrument* stringModel_ = nullptr;
    std::vector<ScheduledEvent> events_;
    size_t eventIndex_ = 0;
    int64_t playhead_ = 0;
    int64_t finishSample_ = INT64_MAX;
    double finishSeconds_ = 0;
    bool finished_ = true;
    bool clickMode_ = false;
    std::vector<int> clickCursors_;
    std::vector<float> clickSource_;
    int clickSourceRate_ = 0;
    std::vector<float> clickSamples_;
    std::vector<float> customSource_;
    int customSourceRate_ = 0;
    std::vector<float> customSamples_;
    double customBaseFrequency_ = 261.6255653;
    int64_t framesRendered_ = 0;
    bool needsStartCapture_ = false;
    int64_t pendingCatchUp_ = 0;

    // Shared with the UI thread.
    std::atomic<bool> finishedFlag_{false};
    std::atomic<bool> startCaptured_{false};
    std::atomic<int64_t> scheduleStartFrame_{0};
    std::atomic<int64_t> framesRenderedPublic_{0};
    std::atomic<int> captureGeneration_{0};
    std::atomic<bool> catchUpPending_{false};

    // UI-side anchoring (only touched by the threads asking for the beat, under
    // `clockMutex_`).
    std::mutex clockMutex_;
    int seenGeneration_ = -1;
    bool anchorValid_ = false;
    bool anchorAccurate_ = false;
    int64_t anchorNs_ = 0;
    // When the playhead stopped, while `isSuspended_` (see `pauseForBackground`).
    int64_t suspendedAtNs_ = 0;
    int64_t calibrateUntilNs_ = 0;
    int lateChecks_ = 0;
    double lateDrift_ = 0;
};

}  // namespace l2s
