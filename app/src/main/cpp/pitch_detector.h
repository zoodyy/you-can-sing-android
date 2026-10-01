// Listens to the microphone and estimates the pitch the user is singing.
//
// As on iOS, the part that decides how late the singer's line is, is how soon the
// audio reaches the analysis. A low-latency Oboe input stream hands over each burst
// (a few milliseconds) the moment the hardware delivers it, on the real-time audio
// thread, where nothing may wait or allocate: all the callback does is copy the
// burst into a lock-free queue and wake a thread of its own that does the rest —
// clap detection and the pitch analysis.
#pragma once

#include <oboe/Oboe.h>
#include <atomic>
#include <memory>
#include <mutex>
#include <semaphore>
#include <thread>
#include <vector>
#include "pitch_analyzer.h"

namespace l2s {

/// A single-producer, single-consumer queue of microphone audio: the audio thread
/// appends each burst as it arrives, the analysis thread takes them out in order.
class MicrophoneQueue {
public:
    struct Chunk {
        int64_t start = 0;      // running sample index in the queue
        int count = 0;
        int64_t frame = 0;      // the stream frame the chunk's first sample was read at
    };

    static constexpr int kMaxChunk = 4096;
    static constexpr int kSampleCapacity = 1 << 16;
    static constexpr int kChunkCapacity = 1 << 9;

    MicrophoneQueue();
    bool hasReceivedAudio() const { return chunksWritten_.load() > 0; }
    void reset();
    /// Audio thread: append `count` frames reading every `stride`th sample.
    void push(const float* data, int count, int stride, int64_t frame);
    /// Analysis thread: the oldest chunk, copied into `destination` (room for
    /// kMaxChunk samples), or false when there is none.
    bool pop(float* destination, Chunk* chunk);
    void waitForAudio() { wake_.acquire(); }
    void wake() { wake_.release(); }

private:
    std::vector<float> samples_;
    std::vector<Chunk> chunks_;
    std::atomic<int64_t> chunksWritten_{0};
    std::atomic<int64_t> chunksTaken_{0};
    std::atomic<int64_t> samplesTaken_{0};
    int64_t samplesWritten_ = 0;   // the audio thread's alone
    std::counting_semaphore<1 << 20> wake_{0};
};

class PitchDetector : public oboe::AudioStreamDataCallback,
                      public oboe::AudioStreamErrorCallback {
public:
    PitchDetector();
    ~PitchDetector() override;

    /// Opens the microphone on `deviceId` (0 = the system's choice) and starts
    /// analysing with `detection`. `lowLatency` false is the fallback for a route
    /// that never delivers anything in low-latency mode.
    bool start(int deviceId, PitchDetection detection, bool lowLatency);
    void stop();
    /// Switches the look-ahead of a capture that is already running.
    void use(PitchDetection detection);

    double currentPitch() const { return pitch_.load(); }
    bool hasReceivedAudio() const { return queue_.hasReceivedAudio(); }
    void setDetectClaps(bool on) { detectClaps_.store(on); }
    /// Removes and returns every clap onset (CLOCK_MONOTONIC ns) seen since last call.
    std::vector<int64_t> drainClaps();
    double sampleRate() const { return sampleRate_; }

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    bool openStream();
    void startThread();
    void stopThread();
    void run();
    void handle(const MicrophoneQueue::Chunk& chunk);
    void findClaps(int count, int64_t frame);
    int64_t timeForFrame(int64_t frame);
    void judgeBlock(float peak, int64_t timeNs);
    static int64_t monotonicNs();

    MicrophoneQueue queue_;
    std::mutex streamMutex_;
    std::shared_ptr<oboe::AudioStream> stream_;
    int deviceId_ = 0;
    bool lowLatency_ = true;
    std::atomic<bool> shouldRun_{false};
    double sampleRate_ = 48000;
    std::atomic<int64_t> framesRead_{0};   // written by the audio thread alone

    std::atomic<double> pitch_{NAN};
    std::atomic<int> requestedDetection_{-1};
    PitchDetection detection_ = PitchDetection::Balanced;
    std::unique_ptr<PitchAnalyzer> analyzer_;
    std::thread thread_;
    std::atomic<bool> stopRequested_{false};
    std::vector<float> scratch_;

    // Clap onset detection (the analysis thread's).
    std::atomic<bool> detectClaps_{false};
    std::mutex clapMutex_;
    std::vector<int64_t> clapTimes_;
    static constexpr float kClapRatio = 4.0f;
    static constexpr float kClapAbsMin = 0.02f;
    static constexpr double kClapMergeWindow = 0.25;
    static constexpr double kClapBlockSeconds = 0.1;
    int64_t lastClapNs_ = 0;
    float lastClapLevel_ = 0;
    float noiseFloor_ = 0.01f;
    int blockFilled_ = 0;
    float blockPeak_ = 0;
    int64_t blockPeakNs_ = 0;

    // The latest input timestamp: frame `tsFrame_` was captured at `tsTimeNs_`.
    int64_t tsFrame_ = -1;
    int64_t tsTimeNs_ = 0;
    int64_t lastTimestampQueryNs_ = 0;
};

}  // namespace l2s
