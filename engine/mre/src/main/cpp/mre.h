#pragma once

namespace mre {

// One owner per control, driven by the UI frame clock. No allocation or global state.
class Engine {
public:
    static constexpr int kFrameSize = 32;
    enum Kind { Navigation = 0, Slider = 1, Switch = 2, Button = 3, Menu = 4 };
    enum Phase { Release = 0, Drag = 1, Tap = 2, Cancel = 3 };
    enum LayerId { Rail, Fill, Lens, Foreground, LayerCount };

    Engine() noexcept { reset(0, 0.f); }
    // Navigation uses tab, Slider/Switch/Menu use value. Buttons start centered.
    void reset(int tab, float value) noexcept;

    // Input coordinates are logical (before layout-direction mirroring).
    // Navigation targets are 0..2, continuous during Drag. Slider targets are 0..1.
    // Switch targets are continuous 0..1 during Drag and binary otherwise.
    // Button targets are finger positions in 0..1 during Drag. All other
    // phases center the lens at 0.5. A button tap also drives radial motion.
    // Menu targets are closed (0) or open (1). Its position and lens
    // coordinate are morph progress, not a horizontal offset for the label.
    // Pass Tap for one frame, then Release. Cancel supplies the previous selection.
    // true requests another frame. Always present the last frame before sleeping.
    //
    // Write kFrameSize floats to out, owned and reused by the caller.
    // [0..3]   position, expansion, optical lift, signed speed (includes radial speed for buttons)
    // [4..8]   width/height scales, inward depth, refraction, dispersion
    // [9..10]  layer count and dirty bit mask (1 << LayerId)
    // [11..30] four ordered records { id, centerX, centerY, width, height }.
    //           Coordinates relative to the rail or thumb travel area.
    //           Outside navigation, Lens and Foreground sizes multiply the base size.
    //           Only Slider and Switch use Fill. Keep all four slots stable.
    // [31]     signed directional deformation, -1..1. Briefly trails [3]
    //          during a reversal. Dispersion still follows current travel.
    bool step(float dtSeconds, int kind, float target, int phase,
              bool reduced, float* out) noexcept;

private:
    struct Flow {
        float gain, direction, strain;
        float speed(float velocity) const noexcept;
        void follow(float v1, float v2, float v3, float v4, float dt) noexcept;
        void clear() noexcept { direction = strain = 0.f; }
    };
    struct Spring {
        float x, v;
        void snap(float to) noexcept { x = to; v = 0.f; }
        void integrate(float to, float omega, float damping, float dt,
                       Flow* flow = nullptr) noexcept;
        bool settle(float to) noexcept;
    };
    // Parent-first bounds. A child center is relative to its parent's center.
    struct Layer {
        float cx, cy, width, height;
        bool place(const Layer* parent, float offsetX, float offsetY,
                   float w, float h, bool first) noexcept;
    };
    Layer tree_[LayerCount];
    Spring position_, expansion_, lift_;
    Flow flow_;
    float seedTab_, seedValue_, lastTarget_, pulse_, coast_;
    float prevDepth_, prevRefraction_, prevSplit_, prevShear_, prevLift_;
    int kind_, phase_;
    bool first_;
    void emit(float* out, bool reduced) noexcept;
};

} // namespace mre
