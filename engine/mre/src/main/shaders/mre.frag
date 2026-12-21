#version 450
layout(location = 0) out vec4 color;

// All five records are updated together from one native frame.
layout(push_constant, std430) uniform Frame {
    vec4 view;   // extent in pixels, density, kind (0 navigation, 1 slider)
    vec4 state;  // logical position, expansion, optical lift, signed velocity
    vec4 form;   // scale XY, inward depth / rail height, refraction
    vec4 light;  // dispersion, directional flex, dark mode, slider fill
    vec4 lens;   // center XY, size XY in the native layer's coordinate system
} pc;

const vec3 ink = vec3(20.0, 33.0, 52.0) / 255.0;
const vec3 blue = vec3(20.0, 118.0, 255.0) / 255.0;
const vec3 white = vec3(1.0);

// Android composites this transparent image over the demo's backdrop.
// Every intermediate and the final output use premultiplied alpha.
vec4 over(vec4 dst, vec3 rgb, float a) {
    return dst * (1.0 - a) + vec4(rgb * a, a);
}

float coverage(float d, float aa) {
    return 1.0 - smoothstep(-aa, aa, d);
}

float capsule(vec2 p, vec2 halfSize) {
    float r = min(halfSize.x, halfSize.y);
    vec2 q = max(abs(p) - (halfSize - r), vec2(0.0));
    return length(q) - r;
}

// Both rail edges contract toward the finger. The cubic weight has zero
// value and derivative where the undisturbed part of the bar begins.
vec4 rail(vec2 p, float width, float cx, float rx, float aa) {
    float u = (p.x - cx) / (rx + 28.0);
    float q = max(0.0, 1.0 - u*u);
    float scaleY = 1.0 - 2.0 * pc.form.z * q*q*q;
    vec2 local = vec2(p.x - width * 0.5, p.y / scaleY);
    float d = capsule(local, vec2(width * 0.5, 34.0));
    if (d > 4.0) return vec4(0.0);
    float gradient = clamp(p.y / 68.0 + 0.5, 0.0, 1.0);
    bool dark = pc.light.z > 0.5;
    vec3 base = dark ? mix(vec3(54,60,74), vec3(37,43,56), gradient) / 255.0 : white;
    float opacity = dark ? mix(0.71, 0.67, gradient) : mix(0.89, 0.62, gradient);
    vec4 c = vec4(0.0);
    if (d > -1.5) {
        float drop = 0.07 * mix(0.23, 1.0, gradient);
        c = over(c, ink, drop * (1.0 - smoothstep(0.0, 3.9, d)));
    }
    c = over(c, base, opacity * coverage(d, aa));
    float edge = coverage(abs(d) - 0.39, aa);
    vec3 rim = dark ? white : mix(white, ink, gradient);
    c = over(c, rim, edge * (dark ? 0.28 : mix(0.78, 0.22, gradient)));
    return c;
}

float segment(vec2 p, float endX) {
    return length(vec2(p.x - clamp(p.x, 0.0, endX), p.y));
}

// Project the known slider track through a curved clear thumb. Project
// the track and its fill together so there is no seam during a reversal.
vec4 slider(vec2 p, float width, float cx, float rx, float aa) {
    float u = clamp((p.x - cx) / rx, -1.0, 1.0);
    float q = 1.0 - u*u;
    float gain = pc.form.w * q*q * inversesqrt(1.0 + (5.0 / 9.0) * u*u);
    float r = 3.15 * (1.0 + gain * (0.52 - 0.8 * u*u));
    vec2 local = vec2(p.x - 36.0, p.y + gain * (1.15 + 3.8 * u * pc.state.w));
    float endX = width - 72.0;
    float a = coverage(segment(local, endX) - r, aa);
    bool dark = pc.light.z > 0.5;
    vec4 c = over(vec4(0.0), dark ? white : ink, a * (dark ? 0.25 : 0.16));
    if (pc.light.w > 0.0) {
        float f = coverage(segment(local, pc.light.w * endX) - r, aa);
        c = over(c, blue, f);
    }
    return c;
}

vec4 material(vec2 p, float width, float cx, float rx, float aa) {
    return pc.view.w < 0.5 ? rail(p, width, cx, rx, aa) : slider(p, width, cx, rx, aa);
}

void main() {
    float density = max(pc.view.z, 0.25);
    vec2 extent = pc.view.xy / density;
    float width = extent.x;
    bool nav = pc.view.w < 0.5;
    bool dark = pc.light.z > 0.5;
    float aa = 0.65 / density;
    color = vec4(0.0);
    if (width <= (nav ? 30.0 : 72.0) || min(pc.lens.z, pc.lens.w) <= 0.0) return;

    // Coordinates are dp, with Y measured from the midline of the surface.
    vec2 p = gl_FragCoord.xy / density - vec2(0.0, extent.y * 0.5);
    float rx = nav ? min((width - 10.0) * pc.lens.z * 0.5, width * 0.5 - 2.0)
                   : 27.0 * pc.lens.z;
    float ry = (nav ? 34.0 : 18.0) * pc.lens.w;
    float cx = nav ? clamp(5.0 + (width - 10.0) * pc.lens.x, rx + 2.0, width - rx - 2.0)
                   : 36.0 + (width - 72.0) * pc.lens.x;
    float lift = pc.state.z;
    float cy = (pc.lens.y - 0.5) * (nav ? 68.0 : 36.0) - (nav ? 0.0 : 1.65 * lift);
    vec2 local = p - vec2(cx, cy);
    float radius = min(rx, ry);
    vec2 span = vec2(rx, ry) - radius;
    vec2 delta = local - clamp(local, -span, span);
    float distanceToAxis = length(delta);
    float sd = distanceToAxis - radius;

    // The center transmits the underlying geometry unchanged. No edge
    // optics or chromatic resampling on clear interior and distant pixels.
    float band = min(nav ? 9.5 : 6.5, radius * 0.55);
    if (sd > 8.0 || sd < -band) {
        color = material(p, width, cx, rx, aa);
        return;
    }

    vec2 normal = delta / max(0.001, distanceToAxis);
    float depth = clamp(-sd / band, 0.0, 1.0);
    float edge = 1.0 - smoothstep(0.0, 1.0, depth);
    float inside = coverage(sd, aa);
    float flex = pc.light.y;
    // Snell projection through a finite bevel, air to glass (n = 1.5).
    // tan(i - t) = (s - s/k) / (1 + s*s/k), s = tan(i).
    float s = 3.8 * edge;
    float k = sqrt(2.25 + 1.25*s*s);
    float bend = s * (k - 1.0) / (k + s*s);
    float thickness = (nav ? 6.2 : 3.5) * (0.88 + 0.12 * lift + 0.09 * normal.x * flex);
    vec2 projected = p + normal * (bend * thickness * pc.form.w * inside);
    vec4 c = material(projected, width, cx, rx, aa);

    // Restrict dispersion to the moving shoulder. Samples only separate
    // colors already present on the rail and never color a uniform field.
    float split = pc.light.x * edge * inside * min(1.0, abs(pc.state.w) * 4.0);
    if (split > 0.006) {
        vec2 shift = normal * (0.86 * split * sign(pc.state.w));
        vec4 red = material(projected + shift, width, cx, rx, aa);
        vec4 blueSample = material(projected - shift, width, cx, rx, aa);
        c = vec4(red.r, c.g, blueSample.b, max(c.a, max(red.a, blueSample.a)));
    }

    float grazing = 1.0 - inversesqrt(1.0 + s*s);
    float fresnel = 0.04 + 0.96 * grazing*grazing*grazing*grazing*grazing;
    float down = clamp(0.5 + 0.5 * normal.y, 0.0, 1.0);
    vec3 shade = dark ? vec3(0.0) : ink;
    float drop = (1.0 - inside) * (1.0 - smoothstep(0.0, 5.5 + lift * 2.0, sd));
    c = over(c, shade, drop * (0.035 + 0.083 * down));
    float contact = coverage(abs(sd - 0.27) - 0.85, aa);
    c = over(c, shade, contact * (dark ? 0.51 : 0.21) * (0.60 + 0.40 * down));
    float lip = smoothstep(0.0, 1.7, -sd) * edge;
    c = over(c, white, lip * (dark ? 0.10 : 0.25) * (1.0 - 0.45 * down));
    float stripe = coverage(abs(sd + 2.6) - 0.74, aa + 0.45);
    c = over(c, shade, stripe * normal.y * normal.y * (0.065 + 0.027 * lift));

    // Two opposing glints follow the surface normal and tilt in motion.
    vec2 lightDir = normalize(vec2(-0.72 + 0.20 * flex, -0.82));
    float spec = abs(dot(lightDir, normal));
    spec *= spec; spec *= spec; spec *= spec; spec *= spec;
    float rim = coverage(abs(sd + 0.14) - 0.43, aa);
    float reflection = clamp(0.47 + fresnel + 0.28 * spec - 0.17 * down, 0.0, 1.0);
    c = over(c, white, rim * reflection * (dark ? 0.82 : 1.0));
    float highlight = coverage(abs(sd + 1.18) - 0.59, aa) * spec;
    color = over(c, white, highlight * (0.63 + 0.29 * lift));
}
