// The piano and the guitar, drawn as what they are: a string set moving by a hammer
// or a pick, heard through a soundboard or a guitar body. A port of the iOS app's
// StringSynth: every partial an exact whole multiple of the note's frequency (the
// note is the pitch the singer is asked to hit), highs that ring out first, a burst
// of band-limited noise for the strike, and the loudness the upper partials lose
// given back to the note as a whole.
#pragma once

#include <vector>
#include <cstdint>

namespace l2s {

struct StringResonance {
    double frequency;
    double gain;
    double q;
};

struct StringInstrument {
    double excitationPoint;
    double excitationFloor;
    double harmonicTilt;
    double brightness;
    double rolloffOrder;
    double radiationCutoff;
    std::vector<StringResonance> resonances;
    double maxFrequency;
    double attackTime;
    double decayTime;
    double keyTracking;
    double partialDamping;
    double dampingExponent;
    double releaseTime;
    double noiseLevel;
    double noiseTime;
    double noiseLow;
    double noiseHigh;
    double level;
    double levelTracking;

    static const StringInstrument& piano();
    static const StringInstrument& guitar();

    double amplitude(int harmonic, double frequency) const;
    double damping(double frequency) const;
};

class StringVoiceBank {
public:
    static constexpr int kMaxPartials = 64;

    StringVoiceBank(int voices, double sampleRate);

    void start(int voice, int pitch, const StringInstrument& instrument);
    void release(int voice);
    bool isFinished(int voice) const { return notes_[voice].isFinished; }
    double nextSample(int voice);

private:
    static constexpr int kBlockLength = 64;
    static constexpr double kSilence = 1e-6;
    static constexpr double kNoteSilence = 2e-4;
    static constexpr double kMaxHold = 2.0;

    struct Note {
        int partialCount = 0;
        int blockPosition = kBlockLength;
        double decay = 1.0;
        double decayFade = 1.0;
        double initialPower = 0.0;
        double hold = 1.0;
        int attackLength = 1;
        int attackPosition = 0;
        bool isReleased = false;
        double release = 1.0;
        double releaseFade = 1.0;
        double noise = 0.0;
        double noiseFade = 1.0;
        double noiseUpper = 0.0;
        double noiseLower = 0.0;
        double upperCoefficient = 0.0;
        double lowerCoefficient = 0.0;
        bool isFinished = true;
    };

    double nextRandom();
    void sumPartials(int voice, Note& note);

    int voiceCount_;
    double sampleRate_;
    std::vector<double> real_, imaginary_, turnCos_, turnSin_, amplitude_, fade_, tone_;
    std::vector<Note> notes_;
    uint64_t randomState_ = 0x9E3779B97F4A7C15ull;
};

}  // namespace l2s
