// A small in-place radix-2 FFT, enough for the pitch analyzer's harmonic comb: one
// real transform of a power-of-two length at a time, with its twiddles and bit
// reversal worked out once up front so nothing allocates per call.
//
// The real transform of length N is computed as a complex transform of length N/2
// over the even/odd samples, then split back apart — the usual trick, and the same
// thing vDSP's `fft_zrip` does on iOS.
#pragma once

#include <cmath>
#include <vector>
#include <cstdint>

namespace l2s {

class RealFFT {
public:
    explicit RealFFT(int length) : n_(length), half_(length / 2) {
        cosTable_.resize(half_ / 2 + 1);
        sinTable_.resize(half_ / 2 + 1);
        // A butterfly's twiddle index is always below N/4 (k < size/2 and
        // step = (N/2)/size), so the first quarter of the circle is all it reads.
        for (int k = 0; k <= half_ / 2; ++k) {
            double angle = -2.0 * M_PI * k / half_;
            cosTable_[k] = (float) std::cos(angle);
            sinTable_[k] = (float) std::sin(angle);
        }
        splitCos_.resize(half_);
        splitSin_.resize(half_);
        for (int k = 0; k < half_; ++k) {
            double angle = -2.0 * M_PI * k / n_;
            splitCos_[k] = (float) std::cos(angle);
            splitSin_[k] = (float) std::sin(angle);
        }
        reversed_.resize(half_);
        int bits = 0;
        while ((1 << bits) < half_) ++bits;
        for (int i = 0; i < half_; ++i) {
            int r = 0;
            for (int b = 0; b < bits; ++b) if (i & (1 << b)) r |= 1 << (bits - 1 - b);
            reversed_[i] = r;
        }
        re_.resize(half_);
        im_.resize(half_);
    }

    int length() const { return n_; }

    /// The magnitude of each of the first N/2 bins of the real signal `input`
    /// (length N), written to `magnitude` (room for N/2). Bin 0 is the DC term.
    void magnitudes(const float* input, float* magnitude) {
        for (int i = 0; i < half_; ++i) {
            int r = reversed_[i];
            re_[r] = input[2 * i];
            im_[r] = input[2 * i + 1];
        }
        // Iterative radix-2 over the N/2 complex points.
        for (int size = 2; size <= half_; size <<= 1) {
            int halfSize = size >> 1;
            int step = half_ / size;
            for (int start = 0; start < half_; start += size) {
                for (int k = 0; k < halfSize; ++k) {
                    int t = k * step;
                    float wr = twiddleCos(t), wi = twiddleSin(t);
                    int a = start + k, b = a + halfSize;
                    float xr = re_[b] * wr - im_[b] * wi;
                    float xi = re_[b] * wi + im_[b] * wr;
                    re_[b] = re_[a] - xr;
                    im_[b] = im_[a] - xi;
                    re_[a] += xr;
                    im_[a] += xi;
                }
            }
        }
        // Split the even/odd transforms back into the real signal's spectrum.
        magnitude[0] = std::fabs(re_[0] + im_[0]);
        for (int k = 1; k < half_; ++k) {
            float ar = re_[k], ai = im_[k];
            float br = re_[half_ - k], bi = -im_[half_ - k];
            float er = 0.5f * (ar + br), ei = 0.5f * (ai + bi);
            float orr = 0.5f * (ai - bi), oi = -0.5f * (ar - br);
            float wr = splitCos_[k], wi = splitSin_[k];
            float xr = er + (orr * wr - oi * wi);
            float xi = ei + (orr * wi + oi * wr);
            magnitude[k] = std::sqrt(xr * xr + xi * xi);
        }
    }

private:
    float twiddleCos(int t) const { return cosTable_[t]; }
    float twiddleSin(int t) const { return sinTable_[t]; }

    int n_;
    int half_;
    std::vector<float> cosTable_, sinTable_;
    std::vector<float> splitCos_, splitSin_;
    std::vector<int> reversed_;
    std::vector<float> re_, im_;
};

}  // namespace l2s
