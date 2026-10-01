// Turns a stream of microphone samples into the pitch being sung, as a fractional
// MIDI note number, or "nothing" while nothing is being sung.
//
// A line-for-line port of the iOS app's PitchAnalyzer (McLeod-style normalised
// correlation over a window a fixed number of periods long, a harmonic comb to
// settle the octave, and a small state machine that confirms notes and jumps),
// with every tuning constant kept exactly as it was tuned against recordings.
// Pure signal processing: nothing here allocates once constructed.
#pragma once

#include <memory>
#include <vector>
#include <cmath>
#include "fft.h"
#include "pitch_settler.h"

namespace l2s {

class PitchAnalyzer {
public:
    // The range searched, in Hz: a little below C2 and a little above C6.
    static constexpr double kLowestFrequency = 60.0;
    static constexpr double kHighestFrequency = 1400.0;

    PitchAnalyzer(double sampleRate, PitchDetection detection);

    /// Feed the next `count` samples. The pitch is brought up to date as they go in.
    void process(const float* samples, int count);

    /// The pitch to show as a fractional MIDI note, or NaN while nothing is sung.
    double pitch() const { return pitch_; }

    /// Switch the look-ahead stage without starting over. Allocates, so it belongs on
    /// the analysis thread, never the audio one.
    void use(PitchDetection detection);

    double sampleRate() const { return sampleRate_; }

private:
    static constexpr double kAnalysisInterval = 0.005;
    static constexpr float kPeriodsCompared = 1.5f;
    static constexpr double kShortestWindow = 0.004;
    static constexpr float kSilenceLevel = 0.012f;
    static constexpr float kCandidateShare = 0.6f;
    static constexpr int kMaxCandidates = 8;
    static constexpr float kOctaveShare = 0.9f;
    static constexpr float kCombShare = 0.5f;
    static constexpr double kCombWeight = 0.7;
    static constexpr double kContinuityBonus = 0.1;
    static constexpr double kContinuityRange = 1.0;
    static constexpr float kStartClarity = 0.8f;
    static constexpr float kWeakStartClarity = 0.4f;
    static constexpr int kWeakStartConfirmations = 3;
    static constexpr double kWeakStartTolerance = 0.7;
    static constexpr double kStartTolerance = 1.5;
    static constexpr float kHoldClarity = 0.8f;
    static constexpr float kHoldPeriods = 6.0f;
    static constexpr float kLongHoldClarity = 0.3f;
    static constexpr float kReleaseLevel = 0.15f;
    static constexpr double kJumpToConfirm = 1.5;

    static int lookAheadAnalyses(PitchDetection detection);
    static std::unique_ptr<PitchSettler> makeSettler(PitchDetection detection);

    void append(const float* samples, int n);
    void runningEnergy(const float* values, int count, double* totals);
    int windowFor(int lag) const;
    void silence();
    void analyse();
    float correlation(int lag, int window, int available) const;
    int combChoice(float best, int available);
    void spectrum(int length);
    double comb(double frequency) const;
    double amplitude(double f) const;

    double sampleRate_;
    double pitch_ = NAN;
    double tracked_ = NAN;
    std::unique_ptr<PitchSettler> settler_;

    int hop_;
    int capacity_;
    int minLag_;
    int maxLag_;
    int decimation_;
    int shortestWindowSamples_;

    std::vector<float> history_;
    int filled_ = 0;
    int sinceAnalysis_ = 0;

    // Second-order Butterworth high-pass at 50 Hz (direct form I).
    double b0_, b1_, b2_, a1_, a2_;
    double x1_ = 0, x2_ = 0, y1_ = 0, y2_ = 0;
    std::vector<float> filtered_;

    std::vector<double> energy_;
    std::vector<double> squares_;
    std::vector<float> reduced_;
    std::vector<double> reducedEnergy_;
    std::vector<float> coarse_;
    std::vector<float> refineScores_;
    double candidateLags_[kMaxCandidates];
    float candidateScores_[kMaxCandidates];
    double candidateCombs_[kMaxCandidates];
    int candidateCount_ = 0;

    int fftLength_;
    std::unique_ptr<RealFFT> fft_;
    std::vector<float> fftInput_;
    std::vector<float> magnitude_;
    std::vector<float> taper_;
    int taperLength_ = 0;

    bool showing_ = false;
    double pending_[kWeakStartConfirmations + 1];
    int pendingCount_ = 0;
    double jumpCandidate_ = NAN;
    float notePeak_ = 0;
};

}  // namespace l2s
