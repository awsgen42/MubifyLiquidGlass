#include "mre.h"

namespace mre {
namespace {

constexpr float absf(float n) { return n < 0.f ? -n : n; }
constexpr float clamp(float n, float lo, float hi) {
    // The first comparison also rejects NaN.
    return !(n >= lo) ? lo : (n > hi ? hi : n);
}
constexpr float unit(float n) { return clamp(n, 0.f, 1.f); }

} // namespace

// Integrate the second-order system x'' = w²(target - x) - 2*z*w*x'.
// Fourth-order Runge-Kutta in bounded substeps keeps release and reversal
// continuous even on irregular frame intervals, without a math runtime.
void Engine::Spring::integrate(float to, float omega, float damping, float dt) noexcept {
    if (x == to && v == 0.f) return;
    const float k = omega * omega;
    const float c = 2.f * damping * omega;
    const auto acceleration = [=](float p, float rate) { return k * (to - p) - c * rate; };
    const float half = .5f * dt;
    const float a1 = acceleration(x, v);
    const float v2 = v + half * a1;
    const float a2 = acceleration(x + half * v, v2);
    const float v3 = v + half * a2;
    const float a3 = acceleration(x + half * v2, v3);
    const float v4 = v + dt * a3;
    const float a4 = acceleration(x + dt * v3, v4);
    x += (dt / 6.f) * (v + 2.f * (v2 + v3) + v4);
    v += (dt / 6.f) * (a1 + 2.f * (a2 + a3) + a4);
}

bool Engine::Spring::settle(float to) noexcept {
    if (absf(x - to) > .00012f || absf(v) > .003f) return false;
    snap(to);
    return true;
}

void Engine::reset(int tab, float value) noexcept {
    seedTab_ = clamp(static_cast<float>(tab), 0.f, 2.f);
    seedValue_ = unit(value);
    lastTarget_ = pulse_ = coast_ = 0.f;
    prevDepth_ = prevRefraction_ = prevSplit_ = prevShear_ = prevLift_ = 0.f;
    kind_ = -1;
    phase_ = Release;
    first_ = true;
    position_.snap(0.f);
    expansion_.snap(0.f);
    lift_.snap(0.f);
}

bool Engine::step(float dtSeconds, int kind, float target, int phase,
                  bool reduced, float* out) noexcept {
    if (!out) return false;
    const bool nav = kind == Navigation;
    kind = nav ? Navigation : Slider;
    if (kind_ != kind) {
        kind_ = kind;
        phase_ = Release;
        pulse_ = coast_ = 0.f;
        position_.snap(nav ? seedTab_ : seedValue_);
        expansion_.snap(0.f);
        lift_.snap(0.f);
        first_ = true;
    }
    if (phase < Release || phase > Cancel) phase = Cancel;
    const bool held = phase == Drag;
    const float end = nav ? 2.f : 1.f;
    target = clamp(target, 0.f, end);
    if (nav && !held) target = static_cast<float>(static_cast<int>(target + .5f));

    if (phase == Cancel || reduced || held) {
        pulse_ = coast_ = 0.f;
    } else if (phase == Tap && (phase_ != Tap || target != lastTarget_)) {
        // A pulse survives the input event. A subsequent tap retargets it
        // without reinitializing position, expansion or their velocities.
        pulse_ = nav ? .105f : .085f;
        coast_ = 0.f;
    } else if (phase_ == Drag && nav) {
        coast_ = .135f;
    }
    phase_ = phase;
    lastTarget_ = target;
    if (reduced) {
        position_.snap(target);
        expansion_.snap(0.f);
        lift_.snap(0.f);
        emit(out, true);
        return false;
    }

    // Discard time spent suspended. There is no catch-up loop after resume.
    float time = clamp(dtSeconds, 0.f, .1f);
    const float follow = held ? (nav ? 75.f : 94.f) : (nav ? 23.f : 34.f);
    while (time > 0.f) {
        constexpr float maxStep = 1.f / 240.f;
        float h = time < maxStep ? time : maxStep;
        if (pulse_ > 0.f && pulse_ < h) h = pulse_;
        if (coast_ > 0.f && coast_ < h) h = coast_;
        const bool up = held || pulse_ > 0.f || coast_ > 0.f;
        position_.integrate(target, follow, held ? 1.f : .86f, h);
        if (position_.x < 0.f || position_.x > end)
            position_.snap(clamp(position_.x, 0.f, end));
        expansion_.integrate(up ? 1.f : 0.f, up ? 41.f : 25.f, up ? .76f : .83f, h);
        lift_.integrate(up ? 1.f : 0.f, up ? 53.f : 21.f, .96f, h);
        time -= h;
        if (pulse_ > 0.f) pulse_ -= h;
        if (coast_ > 0.f) {
            coast_ -= h;
            if (absf(position_.x - target) < .045f) coast_ = 0.f;
        }
    }
    const bool timed = pulse_ > 0.f || coast_ > 0.f;
    const float level = held || timed ? 1.f : 0.f;
    const bool stopped = position_.settle(target);
    const bool sized = expansion_.settle(level);
    const bool lit = lift_.settle(level);
    emit(out, false);
    return timed || !stopped || !sized || !lit;
}

bool Engine::Layer::place(const Layer* parent, float offsetX, float offsetY,
                          float w, float h, bool first) noexcept {
    const float x = parent ? parent->cx + offsetX * parent->width : offsetX;
    const float y = parent ? parent->cy + offsetY * parent->height : offsetY;
    const float nextW = parent ? w * parent->width : w;
    const float nextH = parent ? h * parent->height : h;
    if (!first && cx == x && cy == y && width == nextW && height == nextH) return false;
    cx = x; cy = y; width = nextW; height = nextH;
    return true;
}

void Engine::emit(float* out, bool reduced) noexcept {
    const bool nav = kind_ == Navigation;
    const float distance = position_.x;
    const float expansion = unit(expansion_.x);
    const float lift = unit(lift_.x);
    const float speed = clamp(position_.v * (nav ? .095f : .18f), -1.f, 1.f);
    const float shear = speed * lift;
    const float strain = absf(shear);
    const float sx = 1.f + expansion * (nav ? .25f : .14f) + .065f * strain;
    const float sy = 1.f + expansion * (nav ? .30f : .20f) - .028f * strain * expansion;
    const float depth = nav ? (.025f * expansion + .018f * strain) : 0.f;
    const float refraction = .54f + .32f * lift + .12f * strain;
    const float split = reduced ? 0.f : unit(strain * .84f);
    const float center = nav ? (distance + .5f) / 3.f : distance;
    const float fill = nav ? 0.f : distance;

    // Resolve the retained tree in paint order. The ink is fixed to the rail
    // for navigation and follows the lens for the slider's highlight.
    unsigned dirty = 0;
    Layer& rail = tree_[Rail];
    Layer& lens = tree_[Lens];
    if (rail.place(nullptr, .5f, .5f, 1.f, 1.f, first_)) dirty |= 1u << Rail;
    if (tree_[Fill].place(&rail, (fill - 1.f) * .5f, 0.f, fill, 1.f, first_))
        dirty |= 1u << Fill;
    const bool moved = lens.place(&rail, center - .5f, 0.f,
        nav ? sx / 3.f : sx, nav ? sy * (58.f / 68.f) : sy, first_);
    if (tree_[Foreground].place(nav ? &rail : &lens, 0.f, 0.f, 1.f, 1.f, first_))
        dirty |= 1u << Foreground;
    if (depth != prevDepth_ || (moved && depth > 0.f)) dirty |= 1u << Rail;
    if (moved || refraction != prevRefraction_ || split != prevSplit_ ||
        shear != prevShear_ || lift != prevLift_)
        dirty |= (1u << Lens) | (1u << Foreground);
    prevDepth_ = depth;
    prevRefraction_ = refraction;
    prevSplit_ = split;
    prevShear_ = shear;
    prevLift_ = lift;
    first_ = false;

    out[0] = distance; out[1] = expansion; out[2] = lift; out[3] = speed;
    out[4] = sx; out[5] = sy; out[6] = depth; out[7] = refraction; out[8] = split;
    out[9] = static_cast<float>(LayerCount);
    out[10] = static_cast<float>(dirty);
    for (int i = 0; i < LayerCount; ++i) {
        const auto& layer = tree_[i];
        float* record = out + 11 + 5 * i;
        record[0] = static_cast<float>(i);
        record[1] = layer.cx; record[2] = layer.cy;
        record[3] = layer.width; record[4] = layer.height;
    }
    out[31] = shear;
}

} // namespace mre
