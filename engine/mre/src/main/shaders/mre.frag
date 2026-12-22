#version 450
layout(location = 0) out vec4 color;

// All six records are updated together from one native frame.
layout(push_constant, std430) uniform Frame {
    vec4 view;   // extent in pixels, density, kind (0 navigation, 1 slider, 2 switch, 3 button, 4 menu)
    vec4 state;  // logical position, expansion, optical lift, signed velocity
    vec4 form;   // base optical power, zoom delta, inward depth, refraction
    vec4 light;  // dispersion, directional flex, dark mode, slider fill
    vec4 lens;   // center XY, size XY in the native layer's coordinate system
    vec4 backdrop; // UV offset XY and scale ZW of the shared artwork
} pc;
layout(set = 0, binding = 0) uniform sampler2D artwork;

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

// The switch tint follows physical travel, even if the user reverses
// direction before committing a new logical state.
vec4 switchTrack(vec2 p, float width, float aa) {
    float d = capsule(p - vec2(width * 0.5, 0.0), vec2(28.0, 14.0));
    vec3 off = (pc.light.z > 0.5 ? vec3(98,113,142) : vec3(173,188,204)) / 255.0;
    float amount = smoothstep(0.0, 1.0, pc.state.x);
    return over(vec4(0.0), mix(off, blue, amount), coverage(d, aa) * (0.90 + 0.10 * amount));
}

vec4 material(vec2 p, float width, float cx, float rx, float aa) {
    if (pc.view.w > 1.5) return switchTrack(p, width, aa);
    return pc.view.w < 0.5 ? rail(p, width, cx, rx, aa) : slider(p, width, cx, rx, aa);
}

// The bitmap and the surface share a coordinate system. Explicit level 0
// keeps texture reads defined even when only the bevel takes the RGB path.
vec3 transmitted(vec2 point, vec2 extent, vec2 split) {
    vec2 dpToUv = pc.backdrop.zw / extent;
    vec2 uv = pc.backdrop.xy + (point / extent + vec2(0.0, 0.5)) * pc.backdrop.zw;
    vec3 rgb = textureLod(artwork, uv, 0.0).rgb;
    if (dot(split, split) > 0.0004) {
        vec2 shift = dpToUv * split;
        rgb.r = textureLod(artwork, uv + shift, 0.0).r;
        rgb.b = textureLod(artwork, uv - shift, 0.0).b;
    }
    return rgb;
}

void main() {
    float density = max(pc.view.z, 0.25);
    vec2 extent = pc.view.xy / density;
    float width = extent.x;
    bool nav = pc.view.w < 0.5;
    bool menu = pc.view.w > 3.5;
    bool standalone = pc.view.w > 2.5; // Buttons and menus have no rail.
    bool toggle = pc.view.w > 1.5 && !standalone;
    bool dark = pc.light.z > 0.5;
    float aa = 0.65 / density;
    color = vec4(0.0);
    if (width <= (nav ? 30.0 : standalone ? 24.0 : toggle ? 56.0 : 72.0) || min(pc.lens.z, pc.lens.w) <= 0.0) return;

    // Coordinates are dp, with Y measured from the midline of the surface.
    vec2 p = gl_FragCoord.xy / density - vec2(0.0, extent.y * 0.5);
    float lift = pc.state.z;
    float flex = pc.light.y;
    float rx, ry, cx, cy;
    if (menu) {
        // Anchor the unscaled shape at the trigger's top-right. The pulse
        // expands around that center and never resizes the actual surface.
        if (min(width, extent.y) <= 16.0) return;
        vec2 halfExtent = extent * 0.5;
        vec2 base = mix(vec2(22.0), halfExtent - 8.0, clamp(pc.state.x, 0.0, 1.0));
        vec2 size = min(base * pc.lens.zw, halfExtent - 2.0);
        rx = size.x;
        ry = size.y;
        cx = width - 8.0 - base.x;
        cy = 8.0 + base.y - halfExtent.y;
    } else {
        rx = nav ? min((width - 10.0) * pc.lens.z * 0.5, width * 0.5 - 2.0)
                 : standalone ? min((width - 16.0) * pc.lens.z * 0.5, width * 0.5 - 3.5)
                 : (toggle ? 18.0 : 27.0) * pc.lens.z;
        ry = (nav ? 34.0 : standalone ? 22.0 : toggle ? 15.0 : 18.0) * pc.lens.w;
        cx = nav ? clamp(5.0 + (width - 10.0) * pc.lens.x, rx + 2.0, width - rx - 2.0)
                 : (toggle || standalone) ? width * 0.5 + (pc.lens.x - 0.5) * (standalone ? 4.0 : 28.0)
                 : 36.0 + (width - 72.0) * pc.lens.x;
        cy = standalone ? -1.2 * lift : (pc.lens.y - 0.5) * (nav ? 68.0 : toggle ? 30.0 : 36.0)
             - (nav ? 0.0 : toggle ? 1.2 : 1.65) * lift;
    }
    vec2 local = p - vec2(cx, cy);

    // The leading side swells and the trailing side contracts. The signed
    // velocity is spring-driven, so a reversal passes through a symmetric lens.
    float slope = menu ? 0.0 : (nav ? 0.115 : standalone ? 0.08 : toggle ? 0.125 : 0.145) * flex / rx;
    float aspect = 1.0 + slope * clamp(local.x, -rx, rx);
    vec2 q = vec2(local.x, local.y / aspect);
    float radius = min(rx, ry);
    if (menu) radius = min(radius, 24.0);
    vec2 span = vec2(rx, ry) - radius;
    vec2 delta = q - clamp(q, -span, span);
    float distanceToAxis = length(delta);
    float sd = distanceToAxis - radius;
    if (sd > 8.0) {
        if (!standalone) color = material(p, width, cx, rx, aa);
        return;
    }

    // Transform the distance gradient by the transpose of the deformation
    // Jacobian. No normalization of a zero-length vector on the center axis.
    vec2 grad = vec2(delta.x - slope * q.y * delta.y / aspect, delta.y / aspect);
    vec2 normal = grad * inversesqrt(max(dot(grad, grad), 0.000001));
    float band = min(nav ? 12.5 : 8.5, radius * 0.60);
    float depth = clamp(-sd / band, 0.0, 1.0);
    float edge = 1.0 - smoothstep(0.0, 1.0, depth);
    float inside = coverage(sd, aa);
    // Snell projection through a finite bevel, air to glass (n = 1.5).
    // tan(i - t) = (s - s/k) / (1 + s*s/k), s = tan(i).
    // A flatter inner shoulder transitions into a tighter outer radius.
    // The slope is continuous at both limits of the bevel.
    float s = edge * (2.4 + 2.2 * edge);
    float k = sqrt(2.25 + 1.25*s*s);
    float bend = s * (k - 1.0) / (k + s*s);
    float flow = 0.94 + 0.16 * lift + 0.18 * normal.x * flex;
    vec2 ray = normal * (bend * pc.form.w * flow);
    vec2 projected = p + ray * (nav ? 6.2 : 3.5) * inside;
    // Preserve the clear bevel while building contrast under menu labels.
    float backing = menu ? mix(dark ? 0.70 : 0.65, 0.08, edge) : (dark ? 0.60 : 0.50);
    vec4 c = standalone ? over(vec4(0.0), dark ? ink : white, inside * backing)
                        : material(projected, width, cx, rx, aa);
    // Transmit the scene through the thumb, even without a bound bitmap.
    // Attenuate premultiplied color and alpha together at the contour.
    if (toggle) c *= mix(1.0, 0.42, inside);

    if (inside > 0.0 && pc.backdrop.z != 0.0) {
        // The art sits behind the rail. Its greater depth produces a larger
        // displacement. A convergent central field magnifies the background,
        // easing out before the rim where the ray exits toward the shoulders.
        // Attenuate zoom with radial distance, not panel width. Displacement
        // stays below zoom * focal even for a screen-wide header. The center
        // stays fixed as the lens flexes and the mapping never folds.
        float zoom = 0.31 * pc.form.x * (1.0 + pc.form.y);
        float focal = 1.4 * radius;
        vec2 point = p - local * (zoom * focal / (focal + length(local)));
        point += ray * (nav ? 19.0 : 12.5);
        // Dispersion follows the angle of incidence. Only moving facets
        // sample additional channels, and uniform scenes remain neutral.
        float incidence = s * inversesqrt(1.0 + s*s);
        float dispersion = pc.light.x * incidence * (0.22 + 0.78 * abs(normal.x));
        vec2 split = normal * (1.38 * dispersion * sign(pc.state.w));
        vec3 scene = transmitted(point, extent, split);

        // The raised lens opens a clear aperture through the translucent
        // navigation rail. Keep a neutral backing under the fixed glyphs
        // only when the wallpaper would otherwise compete with them.
        vec4 cover = c;
        if (nav || standalone) {
            float luma = dot(scene, vec3(0.2126, 0.7152, 0.0722));
            float risk = dark ? smoothstep(0.24, 0.82, luma)
                              : 1.0 - smoothstep(0.24, 0.82, luma);
            if (menu) {
                cover = over(vec4(0.0), dark ? ink : white, inside * (backing + 0.10 * risk * (1.0 - edge)));
            } else if (standalone) {
                // Keep a clear rim. Raise the backing toward the center on
                // high-contrast art behind the stationary Compose label.
                cover *= 0.29 + (1.0 - edge) * (0.36 + 0.45 * risk);
            } else {
                float center = 1.0 - smoothstep(0.32, 0.92, abs(local.x) / rx);
                cover *= 0.16 + (1.0 - edge) * (0.08 + 0.58 * center * risk);
            }
        }
        vec3 through = cover.rgb + scene * (1.0 - cover.a);
        c = mix(c, vec4(through, 1.0), inside);
    }
    if (sd < -band) {
        color = c;
        return;
    }

    float grazing = 1.0 - inversesqrt(1.0 + s*s);
    float fresnel = 0.04 + 0.96 * grazing*grazing*grazing*grazing*grazing;
    float down = clamp(0.5 + 0.5 * normal.y, 0.0, 1.0);
    vec3 shade = dark ? vec3(0.0) : ink;
    float drop = (1.0 - inside) * (1.0 - smoothstep(0.0, 5.5 + lift * 2.0, sd));
    c = over(c, shade, drop * (0.035 + 0.083 * down));
    float contact = coverage(abs(sd - 0.27) - 0.85, aa);
    c = over(c, shade, contact * (dark ? 0.51 : 0.23) * (0.60 + 0.40 * down));
    float lip = smoothstep(0.0, 1.7, -sd) * edge;
    c = over(c, white, lip * (dark ? 0.095 : 0.185) * (1.0 - 0.45 * down));
    float stripe = coverage(abs(sd + 2.6) - 0.74, aa + 0.45);
    c = over(c, shade, stripe * normal.y * normal.y * (0.065 + 0.027 * lift));

    // The shoulder reflection uses the tilted 3D normal, so the bright
    // band follows the local slope rather than a fixed inset from the rim.
    vec2 lightDir = normalize(vec2(-0.72 + 0.48 * flex, -0.82));
    float alignment = abs(dot(lightDir, normal));
    float spec = (0.53 + 0.848 * s * alignment) * (1.0 - grazing);
    spec *= spec; spec *= spec; spec *= spec; spec *= spec;
    float tip = alignment * alignment;
    tip *= tip; tip *= tip;
    float rim = coverage(abs(sd + 0.14) - 0.43, aa);
    float reflection = clamp(0.47 + fresnel + 0.28 * tip - 0.17 * down, 0.0, 1.0);
    c = over(c, white, rim * reflection * (dark ? 0.82 : 1.0));
    float highlight = coverage(abs(sd + (1.18 + 0.35 * lift)) - 0.59, aa) * tip;
    c = over(c, white, highlight * (0.55 + 0.25 * lift));
    color = over(c, white, inside * spec * (0.29 + 0.29 * lift));
}
