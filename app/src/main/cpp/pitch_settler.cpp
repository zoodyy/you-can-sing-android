#include "pitch_settler.h"
#include <algorithm>
#include <limits>

namespace l2s {

PitchSettler::PitchSettler(int lookAhead) {
    lookAhead_ = std::max(0, std::min(lookAhead, kCapacity - kLoudnessSpan - 4));
    shortest_ = std::min(kShortestNote, lookAhead_ + 1);
    slideReach_ = std::max(kSlideSpan, lookAhead_);
    int most = 2 * lookAhead_ + 1;
    windowPitches_.assign(most, 0.0);
    windowWeights_.assign(most, 0.0);
    order_.assign(most, 0);
    for (int i = 0; i < kCapacity; ++i) {
        pitches_[i] = NAN;
        levels_[i] = 0;
        runStarts_[i] = 0;
    }
}

double PitchSettler::push(double pitch, float lvl) {
    int i = count_;
    int slot = i & (kCapacity - 1);
    pitches_[slot] = pitch;
    levels_[slot] = lvl;
    if (!std::isnan(pitch)) {
        int prev = (i - 1) & (kCapacity - 1);
        runStarts_[slot] = (i > 0 && !std::isnan(pitches_[prev])) ? runStarts_[prev] : i;
    }
    count_ += 1;
    if (lookAhead_ <= 0) return pitch;
    int j = i - lookAhead_;
    if (j < 0) return NAN;
    return settle(j, i);
}

double PitchSettler::settle(int j, int i) {
    double value = p(j);
    if (std::isnan(value)) return NAN;
    int start = runStarts_[j & (kCapacity - 1)];
    int intoRun = j - start;
    // Where the stretch ends, if that is known yet, and its last reading known so far.
    int end = -1;
    for (int k = j + 1; k <= i; ++k) {
        if (std::isnan(p(k))) { end = k; break; }
    }
    int last = (end >= 0 ? end : i + 1) - 1;

    bool slidingIn = false;
    if (settledRun_ != start) {
        if (intoRun < slideReach_ &&
            slope(std::max(start, j - 2), std::min(last, j + lookAhead_)) > kSlideSlope) {
            slidingIn = true;
        } else {
            settledRun_ = start;
        }
    }

    if (end >= 0 && end - start < shortest_) return NAN;
    if (slidingIn) return NAN;

    float loudest = 0;
    for (int k = std::max(start, j - kLoudnessSpan); k <= last; ++k) loudest = std::max(loudest, level(k));
    if (!(level(j) >= kQuietShare * loudest)) return NAN;

    if (end >= 0 && j >= end - slideReach_) {
        bool sliding = true;
        for (int k = j; k < end; ++k) {
            if (slope(std::max(start, k - lookAhead_), std::min(last, k + 1)) <= kSlideSlope) {
                sliding = false;
                break;
            }
        }
        if (sliding) return NAN;
    }

    double note = heldNote(std::max(start, j - lookAhead_), last, start);
    bool nearEdge = intoRun < kEdgeSpan || (end >= 0 && end - j <= kEdgeSpan);
    double reach = nearEdge ? 0.0 : kWander;
    return note + std::min(reach, std::max(-reach, value - note));
}

double PitchSettler::heldNote(int first, int last, int runStart) {
    int n = last - first + 1;
    for (int m = 0; m < n; ++m) {
        int k = first + m;
        int a = std::max(k - 1, runStart), b = std::min(k + 1, last);
        double change = b > a ? std::fabs(p(b) - p(a)) / double(b - a)
                               : std::numeric_limits<double>::infinity();
        double ratio = change / kSteadySlope;
        double steadiness = std::exp(-(ratio * ratio)) + 1e-3;
        windowPitches_[m] = p(k);
        windowWeights_[m] = steadiness * (double(level(k)) * double(level(k)));
        order_[m] = m;
    }
    if (n > 1) {
        for (int m = 1; m < n; ++m) {
            int o = order_[m];
            int q = m;
            while (q > 0 && windowPitches_[order_[q - 1]] > windowPitches_[o]) {
                order_[q] = order_[q - 1];
                q -= 1;
            }
            order_[q] = o;
        }
    }
    double total = 0;
    for (int m = 0; m < n; ++m) total += windowWeights_[order_[m]];
    double running = 0;
    for (int m = 0; m < n; ++m) {
        running += windowWeights_[order_[m]];
        if (running >= total / 2) return windowPitches_[order_[m]];
    }
    return windowPitches_[order_[n - 1]];
}

double PitchSettler::slope(int first, int last) const {
    int n = last - first + 1;
    if (n < 3) return std::numeric_limits<double>::infinity();
    double meanX = double(n - 1) / 2;
    double meanY = 0;
    for (int k = first; k <= last; ++k) meanY += p(k);
    meanY /= double(n);
    double sxy = 0, sxx = 0;
    for (int k = first; k <= last; ++k) {
        double x = double(k - first) - meanX;
        sxy += x * (p(k) - meanY);
        sxx += x * x;
    }
    return std::fabs(sxy / sxx);
}

}  // namespace l2s
