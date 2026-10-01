// How the singer's pitch line trades delay against steadiness, and the stage that
// holds the analyzer's answer back to take out what only hindsight can tell from
// singing. A port of the iOS PitchSettler, constants and all.
#pragma once

#include <vector>
#include <cmath>

namespace l2s {

/// The "Pitch detection" setting: 0 fastest, 1 balanced, 2 most accurate.
enum class PitchDetection : int {
    Fastest = 0,
    Balanced = 1,
    MostAccurate = 2,
};

/// How far behind the voice a choice holds the line on top of the fastest one.
inline double lookAheadSeconds(PitchDetection detection) {
    switch (detection) {
        case PitchDetection::Fastest: return 0.0;
        case PitchDetection::Balanced: return 0.02;
        case PitchDetection::MostAccurate: return 0.08;
    }
    return 0.0;
}

class PitchSettler {
public:
    explicit PitchSettler(int lookAhead);

    /// Take the reading of the next analysis (NaN: nothing sung) and its level, and
    /// return what to draw for the analysis `lookAhead` before it (NaN for nothing).
    double push(double pitch, float level);

    int lookAhead() const { return lookAhead_; }

private:
    static constexpr float kQuietShare = 0.2f;
    static constexpr int kLoudnessSpan = 30;
    static constexpr int kShortestNote = 12;
    static constexpr double kSteadySlope = 0.1;
    static constexpr double kWander = 0.3;
    static constexpr int kEdgeSpan = 12;
    static constexpr double kSlideSlope = 0.08;
    static constexpr int kSlideSpan = 12;
    static constexpr int kCapacity = 64;

    double p(int k) const { return pitches_[k & (kCapacity - 1)]; }
    float level(int k) const { return levels_[k & (kCapacity - 1)]; }
    double settle(int j, int i);
    double heldNote(int first, int last, int runStart);
    double slope(int first, int last) const;

    int lookAhead_;
    int shortest_;
    int slideReach_;

    double pitches_[kCapacity];
    float levels_[kCapacity];
    int runStarts_[kCapacity];
    int count_ = 0;
    int settledRun_ = -1;

    std::vector<double> windowPitches_;
    std::vector<double> windowWeights_;
    std::vector<int> order_;
};

}  // namespace l2s
