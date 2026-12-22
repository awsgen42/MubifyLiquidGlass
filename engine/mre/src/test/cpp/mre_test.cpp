// Host test, from mre/:
// c++ -std=c++20 -O2 src/main/cpp/mre.cpp src/test/cpp/mre_test.cpp -o /tmp/mre-test && /tmp/mre-test
#include "../../main/cpp/mre.h"
#include <assert.h>
#include <stdio.h>
#include <initializer_list>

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
            assert(f[6] == 0 && f[19] == (kind == E::Button ? 0.f : f[0]) && near(f[22], f[0]));
            for (int i = 0; i < 4; ++i) assert(f[27 + i] == f[22 + i]);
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
        d.kind = (i / 250) % 4;
        const float target = static_cast<float>(seed % 3000) / 1000.f - .5f;
        const float dt = static_cast<float>((seed >> 20) % 128) / 1000.f;
        d.step(dt, target, (seed >> 15) & 3, (i % 29) == 0);
    }
}
void navigationLayouts() {
    E e;
    float f[E::kFrameSize];
    for (int count = 2; count <= 5; ++count) {
        for (int i = 0; i < count; ++i) {
            e.reset(i, 0.f, count);
            assert(!e.step(0.f, E::Navigation, i, E::Release, false, f));
            assert(near(f[22], (i + .5f) / count) && near(f[24], 1.f / count));
            for (int hz : {60, 90, 120}) {
                const int next = (i + 1) % count;
                e.step(0, E::Navigation, next, E::Tap, false, f);
                for (int n = 0; n < hz; ++n) {
                    e.step(1.f / hz, E::Navigation, next, E::Release, false, f);
                    assert(f[0] >= 0.f && f[0] <= count - 1.f);
                    assert(near(f[24], f[4] / count) && near(f[22], (f[0] + .5f) / count));
                }
                assert(f[0] == next && f[10] == 0.f);
                assert(!e.step(0, E::Navigation, i, E::Cancel, true, f));
            }
        }
    }
}

void resistedEdges() {
    Driver left(E::Navigation), right(E::Navigation);
    float width = 1.26f;
    for (float pull : {0.f, .1f, .5f, 1.f}) {
        left.settle(-pull, E::Drag);
        right.settle(2.f + pull, E::Drag);
        assert(left.f[0] == 0 && right.f[0] == 2);
        assert(near(left.f[31], -right.f[31]));
        assert(left.f[4] < width && near(left.f[4], right.f[4]));
        width = left.f[4];
        if (pull > 0) assert(left.f[31] < 0.f && right.f[31] > 0.f);
    }
    left.settle(-100.f, E::Drag);
    assert(left.f[4] == width);
    left.settle(1.f, E::Cancel);
    assert(left.f[4] == 1.f && left.f[31] == 0.f);
    assert(!right.step(.01f, 3.f, E::Drag, true));
    assert(right.f[4] == 1.f && right.f[31] == 0.f);
}

void releaseImpulse() {
    Driver still(E::Navigation), flick(E::Navigation);
    still.settle(.65f, E::Drag);
    flick.settle(.65f, E::Drag);
    still.step(.016f, 1.f, E::Release);
    flick.core.step(.016f, E::Navigation, 1.f, E::Release, false, flick.f, 7.f);
    assert(flick.f[0] > still.f[0] && flick.f[3] > still.f[3]);
    flick.settle(1.f, E::Release);
    assert(flick.f[0] == 1.f && flick.f[3] == 0.f);
}

void scalarMotion() {
    using S = mre::Spring;
    for (auto response : {S::Response::Navigation, S::Response::Control,
                          S::Response::Toggle, S::Response::Tracking}) {
        S a, b, c;
        for (int tick = 0; tick < 12; ++tick) {
            const float target = tick < 3 ? 1.f : .1f;
            for (int j = 0; j < 2; ++j) a.advance(target, 1.f / 60, response);
            for (int j = 0; j < 3; ++j) b.advance(target, 1.f / 90, response);
            for (int j = 0; j < 4; ++j) c.advance(target, 1.f / 120, response);
            assert(near(a.position(), b.position(), .0001f));
            assert(near(a.position(), c.position(), .0001f));
        }
        for (int i = 0; i < 120; ++i) a.advance(.1f, 1.f / 120, response);
        assert(!a.advance(.1f, 0.f, response));
        assert(a.position() == .1f && a.velocity() == 0.f);
        a.advance(1.f, .02f, response);
        const float speed = a.velocity();
        assert(speed > 0.f);
        a.advance(0.f, 0.f, response);
        assert(a.velocity() == speed);
        assert(!a.advance(.7f, .02f, response, true));
        assert(a.position() == .7f && a.velocity() == 0.f);
    }
    S slow, paused;
    slow.advance(1.f, .1f);
    paused.advance(1.f, 4.f);
    assert(slow.position() == paused.position());
}
} // namespace

int main() {
    navigationLayouts();
    resistedEdges();
    releaseImpulse();
    scalarMotion();
    holdAndRelease();
    pulseAndRetarget();
    sliderMotion();
    switchMotion();
    reducedMotionAndReset();
    buttonPulse();
    buttonDrag();
    timing(E::Navigation);
    timing(E::Button);
    liquidReversal(E::Navigation);
    liquidReversal(E::Slider);
    liquidReversal(E::Switch);
    directionalSymmetry();
    robustInputs();
    puts("MRE host tests passed (18 groups including 32,000 mixed input frames)");
    return 0;
}
