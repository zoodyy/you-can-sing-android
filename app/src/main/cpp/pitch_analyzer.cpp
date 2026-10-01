#include "pitch_analyzer.h"
#include <algorithm>
#include <cstring>
#include <limits>

namespace l2s {

namespace {

/// Dot product of two float spans, accumulated in four lanes so the compiler can
/// keep it in vector registers (the same work vDSP_dotpr does on iOS).
inline float dot(const float* a, const float* b, int n) {
    float s0 = 0, s1 = 0, s2 = 0, s3 = 0;
    int i = 0;
    for (; i + 4 <= n; i += 4) {
        s0 += a[i] * b[i];
        s1 += a[i + 1] * b[i + 1];
        s2 += a[i + 2] * b[i + 2];
        s3 += a[i + 3] * b[i + 3];
    }
    for (; i < n; ++i) s0 += a[i] * b[i];
    return (s0 + s1) + (s2 + s3);
}

}  // namespace

PitchAnalyzer::PitchAnalyzer(double sampleRate, PitchDetection detection)
    : sampleRate_(sampleRate) {
    settler_ = makeSettler(detection);
    hop_ = std::max(1, int(sampleRate * kAnalysisInterval));
    minLag_ = std::max(2, int(sampleRate / kHighestFrequency));
    maxLag_ = std::max(minLag_ + 4, int(sampleRate / kLowestFrequency));
    capacity_ = int(float(maxLag_) * (kPeriodsCompared + 1)) + 64;
    decimation_ = std::max(1, std::min(4, int(sampleRate / 12000)));
    shortestWindowSamples_ = int(sampleRate * kShortestWindow);

    history_.assign(capacity_, 0.0f);
    filtered_.assign(hop_, 0.0f);
    energy_.assign(capacity_ + 1, 0.0);
    squares_.assign(capacity_ + 1, 0.0);
    reduced_.assign(capacity_ / decimation_ + 1, 0.0f);
    reducedEnergy_.assign(capacity_ / decimation_ + 2, 0.0);
    coarse_.assign(maxLag_ / decimation_ + 2, 0.0f);
    refineScores_.assign(2 * decimation_ + 3, 0.0f);
    for (int i = 0; i < kMaxCandidates; ++i) {
        candidateLags_[i] = 0;
        candidateScores_[i] = 0;
        candidateCombs_[i] = 0;
    }
    for (double& p : pending_) p = 0;

    double w0 = 2 * M_PI * 50 / sampleRate;
    double alpha = std::sin(w0) / std::sqrt(2.0);
    double a0 = 1 + alpha;
    b0_ = (1 + std::cos(w0)) / 2 / a0;
    b1_ = -2 * b0_;
    b2_ = b0_;
    a1_ = -2 * std::cos(w0) / a0;
    a2_ = (1 - alpha) / a0;

    int length = 4096;
    while (length < capacity_) length *= 2;
    fftLength_ = length;
    fft_ = std::make_unique<RealFFT>(length);
    fftInput_.assign(length, 0.0f);
    magnitude_.assign(length / 2, 0.0f);
    taper_.assign(capacity_, 0.0f);
}

int PitchAnalyzer::lookAheadAnalyses(PitchDetection detection) {
    return int(std::round(lookAheadSeconds(detection) / kAnalysisInterval));
}

std::unique_ptr<PitchSettler> PitchAnalyzer::makeSettler(PitchDetection detection) {
    int lookAhead = lookAheadAnalyses(detection);
    if (lookAhead > 0) return std::make_unique<PitchSettler>(lookAhead);
    return nullptr;
}

void PitchAnalyzer::use(PitchDetection detection) {
    int lookAhead = lookAheadAnalyses(detection);
    if (lookAhead == (settler_ ? settler_->lookAhead() : 0)) return;
    settler_ = makeSettler(detection);
}

void PitchAnalyzer::process(const float* samples, int count) {
    int done = 0;
    while (done < count) {
        int take = std::min(count - done, hop_ - sinceAnalysis_);
        append(samples + done, take);
        done += take;
        sinceAnalysis_ += take;
        if (sinceAnalysis_ >= hop_) {
            sinceAnalysis_ = 0;
            analyse();
        }
    }
}

void PitchAnalyzer::append(const float* samples, int n) {
    if (n <= 0) return;
    for (int i = 0; i < n; ++i) {
        double x = samples[i];
        double y = b0_ * x + b1_ * x1_ + b2_ * x2_ - a1_ * y1_ - a2_ * y2_;
        x2_ = x1_;
        x1_ = x;
        y2_ = y1_;
        y1_ = y;
        filtered_[i] = float(y);
    }
    int keep = capacity_ - n;
    std::memmove(history_.data(), history_.data() + n, size_t(keep) * sizeof(float));
    std::memcpy(history_.data() + keep, filtered_.data(), size_t(n) * sizeof(float));
    filled_ = std::min(capacity_, filled_ + n);
}

void PitchAnalyzer::runningEnergy(const float* values, int count, double* totals) {
    totals[0] = 0;
    double running = 0;
    for (int k = 0; k < count; ++k) {
        double v = values[k];
        running += v * v;
        totals[k + 1] = running;
    }
}

int PitchAnalyzer::windowFor(int lag) const {
    return std::max(shortestWindowSamples_, int(float(lag) * kPeriodsCompared));
}

void PitchAnalyzer::silence() {
    tracked_ = NAN;
    showing_ = false;
    pendingCount_ = 0;
    jumpCandidate_ = NAN;
    notePeak_ = 0;
}

void PitchAnalyzer::analyse() {
    float level = 0;
    // The settler sees every analysis, silent or not, exactly as the Swift `defer`.
    struct Finish {
        PitchAnalyzer* self;
        float* level;
        ~Finish() {
            self->pitch_ = self->settler_ ? self->settler_->push(self->tracked_, *level)
                                          : self->tracked_;
        }
    } finish{this, &level};

    const int n = capacity_;
    if (filled_ < int(float(minLag_) * (kPeriodsCompared + 1)) + 8) { silence(); return; }
    const int available = filled_;

    int levelCount = std::min(available, int(sampleRate_ * 0.01));
    float sumSquares = 0;
    {
        const float* h = history_.data() + n - levelCount;
        for (int i = 0; i < levelCount; ++i) sumSquares += h[i] * h[i];
    }
    level = std::sqrt(sumSquares / float(levelCount));
    if (!(level > kSilenceLevel)) { silence(); return; }

    runningEnergy(history_.data(), n, energy_.data());

    const int d = decimation_;
    const int reducedCount = n / d;
    const int offset = n - reducedCount * d;
    {
        const float* h = history_.data() + offset;
        float inv = 1.0f / float(d);
        for (int k = 0; k < reducedCount; ++k) {
            float s = 0;
            for (int p = 0; p < d; ++p) s += h[k * d + p] * inv;
            reduced_[k] = s;
        }
    }
    runningEnergy(reduced_.data(), reducedCount, reducedEnergy_.data());

    // ── Coarse search ────────────────────────────────────────────────────
    int lowest = std::max(1, minLag_ / d);
    int highest = maxLag_ / d;
    while (highest > lowest && windowFor(highest * d) + highest * d > available) highest -= 1;
    if (!(highest > lowest + 2)) { silence(); return; }

    int firstDip = -1;
    {
        const float* base = reduced_.data();
        for (int lag = 1; lag <= highest; ++lag) {
            int w = std::max(1, windowFor(lag * d) / d);
            int start = reducedCount - w;
            float dt = dot(base + start, base + start - lag, w);
            double spanEnergy = (reducedEnergy_[reducedCount] - reducedEnergy_[start])
                + (reducedEnergy_[reducedCount - lag] - reducedEnergy_[start - lag]);
            float score = spanEnergy > 0 ? float(2 * double(dt) / spanEnergy) : 0.0f;
            coarse_[lag] = score;
            if (firstDip < 0 && score < 0) firstDip = lag;
        }
    }
    if (firstDip < 0) { silence(); return; }
    int searchFrom = std::max(lowest, firstDip);
    if (!(searchFrom < highest)) { silence(); return; }
    float tallest = 0;
    for (int lag = searchFrom; lag <= highest; ++lag) if (coarse_[lag] > tallest) tallest = coarse_[lag];
    if (!(tallest > 0)) { silence(); return; }

    // ── Candidates, refined at the full rate ─────────────────────────────
    candidateCount_ = 0;
    const float inf = std::numeric_limits<float>::infinity();
    for (int lag = searchFrom; lag <= highest; ++lag) {
        float score = coarse_[lag];
        if (score < tallest * kCandidateShare) continue;
        float before = lag > 1 ? coarse_[lag - 1] : inf;
        float after = lag < highest ? coarse_[lag + 1] : inf;
        if (!(score >= before && score >= after)) continue;

        int center = lag * d;
        int from = std::max(minLag_, center - d), to = std::min(maxLag_ - 1, center + d);
        if (from > to) continue;
        for (int l = from - 1; l <= to + 1; ++l) {
            refineScores_[l - from + 1] = correlation(l, windowFor(l), available);
        }
        int bestLag = from;
        float bestScore = -2;
        for (int l = from; l <= to; ++l) {
            if (refineScores_[l - from + 1] > bestScore) {
                bestScore = refineScores_[l - from + 1];
                bestLag = l;
            }
        }
        double left = refineScores_[bestLag - from], mid = bestScore;
        double right = refineScores_[bestLag - from + 2];
        double curvature = left - 2 * mid + right;
        double shift = 0;
        if (curvature < 0) shift = std::max(-0.5, std::min(0.5, 0.5 * (left - right) / curvature));

        candidateLags_[candidateCount_] = double(bestLag) + shift;
        candidateScores_[candidateCount_] = bestScore;
        candidateCount_ += 1;
        if (candidateCount_ == kMaxCandidates) break;
    }
    if (candidateCount_ <= 0) { silence(); return; }
    float best = 0;
    for (int i = 0; i < candidateCount_; ++i) if (candidateScores_[i] > best) best = candidateScores_[i];
    if (!(best > 0)) { silence(); return; }

    // ── Which one is the period ──────────────────────────────────────────
    int chosen = combChoice(best, available);
    if (chosen < 0) {
        for (int i = 0; i < candidateCount_; ++i) {
            if (candidateScores_[i] >= best * kOctaveShare) { chosen = i; break; }
        }
    }
    if (chosen < 0) { silence(); return; }
    double period = candidateLags_[chosen];
    float clarity = candidateScores_[chosen];
    double midi = 69 + 12 * std::log2(sampleRate_ / period / 440);

    // ── Whether, and what, to show ───────────────────────────────────────
    if (showing_) {
        bool keep = clarity >= kHoldClarity;
        if (!keep) {
            int lag = int(std::round(period));
            int window = std::min(available - lag, int(float(lag) * kHoldPeriods));
            keep = window > 0 && correlation(lag, window, available) >= kLongHoldClarity;
        }
        if (!keep) { silence(); return; }
        notePeak_ = std::max(notePeak_, level);
        if (!(level >= notePeak_ * kReleaseLevel)) { silence(); return; }
        if (!std::isnan(tracked_) && std::fabs(midi - tracked_) > kJumpToConfirm) {
            if (!std::isnan(jumpCandidate_) && std::fabs(jumpCandidate_ - midi) <= 1) {
                jumpCandidate_ = NAN;
            } else {
                jumpCandidate_ = midi;
                return;
            }
        } else {
            jumpCandidate_ = NAN;
        }
    } else {
        bool strong = clarity >= kStartClarity;
        if (!(strong || clarity >= kWeakStartClarity)) { silence(); return; }
        const int pendingCapacity = kWeakStartConfirmations + 1;
        if (pendingCount_ == pendingCapacity) {
            for (int i = 1; i < pendingCount_; ++i) pending_[i - 1] = pending_[i];
            pendingCount_ -= 1;
        }
        pending_[pendingCount_] = midi;
        pendingCount_ += 1;
        int needed = strong ? 1 : kWeakStartConfirmations;
        if (!(pendingCount_ > needed)) return;
        double tolerance = strong ? kStartTolerance : kWeakStartTolerance;
        for (int i = pendingCount_ - needed - 1; i < pendingCount_; ++i) {
            if (std::fabs(pending_[i] - midi) > tolerance) return;
        }
        pendingCount_ = 0;
        notePeak_ = level;
    }
    tracked_ = midi;
    showing_ = true;
}

float PitchAnalyzer::correlation(int lag, int window, int available) const {
    if (!(lag > 0 && window > 0 && window + lag <= available)) return 0;
    const int n = capacity_;
    const int start = n - window;
    const float* h = history_.data();
    float dt = dot(h + start, h + start - lag, window);
    double spanEnergy = (energy_[n] - energy_[start]) + (energy_[n - lag] - energy_[start - lag]);
    return spanEnergy > 0 ? float(2 * double(dt) / spanEnergy) : 0.0f;
}

int PitchAnalyzer::combChoice(float best, int available) {
    double longest = 0;
    int contenders = 0;
    for (int i = 0; i < candidateCount_; ++i) {
        if (candidateScores_[i] >= best * kCombShare) {
            longest = std::max(longest, candidateLags_[i]);
            contenders += 1;
        }
    }
    if (!(contenders > 1)) return -1;
    int length = std::min(available, std::min(fftLength_, int(longest * 3)));
    if (!(length > 64)) return -1;
    spectrum(length);

    double tallest = 0;
    for (int i = 0; i < candidateCount_; ++i) {
        candidateCombs_[i] = comb(sampleRate_ / candidateLags_[i]);
        tallest = std::max(tallest, candidateCombs_[i]);
    }
    if (!(tallest > 0)) return -1;
    int chosen = -1;
    double chosenValue = -std::numeric_limits<double>::infinity();
    bool hasHeld = showing_ && !std::isnan(tracked_);
    double held = tracked_;
    for (int i = 0; i < candidateCount_; ++i) {
        if (!(candidateScores_[i] >= best * kCombShare)) continue;
        double value = double(candidateScores_[i] / best) + kCombWeight * candidateCombs_[i] / tallest;
        if (hasHeld &&
            std::fabs(69 + 12 * std::log2(sampleRate_ / candidateLags_[i] / 440) - held) <= kContinuityRange) {
            value += kContinuityBonus;
        }
        if (value > chosenValue) {
            chosenValue = value;
            chosen = i;
        }
    }
    return chosen;
}

void PitchAnalyzer::spectrum(int length) {
    if (taperLength_ != length) {
        // A normalised Hann window; its scale cancels out in the comb's ratios.
        for (int i = 0; i < length; ++i) {
            taper_[i] = float(0.8164965809 * (1.0 - std::cos(2.0 * M_PI * i / length)));
        }
        taperLength_ = length;
    }
    std::fill(fftInput_.begin(), fftInput_.end(), 0.0f);
    const float* h = history_.data() + capacity_ - length;
    for (int i = 0; i < length; ++i) fftInput_[i] = h[i] * taper_[i];
    fft_->magnitudes(fftInput_.data(), magnitude_.data());
    // Square root keeps a weak harmonic from vanishing next to a strong one.
    for (float& m : magnitude_) m = std::sqrt(m);
}

double PitchAnalyzer::amplitude(double f) const {
    double binWidth = sampleRate_ / double(fftLength_);
    int bins = fftLength_ / 2;
    double position = f / binWidth;
    int i = int(position);
    if (!(i >= 0 && i + 1 < bins)) return 0;
    double fraction = position - double(i);
    return double(magnitude_[i]) * (1 - fraction) + double(magnitude_[i + 1]) * fraction;
}

double PitchAnalyzer::comb(double frequency) const {
    static const double harmonics[] = {1, 2, 3, 5, 7};
    double sum = 0, weights = 0;
    for (double harmonic : harmonics) {
        if (harmonic * frequency > 3000) break;
        double weight = 1 / std::sqrt(harmonic);
        sum += weight * (amplitude(harmonic * frequency)
                         - 0.5 * (amplitude((harmonic - 0.5) * frequency)
                                  + amplitude((harmonic + 0.5) * frequency)));
        weights += weight;
    }
    return weights > 0 ? sum / weights : 0;
}

}  // namespace l2s
