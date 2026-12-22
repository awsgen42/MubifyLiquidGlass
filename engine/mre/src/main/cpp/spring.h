#pragma once
#include <type_traits>

namespace mre {

// Scalar motion for normalized UI values. Time is in seconds.
// Retarget by changing the destination on the next advance.
class Spring {
public:
    enum class Response { Navigation, Toggle, Control, Tracking };

    constexpr float position() const noexcept { return x; }
    constexpr float velocity() const noexcept { return v; }
    void snap(float to) noexcept { x = to; v = 0.f; }

    // Returns true while another frame is needed. Use finite, normalized targets.
    bool advance(float target, float seconds, Response response = Response::Control,
                 bool reducedMotion = false) noexcept {
        if (reducedMotion) {
            snap(target);
            return false;
        }
        const bool tracking = response == Response::Tracking;
        const bool toggle = response == Response::Toggle;
        const float omega = tracking ? 94.f : response == Response::Navigation ? 23.f :
                            toggle ? 31.f : 34.f;
        const float damping = tracking ? 1.f : toggle ? .94f : .86f;
        float remaining = seconds > .1f ? .1f : seconds;
        while (remaining > 0.f) {
            // A 720 Hz grid divides 60, 90 and 120 Hz frame intervals evenly.
            constexpr float step = 1.f / 720.f;
            const float h = remaining < step ? remaining : step;
            integrate(target, omega, damping, h);
            if (settle(target)) return false;
            remaining -= h;
        }
        return !settle(target);
    }

private:
    friend class Engine;
    float x = 0.f, v = 0.f;
    static constexpr float maxStep = 1.f / 240.f;
    static constexpr float magnitude(float n) noexcept { return n < 0.f ? -n : n; }

    // Integrate the second-order system x'' = w²(target - x) - 2*z*w*x'.
    // Fourth-order Runge-Kutta in bounded substeps keeps release and reversal
    // continuous even on irregular frame intervals, without a math runtime.
    template<class Flow = void>
    void integrate(float to, float omega, float damping, float dt,
                   Flow* flow = nullptr) noexcept {
        if (x == to && v == 0.f) {
            if constexpr (!std::is_void_v<Flow>) {
                if (flow->strain > 0.f) flow->follow(0.f, 0.f, 0.f, 0.f, dt);
            }
            return;
        }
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
        if constexpr (!std::is_void_v<Flow>) flow->follow(v, v2, v3, v4, dt);
        x += (dt / 6.f) * (v + 2.f * (v2 + v3) + v4);
        v += (dt / 6.f) * (a1 + 2.f * (a2 + a3) + a4);
    }

    bool settle(float to) noexcept {
        if (magnitude(x - to) > .00012f || magnitude(v) > .003f) return false;
        snap(to);
        return true;
    }
};

} // namespace mre
