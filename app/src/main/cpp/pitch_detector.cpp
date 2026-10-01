#include "pitch_detector.h"
#include <android/log.h>
#include <algorithm>
#include <cstring>
#include <ctime>

#define LOG_TAG "L2SPitch"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace l2s {

// MARK: - Queue

MicrophoneQueue::MicrophoneQueue() {
    samples_.assign(kSampleCapacity, 0.0f);
    chunks_.assign(kChunkCapacity, Chunk());
}

void MicrophoneQueue::reset() {
    chunksWritten_.store(0);
    chunksTaken_.store(0);
    samplesTaken_.store(0);
    samplesWritten_ = 0;
    while (wake_.try_acquire()) {}
}

void MicrophoneQueue::push(const float* data, int count, int stride, int64_t frame) {
    int offset = 0;
    while (offset < count) {
        int n = std::min(count - offset, kMaxChunk);
        int64_t written = chunksWritten_.load(std::memory_order_acquire);
        int64_t taken = chunksTaken_.load(std::memory_order_acquire);
        int64_t free = kSampleCapacity - (samplesWritten_ - samplesTaken_.load(std::memory_order_acquire));
        // A burst that doesn't fit is dropped rather than waited for.
        if (!(written - taken < kChunkCapacity && n <= free)) break;

        int64_t start = samplesWritten_;
        const int mask = kSampleCapacity - 1;
        for (int i = 0; i < n; ++i) samples_[(start + i) & mask] = data[(offset + i) * stride];
        chunks_[written & (kChunkCapacity - 1)] = Chunk{start, n, frame + offset};
        samplesWritten_ = start + n;
        chunksWritten_.store(written + 1, std::memory_order_release);
        offset += n;
    }
    wake_.release();
}

bool MicrophoneQueue::pop(float* destination, Chunk* out) {
    int64_t written = chunksWritten_.load(std::memory_order_acquire);
    int64_t taken = chunksTaken_.load(std::memory_order_acquire);
    if (!(taken < written)) return false;
    Chunk chunk = chunks_[taken & (kChunkCapacity - 1)];
    const int mask = kSampleCapacity - 1;
    for (int i = 0; i < chunk.count; ++i) destination[i] = samples_[(chunk.start + i) & mask];
    samplesTaken_.store(chunk.start + chunk.count, std::memory_order_release);
    chunksTaken_.store(taken + 1, std::memory_order_release);
    *out = chunk;
    return true;
}

// MARK: - Detector

PitchDetector::PitchDetector() {
    scratch_.assign(MicrophoneQueue::kMaxChunk, 0.0f);
}

PitchDetector::~PitchDetector() {
    stop();
}

int64_t PitchDetector::monotonicNs() {
    timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return int64_t(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
}

bool PitchDetector::openStream() {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Input)
        ->setPerformanceMode(lowLatency_ ? oboe::PerformanceMode::LowLatency
                                         : oboe::PerformanceMode::None)
        ->setSharingMode(lowLatency_ ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Mono)
        // No automatic gain or noise suppression in the way of the voice.
        ->setInputPreset(oboe::InputPreset::VoiceRecognition)
        ->setDataCallback(this)
        ->setErrorCallback(this);
    if (deviceId_ > 0) builder.setDeviceId(deviceId_);
    std::shared_ptr<oboe::AudioStream> stream;
    oboe::Result result = builder.openStream(stream);
    if (result != oboe::Result::OK && deviceId_ > 0) {
        builder.setDeviceId(oboe::kUnspecified);
        result = builder.openStream(stream);
    }
    if (result != oboe::Result::OK) {
        LOGW("input openStream failed: %s", oboe::convertToText(result));
        return false;
    }
    stream_ = stream;
    return true;
}

bool PitchDetector::start(int deviceId, PitchDetection detection, bool lowLatency) {
    stop();
    std::lock_guard<std::mutex> guard(streamMutex_);
    deviceId_ = deviceId;
    lowLatency_ = lowLatency;
    detection_ = detection;
    shouldRun_.store(true);
    if (!openStream()) {
        shouldRun_.store(false);
        return false;
    }
    sampleRate_ = stream_->getSampleRate();
    framesRead_.store(0);
    tsFrame_ = -1;
    queue_.reset();
    analyzer_ = std::make_unique<PitchAnalyzer>(sampleRate_, detection_);
    requestedDetection_.store(-1);
    lastClapNs_ = 0;
    lastClapLevel_ = 0;
    noiseFloor_ = 0.01f;
    blockFilled_ = 0;
    blockPeak_ = 0;
    {
        std::lock_guard<std::mutex> claps(clapMutex_);
        clapTimes_.clear();
    }
    startThread();
    if (stream_->requestStart() != oboe::Result::OK) {
        stream_->close();
        stream_.reset();
        shouldRun_.store(false);
        return false;
    }
    return true;
}

void PitchDetector::startThread() {
    stopRequested_.store(false);
    thread_ = std::thread([this] { run(); });
}

void PitchDetector::stopThread() {
    if (!thread_.joinable()) return;
    stopRequested_.store(true);
    queue_.wake();
    thread_.join();
}

void PitchDetector::stop() {
    shouldRun_.store(false);
    std::shared_ptr<oboe::AudioStream> stream;
    {
        std::lock_guard<std::mutex> guard(streamMutex_);
        stream = stream_;
        stream_.reset();
    }
    if (stream) {
        stream->stop();
        stream->close();
    }
    stopThread();
    pitch_.store(NAN);
}

void PitchDetector::use(PitchDetection detection) {
    detection_ = detection;
    requestedDetection_.store(int(detection));
}

void PitchDetector::onErrorAfterClose(oboe::AudioStream*, oboe::Result error) {
    // The input route changed (a headset plugged in or out): carry on listening on
    // whatever the system routes to now.
    LOGW("input closed: %s", oboe::convertToText(error));
    std::lock_guard<std::mutex> guard(streamMutex_);
    stream_.reset();
    if (!shouldRun_.load()) return;
    if (openStream()) {
        if (stream_->getSampleRate() != int(sampleRate_)) {
            // The analysis is built for one rate; the next start rebuilds it.
            stream_->close();
            stream_.reset();
            return;
        }
        stream_->requestStart();
    }
}

oboe::DataCallbackResult PitchDetector::onAudioReady(oboe::AudioStream* stream, void* audioData,
                                                     int32_t numFrames) {
    const int channels = std::max(1, stream->getChannelCount());
    int64_t frame = framesRead_.load(std::memory_order_relaxed);
    queue_.push(static_cast<const float*>(audioData), numFrames, channels, frame);
    framesRead_.store(frame + numFrames, std::memory_order_release);
    return oboe::DataCallbackResult::Continue;
}

void PitchDetector::run() {
    while (true) {
        queue_.waitForAudio();
        if (stopRequested_.load()) break;
        MicrophoneQueue::Chunk chunk;
        while (queue_.pop(scratch_.data(), &chunk)) handle(chunk);
    }
}

void PitchDetector::handle(const MicrophoneQueue::Chunk& chunk) {
    if (chunk.count <= 0) return;
    int wanted = requestedDetection_.exchange(-1);
    if (wanted >= 0) analyzer_->use(PitchDetection(wanted));
    if (detectClaps_.load()) findClaps(chunk.count, chunk.frame);
    analyzer_->process(scratch_.data(), chunk.count);
    pitch_.store(analyzer_->pitch());
}

std::vector<int64_t> PitchDetector::drainClaps() {
    std::lock_guard<std::mutex> guard(clapMutex_);
    std::vector<int64_t> drained;
    drained.swap(clapTimes_);
    return drained;
}

int64_t PitchDetector::timeForFrame(int64_t frame) {
    int64_t now = monotonicNs();
    if (now - lastTimestampQueryNs_ > 20000000LL || tsFrame_ < 0) {
        lastTimestampQueryNs_ = now;
        std::lock_guard<std::mutex> guard(streamMutex_);
        if (stream_) {
            auto ts = stream_->getTimestamp(CLOCK_MONOTONIC);
            if (ts && ts.value().position > 0) {
                tsFrame_ = ts.value().position;
                tsTimeNs_ = ts.value().timestamp;
            }
        }
    }
    if (tsFrame_ >= 0) {
        return tsTimeNs_ + int64_t(double(frame - tsFrame_) * 1e9 / sampleRate_);
    }
    // No timestamp: the frame arrived a moment ago, with however much was read after it.
    return now - int64_t(double(framesRead_.load() - frame) * 1e9 / sampleRate_);
}

void PitchDetector::findClaps(int count, int64_t frame) {
    const int blockLength = std::max(1, int(sampleRate_ * kClapBlockSeconds));
    int done = 0;
    while (done < count) {
        int take = std::min(count - done, blockLength - blockFilled_);
        float peak = 0;
        int index = 0;
        for (int i = 0; i < take; ++i) {
            float m = std::fabs(scratch_[done + i]);
            if (m > peak) { peak = m; index = i; }
        }
        if (peak > blockPeak_) {
            blockPeak_ = peak;
            blockPeakNs_ = timeForFrame(frame + done + index);
        }
        done += take;
        blockFilled_ += take;
        if (blockFilled_ >= blockLength) {
            judgeBlock(blockPeak_, blockPeakNs_);
            blockFilled_ = 0;
            blockPeak_ = 0;
        }
    }
}

void PitchDetector::judgeBlock(float peak, int64_t timeNs) {
    noiseFloor_ = std::max(0.005f, noiseFloor_ * 0.995f + peak * 0.005f);
    if (!(peak > kClapAbsMin && peak > noiseFloor_ * kClapRatio)) return;
    if (lastClapNs_ != 0) {
        double elapsed = double(timeNs - lastClapNs_) / 1e9;
        if (elapsed < kClapMergeWindow) {
            if (!(peak > lastClapLevel_)) return;
            lastClapNs_ = timeNs;
            lastClapLevel_ = peak;
            std::lock_guard<std::mutex> guard(clapMutex_);
            if (!clapTimes_.empty()) clapTimes_.back() = timeNs;
            return;
        }
    }
    lastClapNs_ = timeNs;
    lastClapLevel_ = peak;
    std::lock_guard<std::mutex> guard(clapMutex_);
    clapTimes_.push_back(timeNs);
}

}  // namespace l2s
