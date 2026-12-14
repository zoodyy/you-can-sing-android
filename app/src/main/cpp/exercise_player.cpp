#include "exercise_player.h"
#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <ctime>

#define LOG_TAG "L2SPlayer"
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace l2s {

const ExercisePlayer::Spec ExercisePlayer::kSineSpec = {
    {1.0}, 1,
    0.02, 0.0, 1.0, 0.15, 0.0, 0.0, 0.30};

// Vowel-like formant emphasis on the 2nd/3rd harmonic + gentle vibrato.
const ExercisePlayer::Spec ExercisePlayer::kVoiceSpec = {
    {0.7, 1.0, 0.85, 0.4, 0.25, 0.15, 0.08}, 7,
    0.06, 0.08, 0.85, 0.22, 0.012, 5.5, 0.30};

ExercisePlayer::ExercisePlayer() {
    voices_.assign(kMaxVoices, Voice());
    clickCursors_.reserve(64);
    events_.reserve(1024);
    strings_ = std::make_unique<StringVoiceBank>(kMaxVoices, sampleRate_.load());
}

ExercisePlayer::~ExercisePlayer() {
    stop();
}

int64_t ExercisePlayer::monotonicNs() {
    timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return int64_t(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
}

bool ExercisePlayer::openStream(int deviceId) {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setDataCallback(this)
        ->setErrorCallback(this);
    if (deviceId > 0) builder.setDeviceId(deviceId);
    std::shared_ptr<oboe::AudioStream> stream;
    oboe::Result result = builder.openStream(stream);
    if (result != oboe::Result::OK && deviceId > 0) {
        // The chosen device has gone: let the system route instead.
        builder.setDeviceId(oboe::kUnspecified);
        result = builder.openStream(stream);
    }
    if (result != oboe::Result::OK) {
        LOGW("openStream failed: %s", oboe::convertToText(result));
        return false;
    }
    // A burst or two of buffering is all a low-latency stream needs.
    stream->setBufferSizeInFrames(stream->getFramesPerBurst() * 2);
    int rate = stream->getSampleRate();
    if (double(rate) != sampleRate_.load()) rebuildForRate(rate);
    lock_.lock();
    framesRendered_ = 0;
    // The new stream counts its frames from zero; whatever the schedule has played
    // so far now starts that many frames before it.
    scheduleStartFrame_.store(-playhead_);
    lock_.unlock();
    stream_ = stream;
    return true;
}

void ExercisePlayer::closeStream() {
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
}

void ExercisePlayer::rebuildForRate(int rate) {
    // Allocates, so it happens while no callback is running on this player.
    auto bank = std::make_unique<StringVoiceBank>(kMaxVoices, double(rate));
    double old = sampleRate_.load();
    lock_.lock();
    sampleRate_.store(double(rate));
    strings_ = std::move(bank);
    for (auto& v : voices_) v.active = false;
    clickCursors_.clear();
    for (auto& e : events_) e.sample = int64_t(e.seconds * rate);
    finishSample_ = finished_ ? INT64_MAX : int64_t(finishSeconds_ * rate);
    playhead_ = int64_t(double(playhead_) * rate / old);
    lock_.unlock();
    resampleBuffers();
}

namespace {
std::vector<float> resampled(const std::vector<float>& source, int from, int to) {
    if (source.empty() || from <= 0 || from == to) return source;
    double ratio = double(from) / double(to);
    size_t count = size_t(double(source.size()) / ratio);
    std::vector<float> out(count);
    for (size_t i = 0; i < count; ++i) {
        double position = double(i) * ratio;
        size_t index = size_t(position);
        double frac = position - double(index);
        float a = source[std::min(index, source.size() - 1)];
        float b = source[std::min(index + 1, source.size() - 1)];
        out[i] = float(a * (1 - frac) + b * frac);
    }
    return out;
}
}  // namespace

void ExercisePlayer::resampleBuffers() {
    int rate = int(sampleRate_.load());
    std::vector<float> click, custom;
    lock_.lock();
    auto clickSource = clickSource_;
    int clickRate = clickSourceRate_;
    auto customSource = customSource_;
    int customRate = customSourceRate_;
    lock_.unlock();
    click = resampled(clickSource, clickRate, rate);
    custom = resampled(customSource, customRate, rate);
    lock_.lock();
    clickSamples_.swap(click);
    customSamples_.swap(custom);
    for (auto& v : voices_) if (v.kind == 2) v.active = false;
    lock_.unlock();
}

bool ExercisePlayer::begin(int deviceId) {
    shouldRun_.store(true);
    isSuspended_.store(false);
    std::lock_guard<std::mutex> guard(streamMutex_);
    if (stream_ && deviceId != deviceId_) {
        stream_->stop();
        stream_->close();
        stream_.reset();
    }
    deviceId_ = deviceId;
    if (!stream_ && !openStream(deviceId)) return false;
    oboe::StreamState state = stream_->getState();
    if (state != oboe::StreamState::Started && state != oboe::StreamState::Starting) {
        if (stream_->requestStart() != oboe::Result::OK) return false;
    }
    return true;
}

void ExercisePlayer::pauseForBackground() {
    {
        // The playhead stops here, and the beat is read at this moment until playback
        // goes on (see `currentBeat`). A second pause, as the app goes to the
        // background while already paused, keeps the moment of the first.
        std::lock_guard<std::mutex> guard(clockMutex_);
        if (!isSuspended_.load()) {
            suspendedAtNs_ = monotonicNs();
            isSuspended_.store(true);
        }
    }
    std::lock_guard<std::mutex> guard(streamMutex_);
    if (stream_) stream_->requestPause();
}

void ExercisePlayer::resumeFromBackground() {
    if (!shouldRun_.load()) return;
    lock_.lock();
    // The next render re-anchors the screen's clock to the playhead; until it does
    // the old anchor is stale, so the screen holds its last frame. Dropped before the
    // pause ends, so the stale anchor is never read against the time now.
    needsStartCapture_ = true;
    startCaptured_.store(false);
    lock_.unlock();
    isSuspended_.store(false);
    std::lock_guard<std::mutex> guard(streamMutex_);
    if (!stream_) openStream(deviceId_);
    if (stream_) stream_->requestStart();
}

void ExercisePlayer::stop() {
    shouldRun_.store(false);
    cancelAll();
    closeStream();
}

void ExercisePlayer::onErrorAfterClose(oboe::AudioStream*, oboe::Result error) {
    // The route changed or the device went away. Bring the stream back on whatever
    // the system routes to now, unless playback was meant to be stopped or paused.
    LOGW("stream closed: %s", oboe::convertToText(error));
    std::lock_guard<std::mutex> guard(streamMutex_);
    stream_.reset();
    if (!shouldRun_.load() || isSuspended_.load()) return;
    if (openStream(deviceId_)) stream_->requestStart();
}

void ExercisePlayer::setInstrument(InstrumentKind kind) {
    lock_.lock();
    kind_ = kind;
    switch (kind) {
        case InstrumentKind::Piano: stringModel_ = &StringInstrument::piano(); break;
        case InstrumentKind::Guitar: stringModel_ = &StringInstrument::guitar(); break;
        case InstrumentKind::Sine: stringModel_ = nullptr; spec_ = &kSineSpec; break;
        case InstrumentKind::Voice: stringModel_ = nullptr; spec_ = &kVoiceSpec; break;
        case InstrumentKind::Custom: stringModel_ = nullptr; break;
    }
    lock_.unlock();
}

void ExercisePlayer::setCustomSample(const float* samples, int count, int rate, double baseFrequency) {
    std::vector<float> source(samples, samples + count);
    lock_.lock();
    customSource_.swap(source);
    customSourceRate_ = rate;
    customBaseFrequency_ = baseFrequency > 0 ? baseFrequency : 261.6255653;
    lock_.unlock();
    resampleBuffers();
}

void ExercisePlayer::setClickMode(bool on) {
    lock_.lock();
    clickMode_ = on;
    clickCursors_.clear();
    lock_.unlock();
}

void ExercisePlayer::setClickSample(const float* samples, int count, int rate) {
    std::vector<float> source(samples, samples + count);
    lock_.lock();
    clickSource_.swap(source);
    clickSourceRate_ = rate;
    lock_.unlock();
    resampleBuffers();
}

void ExercisePlayer::schedule(const std::vector<ScheduledEvent>& events, double finishSeconds) {
    double rate = sampleRate_.load();
    std::vector<ScheduledEvent> prepared = events;
    for (auto& e : prepared) e.sample = int64_t(e.seconds * rate);
    // Sort by time; at the same instant fire note-offs before note-ons so a
    // repeated pitch is released before its next strike begins.
    std::stable_sort(prepared.begin(), prepared.end(), [](const ScheduledEvent& a, const ScheduledEvent& b) {
        if (a.sample != b.sample) return a.sample < b.sample;
        return !a.on && b.on;
    });
    lock_.lock();
    events_.swap(prepared);
    eventIndex_ = 0;
    playhead_ = 0;
    finishSeconds_ = finishSeconds;
    finishSample_ = int64_t(finishSeconds * rate);
    finished_ = false;
    finishedFlag_.store(false);
    startCaptured_.store(false);
    needsStartCapture_ = true;
    for (auto& v : voices_) v.active = false;
    lock_.unlock();
}

void ExercisePlayer::cancelAll() {
    std::vector<ScheduledEvent> empty;
    lock_.lock();
    events_.swap(empty);
    eventIndex_ = 0;
    finishSample_ = INT64_MAX;
    finished_ = true;
    finishedFlag_.store(false);
    startCaptured_.store(false);
    needsStartCapture_ = false;
    pendingCatchUp_ = 0;
    for (auto& v : voices_) v.active = false;
    lock_.unlock();
}

bool ExercisePlayer::pollFinished() {
    return finishedFlag_.exchange(false);
}

// MARK: - Voices (render thread, lock held)

void ExercisePlayer::startVoiceLocked(int pitch) {
    double freq = 440.0 * std::pow(2.0, (double(pitch) - 69.0) / 12.0);
    int idx = -1;
    for (int i = 0; i < kMaxVoices; ++i) if (!voices_[i].active) { idx = i; break; }
    if (idx < 0) {
        // Steal the oldest.
        double oldest = -1;
        for (int i = 0; i < kMaxVoices; ++i) {
            double age = voices_[i].kind == 2 ? double(voices_[i].sampleAge) / sampleRate_.load()
                                               : voices_[i].age;
            if (age > oldest) { oldest = age; idx = i; }
        }
    }
    if (idx < 0) return;
    Voice v;
    v.pitch = pitch;
    v.freq = freq;
    v.active = true;
    if (kind_ == InstrumentKind::Custom && customSamples_.size() > 1) {
        v.kind = 2;
        v.position = 0;
        v.ratio = freq / customBaseFrequency_;
    } else if (stringModel_) {
        v.kind = 1;
        strings_->start(idx, pitch, *stringModel_);
    } else {
        v.kind = 0;
    }
    voices_[idx] = v;
}

void ExercisePlayer::releaseVoiceLocked(int pitch) {
    for (int i = 0; i < kMaxVoices; ++i) {
        Voice& v = voices_[i];
        if (v.active && !v.released && v.pitch == pitch) {
            v.released = true;
            v.releaseAge = 0;
            v.releaseSamples = 0;
            if (v.kind == 1) strings_->release(i);
        }
    }
}

void ExercisePlayer::catchUpScheduleLocked(int64_t samples) {
    playhead_ += samples;
    // Step over the events the jump passed rather than firing them all at once.
    while (eventIndex_ < events_.size() && events_[eventIndex_].sample <= playhead_) eventIndex_ += 1;
    for (int i = 0; i < kMaxVoices; ++i) {
        Voice& v = voices_[i];
        if (v.active && !v.released) {
            v.released = true;
            v.releaseAge = 0;
            v.releaseSamples = 0;
            if (v.kind == 1) strings_->release(i);
        }
    }
    clickCursors_.clear();
}

oboe::DataCallbackResult ExercisePlayer::onAudioReady(oboe::AudioStream* stream, void* audioData,
                                                      int32_t numFrames) {
    float* out = static_cast<float*>(audioData);
    const int channels = stream->getChannelCount();
    lock_.lock();
    const double sampleRate = sampleRate_.load();
    const double dt = 1.0 / sampleRate;
    const double twoPi = 2.0 * M_PI;

    if (needsStartCapture_) {
        scheduleStartFrame_.store(framesRendered_ - playhead_);
        needsStartCapture_ = false;
        startCaptured_.store(true);
        captureGeneration_.fetch_add(1);
    }
    if (pendingCatchUp_ > 0) {
        int64_t samples = pendingCatchUp_;
        pendingCatchUp_ = 0;
        catchUpScheduleLocked(samples);
        scheduleStartFrame_.fetch_sub(samples);
        catchUpPending_.store(false);
    }

    const Spec& spec = *spec_;
    double harmonicSum = 0;
    for (int k = 0; k < spec.harmonicCount; ++k) harmonicSum += spec.harmonics[k];
    const double invHarm = 1.0 / harmonicSum;
    const int64_t attackSamples = std::max<int64_t>(1, int64_t(0.005 * sampleRate));
    const int64_t ringOutSamples = std::max<int64_t>(1, int64_t(0.15 * sampleRate));
    const float* custom = customSamples_.data();
    const size_t customCount = customSamples_.size();

    for (int frame = 0; frame < numFrames; ++frame) {
        const int64_t currentSample = playhead_ + frame;
        while (eventIndex_ < events_.size() && events_[eventIndex_].sample <= currentSample) {
            const ScheduledEvent& e = events_[eventIndex_];
            if (clickMode_) {
                if (e.on && clickCursors_.size() < clickCursors_.capacity()) clickCursors_.push_back(0);
            } else if (e.on) {
                startVoiceLocked(e.pitch);
            } else {
                releaseVoiceLocked(e.pitch);
            }
            eventIndex_ += 1;
        }

        double mix = 0, stringMix = 0, sampleMix = 0;
        for (int vi = 0; vi < kMaxVoices; ++vi) {
            Voice& v = voices_[vi];
            if (!v.active) continue;
            if (v.kind == 1) {
                stringMix += strings_->nextSample(vi);
                v.age += dt;
                if (strings_->isFinished(vi)) v.active = false;
                continue;
            }
            if (v.kind == 2) {
                size_t index = size_t(v.position);
                if (customCount < 2 || index + 1 >= customCount) { v.active = false; continue; }
                double frac = v.position - double(index);
                double value = custom[index] * (1 - frac) + custom[index + 1] * frac;
                if (v.sampleAge < attackSamples) value *= double(v.sampleAge) / double(attackSamples);
                if (v.released) {
                    if (v.releaseSamples >= ringOutSamples) { v.active = false; continue; }
                    value *= 1.0 - double(v.releaseSamples) / double(ringOutSamples);
                    v.releaseSamples += 1;
                }
                sampleMix += value * kSampleGain;
                v.position += v.ratio;
                v.sampleAge += 1;
                continue;
            }
            double vib = spec.vibratoDepth > 0
                ? 1.0 + spec.vibratoDepth * std::sin(twoPi * spec.vibratoRate * v.age) : 1.0;
            double inc = twoPi * v.freq * vib * dt;
            double tone = 0;
            for (int k = 0; k < spec.harmonicCount; ++k) tone += spec.harmonics[k] * std::sin(double(k + 1) * v.phase);
            tone *= invHarm;
            v.phase += inc;
            if (v.phase > twoPi) v.phase -= twoPi;
            double base;
            if (v.age < spec.attack) {
                base = v.age / spec.attack;
            } else if (v.age < spec.attack + spec.decay) {
                base = 1.0 - (1.0 - spec.sustain) * ((v.age - spec.attack) / spec.decay);
            } else {
                base = spec.sustain;
            }
            double rel = v.released ? std::exp(-v.releaseAge / spec.release) : 1.0;
            double env = base * rel;
            mix += tone * env;
            v.age += dt;
            if (v.released) v.releaseAge += dt;
            if (env < 0.0004 && v.released) v.active = false;
        }

        double outValue = mix * spec.gain + stringMix + sampleMix;
        if (clickMode_ && !clickSamples_.empty()) {
            double clickMix = 0;
            const size_t clickCount = clickSamples_.size();
            for (int& cursor : clickCursors_) {
                if (size_t(cursor) < clickCount) {
                    clickMix += clickSamples_[size_t(cursor)];
                    cursor += 1;
                }
            }
            outValue += clickMix * kClickGain;
        }
        float sample = float(std::tanh(outValue));
        for (int c = 0; c < channels; ++c) out[frame * channels + c] = sample;
    }
    playhead_ += numFrames;
    framesRendered_ += numFrames;
    framesRenderedPublic_.store(framesRendered_);

    if (clickMode_ && !clickCursors_.empty()) {
        const int clickCount = int(clickSamples_.size());
        clickCursors_.erase(std::remove_if(clickCursors_.begin(), clickCursors_.end(),
                                           [clickCount](int c) { return c >= clickCount; }),
                            clickCursors_.end());
    }

    if (!finished_ && eventIndex_ >= events_.size() && playhead_ >= finishSample_) {
        finished_ = true;
        finishedFlag_.store(true);
    }
    lock_.unlock();
    return oboe::DataCallbackResult::Continue;
}

// MARK: - The screen's clock

bool ExercisePlayer::estimateStartNs(int64_t* out, bool* accurate) {
    std::lock_guard<std::mutex> guard(streamMutex_);
    if (!stream_) return false;
    const double rate = sampleRate_.load();
    const int64_t start = scheduleStartFrame_.load();
    auto ts = stream_->getTimestamp(CLOCK_MONOTONIC);
    if (ts && ts.value().position > 0) {
        *out = ts.value().timestamp + int64_t(double(start - ts.value().position) * 1e9 / rate);
        *accurate = true;
        return true;
    }
    // No timestamp yet (the stream has only just started): every frame written is
    // queued ahead of the one being heard, so the start is that much ahead of now.
    int64_t read = stream_->getFramesRead();
    if (read < 0) read = framesRenderedPublic_.load() - stream_->getBufferSizeInFrames();
    *out = monotonicNs() + int64_t(double(start - read) * 1e9 / rate);
    *accurate = false;
    return true;
}

bool ExercisePlayer::currentBeat(double bpm, double leadIn, double* beat) {
    if (!startCaptured_.load()) return false;
    std::lock_guard<std::mutex> guard(clockMutex_);
    // Paused, the playhead stands where it stopped: the clock is read at that moment
    // rather than now, which it would run on past as if the exercise were playing.
    // Anything that redraws the screen meanwhile (coming back to the app does) then
    // shows the notes where they stopped.
    if (isSuspended_.load()) {
        // An anchor taken before the start the render captured last is another
        // run's: the screen keeps its last frame instead.
        if (!anchorValid_ || captureGeneration_.load() != seenGeneration_) return false;
        *beat = double(suspendedAtNs_ - anchorNs_) / 1e9 * (bpm / 60.0) - leadIn;
        return true;
    }
    const int64_t now = monotonicNs();
    const int generation = captureGeneration_.load();
    if (generation != seenGeneration_) {
        seenGeneration_ = generation;
        anchorValid_ = false;
        anchorAccurate_ = false;
        lateChecks_ = 0;
        calibrateUntilNs_ = now + 500000000LL;
    }
    int64_t estimate = 0;
    bool accurate = false;
    bool have = estimateStartNs(&estimate, &accurate);
    if (!anchorValid_) {
        if (!have) return false;
        anchorNs_ = estimate;
        anchorAccurate_ = accurate;
        anchorValid_ = true;
    } else if (have && now < calibrateUntilNs_) {
        // While the stream settles, follow its timestamps as they firm up.
        if (accurate || !anchorAccurate_) {
            anchorNs_ = estimate;
            anchorAccurate_ = accurate;
        }
    } else if (have && accurate && !catchUpPending_.load()) {
        if (!anchorAccurate_) {
            anchorNs_ = estimate;
            anchorAccurate_ = true;
        } else {
            // The audio stalled and never made the time up: it is now playing behind
            // the notes. Catch the schedule up rather than moving the anchor.
            double behind = double(estimate - anchorNs_) / 1e9;
            if (behind > kDriftTolerance &&
                (lateChecks_ == 0 || std::fabs(behind - lateDrift_) < kDriftTolerance)) {
                lateChecks_ += 1;
                lateDrift_ = behind;
                if (lateChecks_ >= kLateChecksBeforeCatchUp) {
                    lateChecks_ = 0;
                    catchUpPending_.store(true);
                    lock_.lock();
                    pendingCatchUp_ = int64_t(behind * sampleRate_.load());
                    lock_.unlock();
                }
            } else {
                lateChecks_ = 0;
            }
        }
    }
    double elapsed = double(now - anchorNs_) / 1e9;
    *beat = elapsed * (bpm / 60.0) - leadIn;
    return true;
}

bool ExercisePlayer::beatForTime(int64_t timeNs, double bpm, double leadIn, double* beat) {
    if (!startCaptured_.load()) return false;
    std::lock_guard<std::mutex> guard(clockMutex_);
    if (!anchorValid_) return false;
    double elapsed = double(timeNs - anchorNs_) / 1e9;
    *beat = elapsed * (bpm / 60.0) - leadIn;
    return true;
}

}  // namespace l2s
