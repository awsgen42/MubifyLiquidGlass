// Host test, from mre/:
// c++ -std=c++20 -O2 src/main/cpp/mre.cpp src/test/cpp/mre_test.cpp -o /tmp/mre-test && /tmp/mre-test
#include "../../main/cpp/mre.h"
#include <assert.h>
#include <stdio.h>

namespace {
using E = mre::Engine;

float absf(float n) { return n < 0 ? -n : n; }
bool near(float a, float b, float tolerance = .00001f) { return absf(a - b) <= tolerance; }

struct Driver {
    E core;
    int kind;
    float f[E::kFrameSize + 1];
    explicit Driver(int type) : kind(type) { core.reset(1, .25f); }

    bool step(float dt, float target, int phase, bool reduced = false) {
        f[E::kFrameSize] = -1234.f;
        bool again = core.step(dt, kind, target, phase, reduced, f);
        assert(f[E::kFrameSize] == -1234.f);
        for (int i = 0; i < E::kFrameSize; ++i) assert(__builtin_isfinite(f[i]));
        assert(f[0] >= 0 && f[0] <= (kind == E::Navigation ? 2 : 1));
        assert(f[1] >= 0 && f[1] <= 1 && f[2] >= 0 && f[2] <= 1);
        assert(absf(f[3]) <= 1 && absf(f[31]) <= 1);
        assert(f[4] >= 1 && f[4] <= 1.32f && f[5] >= 1 && f[5] <= 1.31f);
        assert(f[6] >= 0 && f[6] <= .06f && f[7] >= 0 && f[7] <= 1);
        assert(f[8] >= 0 && f[8] <= 1);
        assert(f[9] == 4 && f[10] >= 0 && f[10] <= 15);
        for (int i = 0; i < E::LayerCount; ++i) assert(f[11 + 5 * i] == i);
        assert(f[12] == .5f && f[13] == .5f && f[14] == 1 && f[15] == 1);
        assert(near(f[17], f[19] * .5f));
        assert(f[23] == .5f);
        if (kind != E::Navigation) {
            const bool hasFill = kind == E::Slider || kind == E::Switch;
            assert(f[6] == 0 && f[19] == (hasFill ? f[0] : 0.f) && near(f[22], f[0]));
            for (int i = 0; i < 4; ++i) assert(f[27 + i] == f[22 + i]);
            if (kind == E::Menu) {
                assert(f[24] == f[4] && f[25] == f[5]);
                assert(f[24] <= 1.03f && f[25] <= 1.03f);
                if (!again) {
                    assert(f[24] == 1 && f[25] == 1 && f[1] == 0 && f[2] == 0);
                    assert(f[3] == 0 && f[8] == 0 && f[31] == 0);
                }
            }
            if (kind == E::Button) {
                assert(f[24] == f[25] && f[24] == f[4] && f[24] <= 1.12f);
                const float stretched = 1.f + (f[24] - 1.f) * 1.5f;
                assert(22.f * stretched + 2.f < 30.f);
                if (f[3] == 0.f) assert(f[8] == 0.f);
            }
            if (kind == E::Switch) {
                assert(f[24] <= 1.20f && f[25] <= 1.18f);
                assert(1.f + (f[24] - 1.f) * 1.5f <= 1.30f);
                assert(1.f + (f[25] - 1.f) * 1.5f <= 1.27f);
            }
        } else {
            assert(f[19] == 0 && near(f[22], (f[0] + .5f) / 3.f));
            assert(near(f[24], f[4] / 3) && near(f[25], f[5] * (58.f / 68.f)));
            // The ink layer stays fixed during expansion.
            for (int i = 0; i < 4; ++i) assert(f[27 + i] == f[12 + i]);
        }
        return again;
    }

    void settle(float target, int phase) {
        int frames = 0;
        while (step(1.f / 120, target, phase)) { ++frames; assert(frames < 144); }
        assert(!step(1.f / 120, target, phase));
        assert(f[10] == 0);
    }
};

void holdAndRelease() {
    Driver d(E::Navigation);
    assert(!d.step(0, 1, E::Release));
    assert(d.f[10] == 15 && d.f[0] == 1);
    assert(!d.step(.016f, 1, E::Release) && d.f[10] == 0);
    assert(d.step(.016f, 1, E::Drag));
    assert(d.f[2] > d.f[1] && d.f[1] > 0);
    assert(static_cast<int>(d.f[10]) == 13); // rail, lens and foreground
    d.settle(1, E::Drag);
    assert(d.f[4] == 1.25f && d.f[5] == 1.30f && d.f[6] > 0);
    assert(d.f[25] > 1.10f && d.f[25] < 1.12f);
    assert(d.f[8] == 0 && d.f[31] == 0);
    d.settle(1, E::Release);
    assert(d.f[4] == 1 && d.f[5] == 1 && d.f[6] == 0);
    d.settle(1.43f, E::Drag);
    assert(d.f[0] == 1.43f);
    d.settle(1.43f, E::Release);
    assert(d.f[0] == 1);
    d.settle(1.5f, E::Release);
    assert(d.f[0] == 2);
}

void pulseAndRetarget() {
    Driver d(E::Navigation);
    assert(d.step(0, 2, E::Tap));
    assert(d.step(.064f, 2, E::Release));
    assert(d.f[0] > 1 && d.f[0] < 2 && d.f[1] > .7f && d.f[8] > 0 && d.f[31] > 0);
    const float before = d.f[0], velocity = d.f[3];
    assert(d.step(0, 0, E::Tap));
    assert(d.f[0] == before && d.f[3] == velocity);
    assert(d.step(.030f, 0, E::Release) && d.f[31] < 0);
    d.settle(0, E::Release);
    assert(d.f[0] == 0 && d.f[8] == 0);
    d.step(.03f, 2, E::Tap);
    d.settle(0, E::Cancel);
    assert(d.f[0] == 0 && d.f[1] == 0 && d.f[2] == 0);
}

void sliderMotion() {
    Driver d(E::Slider);
    assert(!d.step(0, .25f, E::Release));
    assert(d.f[0] == .25f && d.f[4] == 1);
    assert(d.step(.05f, .9f, E::Drag));
    assert(d.f[0] > .82f && d.f[0] < .9f && d.f[31] > 0);
    assert(static_cast<int>(d.f[10]) == 14);
    d.settle(.9f, E::Drag);
    assert(near(d.f[4], 1.14f) && near(d.f[5], 1.20f));
    d.step(.016f, .2f, E::Drag);
    assert(d.f[3] < 0 && d.f[31] < 0);
    d.settle(.25f, E::Cancel);
    assert(d.f[0] == .25f && d.f[1] == 0);
    d.settle(-2, E::Release);
    assert(d.f[19] == 0);
    d.settle(9, E::Release);
    assert(d.f[19] == 1);
}

void switchMotion() {
    Driver d(E::Switch);
    assert(!d.step(0, 0, E::Release));
    assert(d.f[0] == 0 && d.f[24] == 1 && d.f[25] == 1 && d.f[10] == 15);
    assert(d.step(.048f, 1, E::Tap));
    assert(d.f[0] > .35f && d.f[0] < .65f && d.f[8] > .5f);
    assert(d.f[10] == 15);
    const float x = d.f[0], speed = d.f[3];
    assert(d.step(0, 0, E::Tap) && d.f[0] == x && d.f[3] == speed);
    d.settle(0, E::Release);
    assert(d.f[24] == 1 && d.f[25] == 1 && d.f[8] == 0);

    d.settle(.49f, E::Drag);
    assert(d.f[0] == .49f && near(d.f[24], 1.13f) && near(d.f[25], 1.175f));
    assert(d.step(0, .49f, E::Release));
    assert(d.f[0] == .49f && d.f[1] == 1);
    d.settle(.49f, E::Release);
    assert(d.f[0] == 0 && d.f[2] == 0);
    // The greatest float below 0.5 must not round up during quantization.
    assert(!d.step(0, 0x1.fffffep-2f, E::Release, true) && d.f[0] == 0);
    d.settle(.5f, E::Drag);
    d.settle(.5f, E::Release);
    assert(d.f[0] == 1 && d.f[19] == 1 && d.f[1] == 0);
    d.settle(.15f, E::Drag);
    d.settle(1, E::Cancel);
    assert(d.f[0] == 1 && d.f[8] == 0);

    d.step(.022f, 0, E::Tap);
    assert(!d.step(0, .35f, E::Drag, true) && d.f[0] == .35f);
    assert(!d.step(0, .35f, E::Release, true) && d.f[0] == 0);
    assert(d.f[1] == 0 && d.f[2] == 0 && d.f[8] == 0 && d.f[31] == 0);
    d.core.reset(0, 1);
    assert(!d.step(0, 1, E::Release) && d.f[0] == 1 && d.f[10] == 15);
}

void buttonPulse() {
    Driver d(E::Button);
    assert(!d.step(0.f, 1.f, E::Release));
    assert(d.f[0] == .5f && d.f[24] == 1.f && d.f[10] == 15);
    // Both down and up can have arrived before the next display frame.
    assert(d.step(0.f, .1f, E::Tap));
    assert(d.step(.032f, .9f, E::Release));
    assert(d.f[0] == .5f && d.f[31] == 0.f && d.f[24] > 1.03f);
    assert(d.f[3] > 0.f && d.f[8] > .25f && d.f[10] == 12);
    assert(d.step(.096f, .5f, E::Release));
    assert(d.f[3] < 0.f && d.f[8] > 0.f && d.f[31] == 0.f);
    const float width = d.f[24], speed = d.f[3];
    assert(d.step(0.f, .5f, E::Tap));
    assert(d.f[24] == width && d.f[3] == speed);
    d.settle(.1f, E::Release);
    assert(d.f[0] == .5f && d.f[24] == 1.f && d.f[8] == 0.f);
    d.settle(.5f, E::Drag);
    assert(near(d.f[24], 1.11f) && d.f[8] == 0.f && d.f[3] == 0.f);
    assert(d.step(.02f, .5f, E::Cancel) && d.f[24] < 1.11f);
    d.settle(.5f, E::Release);
}

void buttonDrag() {
    Driver d(E::Button);
    d.settle(.5f, E::Drag);
    assert(d.step(.02f, 1.f, E::Drag));
    assert(d.f[0] > .5f && d.f[3] > 0.f && d.f[31] > 0.f && d.f[8] > 0.f);
    const float x = d.f[0], speed = d.f[3];
    assert(d.step(0.f, 0.f, E::Drag) && d.f[0] == x && d.f[3] == speed);
    assert(d.step(.02f, 0.f, E::Drag) && d.f[3] < 0.f && d.f[31] < 0.f);
    d.settle(-3.f, E::Drag);
    assert(d.f[22] == 0.f && d.f[8] == 0.f && d.f[31] == 0.f);
    d.settle(.9f, E::Cancel);
    assert(d.f[22] == .5f && d.f[24] == 1.f);
    d.step(.04f, .9f, E::Drag);
    assert(!d.step(0.f, .9f, E::Drag, true));
    assert(d.f[0] == .5f && d.f[1] == 0.f && d.f[2] == 0.f && d.f[31] == 0.f);
    assert(!d.step(.015f, 0.f, E::Tap, true) && d.f[8] == 0.f && d.f[24] == 1.f);
    d.settle(0.f, E::Release);
}

void menuMorph() {
    Driver d(E::Menu);
    for (int end = 1; end >= 0; --end) {
        const float start = 1.f - end, sign = end ? 1.f : -1.f;
        d.core.reset(0, start);
        assert(!d.step(0, start, E::Release) && d.f[0] == start && d.f[10] == 15);
        assert(d.step(0, end, E::Tap) && d.f[0] == start);
        float previous = start;
        int frames = 0;
        do {
            ++frames;
            bool active = d.step(1.f / 120, end, E::Release);
            assert(sign * (d.f[0] - previous) > 0 && d.f[10] == 12);
            if (frames == 6) {
                assert(d.f[24] > 1.01f && d.f[25] > 1.01f);
                assert(sign * d.f[3] > .5f && sign * d.f[31] > .5f);
                assert(d.f[2] > .5f && d.f[8] > .5f);
            }
            if (!active) break;
            previous = d.f[0];
            assert(frames < 40);
        } while (true);
        assert(frames >= 27 && frames <= 40 && d.f[0] == end);
        assert(!d.step(.016f, end, E::Release) && d.f[10] == 0);
        assert(!d.step(.016f, end, E::Tap) && d.f[10] == 0);
    }
}

void menuReversal() {
    Driver d(E::Menu);
    assert(d.step(0, 1, E::Tap) && d.f[0] == .25f);
    assert(d.step(.055f, 1, E::Release));
    const float x = d.f[0], v = d.f[3], w = d.f[24], flex = d.f[31];
    assert(d.step(0, 0, E::Tap) && d.f[10] == 0);
    assert(d.f[0] == x && d.f[3] == v && d.f[24] == w && d.f[31] == flex);
    assert(d.step(.055f, 0, E::Release) && d.f[3] < 0 && d.f[31] < 0);
    assert(!d.step(0, 1, E::Tap, true) && d.f[0] == 1 && d.f[10] == 12);
    assert(!d.step(0, 0, E::Tap, true) && d.f[0] == 0 && d.f[10] == 12);
    assert(!d.step(.016f, 0, E::Release) && d.f[10] == 0);
}

void reducedMotionAndReset() {
    Driver d(E::Navigation);
    d.step(.05f, 2, E::Tap);
    assert(!d.step(0, 1.7f, E::Drag, true));
    assert(d.f[0] == 1.7f && d.f[1] == 0 && d.f[2] == 0);
    assert(d.f[3] == 0 && d.f[8] == 0 && d.f[31] == 0);
    assert(!d.step(0, 1.7f, E::Release, true) && d.f[0] == 2);
    d.core.reset(0, .67f);
    assert(!d.step(0, 0, E::Release) && d.f[10] == 15 && d.f[0] == 0);
    d.kind = E::Slider;
    assert(!d.step(0, .67f, E::Release) && d.f[0] == .67f && d.f[10] == 15);
}

void timing(int kind) {
    Driver a(kind), b(kind), c(kind);
    a.step(0, 2, E::Tap); b.step(0, 2, E::Tap); c.step(0, 2, E::Tap);
    // Compare equal wall time at 60 / 90 / 120 Hz, including the pulse cutoff.
    for (int i = 0; i < 12; ++i) {
        for (int j = 0; j < 2; ++j) a.step(1.f / 60, 2, E::Release);
        for (int j = 0; j < 3; ++j) b.step(1.f / 90, 2, E::Release);
        for (int j = 0; j < 4; ++j) c.step(1.f / 120, 2, E::Release);
        for (int k = 0; k < 9; ++k) {
            assert(near(a.f[k], b.f[k], .0005f));
            assert(near(a.f[k], c.f[k], .0005f));
        }
    }
    a.core.reset(0, 0); b.core.reset(0, 0);
    a.step(10.f, 2, E::Tap);
    b.step(.1f, 2, E::Tap);
    for (int i = 0; i < 32; ++i) assert(a.f[i] == b.f[i]);
}

void liquidReversal(int kind) {
    Driver d(kind);
    const bool nav = kind == E::Navigation;
    const float center = nav ? 1.f : .5f;
    const float end = nav ? 2.f : 1.f;
    d.settle(center, E::Drag);
    const float heldW = d.f[4], heldH = d.f[5], heldBend = d.f[7];
    assert(d.step(.018f, end, E::Drag));
    assert(d.f[3] > .99f && d.f[31] > 0.f && d.f[31] < d.f[3]);
    assert(d.f[4] > heldW && d.f[5] < heldH);
    assert(d.f[7] > .94f && d.f[8] > .90f);
    const float width = d.f[4], shear = d.f[31];
    assert(d.step(0.f, 0.f, E::Drag) && d.f[4] == width && d.f[31] == shear);
    // The finger reverses. Directional light trails it very briefly but the
    // width must not collapse as the heading crosses zero.
    assert(d.step(.004f, 0.f, E::Drag));
    assert(d.f[3] < 0.f && d.f[31] > 0.f && d.f[31] < shear);
    assert(d.f[4] > heldW + .022f && d.f[7] > heldBend);
    assert(d.step(.012f, 0.f, E::Drag));
    assert(d.f[31] < 0.f && d.f[8] > .9f);
    int frames = 0;
    while (d.step(1.f / 120.f, 0.f, E::Drag)) {
        assert(++frames < 30);
        if (d.f[3] == 0.f) assert(d.f[8] == 0.f);
    }
    assert(d.f[31] == 0.f && d.f[8] == 0.f && d.f[7] == heldBend);
    assert(d.f[4] == heldW && d.f[5] == heldH);
    assert(!d.step(.016f, 0.f, E::Drag) && d.f[10] == 0.f);
    d.step(.016f, end, E::Drag);
    assert(!d.step(0.f, center, E::Cancel, true));
    assert(d.f[31] == 0.f && d.f[8] == 0.f && d.f[7] == .54f);
}

void velocityResponse() {
    for (int kind = E::Navigation; kind <= E::Button; ++kind) {
        Driver slow(kind), fast(kind);
        const float start = kind == E::Navigation ? 1.f : .5f;
        slow.settle(start, E::Drag);
        fast.settle(start, E::Drag);
        slow.step(.018f, start + .05f, E::Drag);
        fast.step(.018f, start + .50f, E::Drag);
        assert(fast.f[8] > slow.f[8]);
        assert(fast.f[4] > slow.f[4]);
        if (kind != E::Button) assert(fast.f[5] < slow.f[5]);
        if (kind == E::Navigation) assert(fast.f[6] > slow.f[6]);
        fast.settle(start + .50f, E::Drag);
        slow.settle(start + .05f, E::Drag);
        assert(fast.f[8] == 0.f && slow.f[8] == 0.f);
        assert(fast.f[4] == slow.f[4] && fast.f[5] == slow.f[5]);
    }
    // The soft knee leaves the top of the range usable after normalized
    // linear speed reaches 1. Quick flicks remain visibly distinguishable.
    Driver nearMax(E::Slider), max(E::Slider);
    nearMax.settle(.25f,E::Drag);
    max.settle(.25f,E::Drag);
    nearMax.step(.018f,.45f,E::Drag);
    max.step(.018f,.80f,E::Drag);
    assert(nearMax.f[3] > .90f && nearMax.f[3] < max.f[3] && max.f[3] == 1.f);
}

void directionalSymmetry() {
    Driver a(E::Navigation), b(E::Navigation);
    for (int i = 0; i < 160; ++i) {
        const float x = i % 9 < 4 ? 1.83f : .17f;
        const float dt = i % 7 == 0 ? .037f : 1.f / 120.f;
        assert(a.step(dt, x, E::Drag));
        assert(b.step(dt, 2.f - x, E::Drag));
        assert(near(a.f[0], 2.f - b.f[0]));
        assert(near(a.f[3], -b.f[3]));
        assert(near(a.f[31], -b.f[31]));
        for (int k = 4; k <= 8; ++k) assert(near(a.f[k], b.f[k]));
    }
    a.settle(1, E::Cancel);
    b.settle(1, E::Cancel);
    for (int i = 0; i < E::kFrameSize; ++i) assert(a.f[i] == b.f[i]);
}

void robustInputs() {
    Driver d(E::Slider);
    assert(!d.core.step(.01f, E::Slider, 1, E::Tap, false, nullptr));
    d.step(-.5f, .9f, E::Drag);
    assert(d.f[0] == .25f);
    d.step(__builtin_nanf(""), __builtin_inff(), E::Drag);
    assert(d.f[0] == .25f);
    d.step(.02f, __builtin_nanf(""), 99, true);
    assert(d.f[0] == 0);
    unsigned seed = 1;
    for (int i = 0; i < 32000; ++i) {
        seed = seed * 1664525u + 1013904223u;
        d.kind = (i / 250) % (E::Menu + 1);
        const float target = static_cast<float>(seed % 3000) / 1000.f - .5f;
        const float dt = static_cast<float>((seed >> 20) % 128) / 1000.f;
        d.step(dt, target, (seed >> 15) & 3, (i % 29) == 0);
    }
}
} // namespace

int main() {
    holdAndRelease();
    pulseAndRetarget();
    sliderMotion();
    switchMotion();
    reducedMotionAndReset();
    buttonPulse();
    buttonDrag();
    menuMorph();
    menuReversal();
    timing(E::Navigation);
    timing(E::Button);
    timing(E::Menu);
    liquidReversal(E::Navigation);
    liquidReversal(E::Slider);
    liquidReversal(E::Switch);
    velocityResponse();
    directionalSymmetry();
    robustInputs();
    puts("MRE host tests passed (18 groups including 32,000 mixed input frames)");
    return 0;
}
