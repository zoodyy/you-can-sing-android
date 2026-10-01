#include "string_synth.h"
#include <algorithm>
#include <cmath>

namespace l2s {

const StringInstrument& StringInstrument::piano() {
    static const StringInstrument instrument{
        /*excitationPoint*/ 0.12, /*excitationFloor*/ 0.15,
        /*harmonicTilt*/ 0.75, /*brightness*/ 2600, /*rolloffOrder*/ 1.2,
        /*radiationCutoff*/ 160,
        /*resonances*/ {
            {320, 0.7, 0.9},     // mud dip
            {1800, 1.2, 1},      // presence
        },
        /*maxFrequency*/ 9000,
        /*attackTime*/ 0.0015,
        /*decayTime*/ 3.5, /*keyTracking*/ 0.55,
        /*partialDamping*/ 0.8, /*dampingExponent*/ 1.2,
        /*releaseTime*/ 0.09,
        /*noiseLevel*/ 0.12, /*noiseTime*/ 0.006, /*noiseLow*/ 200, /*noiseHigh*/ 2500,
        /*level*/ 0.042, /*levelTracking*/ -2.1};
    return instrument;
}

const StringInstrument& StringInstrument::guitar() {
    static const StringInstrument instrument{
        0.18, 0.1,
        0.85, 3500, 1.3,
        180,
        {
            {100, 1.8, 5},       // air cavity
            {220, 1.3, 5},       // top plate
            {380, 0.7, 1},       // mud dip
            {2800, 1.35, 1},     // presence
        },
        8000,
        0.001,
        1.6, 0.5,
        1.0, 1.4,
        0.1,
        0.18, 0.004, 1500, 6000,
        0.0305, -1.4};
    return instrument;
}

double StringInstrument::amplitude(int n, double f) const {
    double h = double(n);
    double strike = std::max(std::fabs(std::sin(h * M_PI * excitationPoint)), excitationFloor);
    double tilt = std::pow(h, -harmonicTilt);
    double rolloff = 1 / std::sqrt(1 + std::pow(f / brightness, 2 * rolloffOrder));
    double ratio = f / radiationCutoff;
    double radiation = ratio / std::sqrt(1 + ratio * ratio);
    double colour = 1.0;
    for (const auto& r : resonances) {
        double detuning = f / r.frequency - r.frequency / f;
        colour *= 1 + (r.gain - 1) / (1 + r.q * r.q * detuning * detuning);
    }
    return strike * tilt * rolloff * radiation * colour;
}

double StringInstrument::damping(double f) const {
    return partialDamping * std::pow(f / 1000, dampingExponent);
}

StringVoiceBank::StringVoiceBank(int voices, double sampleRate)
    : voiceCount_(voices), sampleRate_(sampleRate) {
    int slots = voices * kMaxPartials;
    real_.assign(slots, 0);
    imaginary_.assign(slots, 0);
    turnCos_.assign(slots, 0);
    turnSin_.assign(slots, 0);
    amplitude_.assign(slots, 0);
    fade_.assign(slots, 0);
    tone_.assign(voices * kBlockLength, 0);
    notes_.assign(voices, Note());
}

double StringVoiceBank::nextRandom() {
    randomState_ ^= randomState_ << 13;
    randomState_ ^= randomState_ >> 7;
    randomState_ ^= randomState_ << 17;
    return double(randomState_ >> 11) * 0x1p-53;
}

void StringVoiceBank::start(int voice, int pitch, const StringInstrument& instrument) {
    double fundamental = 440 * std::pow(2.0, double(pitch - 69) / 12);
    double ceiling = std::min(instrument.maxFrequency, sampleRate_ * 0.45);
    int count = std::max(1, std::min(kMaxPartials, int(ceiling / fundamental)));
    int base = voice * kMaxPartials;

    double power = 0;
    for (int n = 1; n <= count; ++n) {
        int i = base + n - 1;
        double frequency = fundamental * double(n);
        double turn = 2 * M_PI * frequency / sampleRate_;
        turnCos_[i] = std::cos(turn);
        turnSin_[i] = std::sin(turn);
        double phase = 2 * M_PI * nextRandom();
        real_[i] = std::cos(phase);
        imaginary_[i] = std::sin(phase);
        double lvl = instrument.amplitude(n, frequency);
        amplitude_[i] = lvl;
        power += lvl * lvl;
        fade_[i] = std::exp(-instrument.damping(frequency) / sampleRate_);
    }
    double noteLevel = instrument.level
        * std::pow(10.0, instrument.levelTracking * double(pitch - 60) / 12 / 20);
    double scale = power > 0 ? noteLevel / std::sqrt(power / 2) : 0;
    for (int i = base; i < base + count; ++i) amplitude_[i] *= scale;

    double keyScale = std::pow(2.0, -double(pitch - 60) / 12 * instrument.keyTracking);
    Note note;
    note.partialCount = count;
    note.initialPower = power * scale * scale;
    note.decayFade = std::exp(-1 / (instrument.decayTime * keyScale * sampleRate_));
    note.attackLength = std::max(1, int(instrument.attackTime * sampleRate_));
    note.releaseFade = std::exp(-1 / (instrument.releaseTime * sampleRate_));

    double upper = 1 - std::exp(-2 * M_PI * instrument.noiseHigh / sampleRate_);
    double lower = 1 - std::exp(-2 * M_PI * instrument.noiseLow / sampleRate_);
    double whiteVariance = 1.0 / 3;
    double bandVariance = whiteVariance * (upper / (2 - upper) + lower / (2 - lower)
        - 2 * upper * lower / (1 - (1 - upper) * (1 - lower)));
    note.upperCoefficient = upper;
    note.lowerCoefficient = lower;
    note.noise = bandVariance > 0 ? instrument.noiseLevel * noteLevel / std::sqrt(bandVariance) : 0;
    note.noiseFade = std::exp(-1 / (instrument.noiseTime * sampleRate_));
    note.isFinished = false;
    notes_[voice] = note;
}

void StringVoiceBank::release(int voice) {
    notes_[voice].isReleased = true;
}

double StringVoiceBank::nextSample(int voice) {
    Note& note = notes_[voice];
    if (note.isFinished) return 0;

    if (note.blockPosition == kBlockLength) {
        sumPartials(voice, note);
        note.blockPosition = 0;
    }
    double envelope = note.decay * note.release;
    if (note.attackPosition < note.attackLength) {
        envelope *= 0.5 - 0.5 * std::cos(M_PI * double(note.attackPosition) / double(note.attackLength));
        note.attackPosition += 1;
    }
    double sample = tone_[voice * kBlockLength + note.blockPosition] * envelope;
    note.blockPosition += 1;
    note.decay *= note.decayFade;
    if (note.isReleased) note.release *= note.releaseFade;

    if (note.noise > kSilence) {
        double white = 2 * nextRandom() - 1;
        note.noiseUpper += note.upperCoefficient * (white - note.noiseUpper);
        note.noiseLower += note.lowerCoefficient * (white - note.noiseLower);
        sample += (note.noiseUpper - note.noiseLower) * note.noise;
        note.noise *= note.noiseFade;
    }

    if (note.decay * note.release < kNoteSilence && note.noise <= kSilence) {
        note.isFinished = true;
    }
    return sample;
}

void StringVoiceBank::sumPartials(int voice, Note& note) {
    double* out = tone_.data() + voice * kBlockLength;
    const int length = kBlockLength;
    for (int j = 0; j < length; ++j) out[j] = 0;

    int base = voice * kMaxPartials;
    int end = base + note.partialCount;
    double power = 0;
    for (int i = base; i < end; ++i) {
        double x = real_[i];
        double y = imaginary_[i];
        double a = amplitude_[i];
        const double c = turnCos_[i], s = turnSin_[i], f = fade_[i];
        for (int j = 0; j < length; ++j) {
            double turned = x * c - y * s;
            y = y * c + x * s;
            x = turned;
            out[j] += y * a;
            a *= f;
        }
        real_[i] = x;
        imaginary_[i] = y;
        amplitude_[i] = a;
        power += a * a;
    }

    double target = power > 0 ? std::min(kMaxHold, std::sqrt(note.initialPower / power)) : kMaxHold;
    double step = (target - note.hold) / double(length);
    for (int j = 0; j < length; ++j) out[j] *= note.hold + step * double(j + 1);
    note.hold = target;

    while (note.partialCount > 1 && amplitude_[base + note.partialCount - 1] < kSilence) {
        note.partialCount -= 1;
    }
}

}  // namespace l2s
