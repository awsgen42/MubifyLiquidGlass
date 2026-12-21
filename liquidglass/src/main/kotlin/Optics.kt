package studio.mubilabs.glass.live

import android.annotation.TargetApi
import android.graphics.RenderEffect as PlatformEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.util.Log
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

// Coordinates are in physical pixels of the padded crop. The scene is opaque.
// geom = width, height, corner radius, padding. look = density, strength, night.
internal const val OPTICS = """
uniform shader scene;
uniform float4 geom;
uniform float3 look;
// Direction of the virtual light, centre scale reduction and user tint.
uniform float4 optical;
// A signed motion vector in display axes. Its length gives prism intensity.
uniform float2 prism;
// 0 = regular lens, 1 = tray or menu, 2 = raised tab, 3 = button, 4 = pressed button.
// The menu is distinguished by liquid.x and keeps its own reading surface.
uniform float navigation;
// Contrast recovery at high clarity. Applied to magnifiers only.
uniform float definition;
// Independent strength of edge displacement, separate from specular light.
uniform float refraction;
// x selects the beveled menu, y is the signed speed of an active tab.
uniform float2 liquid;
// Physical travel direction and the measured deformation of the capsule.
uniform float2 contour;
// Physical center, horizontal reach and inward depth of the outer track.
uniform float3 waist;

// Resolve red and blue across one short spread with a stationary green
// sample. Reuse the same two lookups to estimate local detail. Weighting
// both wings together preserves reversal and suppresses fringes in noise.
float3 dispersed(float2 point, float3 green, float2 ray, float gain) {
    float3 warm = float3(scene.eval(point + ray).rgb);
    float3 cool = float3(scene.eval(point - ray).rgb);
    float3 delta = max(abs(warm-green), abs(cool-green));
    float detail = max(delta.r,max(delta.g,delta.b));
    float contrast = smoothstep(0.018,0.30,detail);
    float weight = gain * (0.18 + 0.82 * contrast);
    return mix(green,float3(warm.r,green.g,cool.b),weight);
}

// Bounded convex bevel: the inner shoulder has zero slope and curvature.
float meniscus(float t) {
    float k = 1.0 - t;
    return k*k*k*(1.0+3.0*t);
}
// A finite optical thickness projects the front-surface ray onto the
// captured plane. For slope s = tan(i), Snell gives tan(t) = s/k where
// k^2 = n^2 + (n^2 - 1)*s^2. Return tan(i-t), Schlick reflectance and
// the local sensitivity of the bent ray to the index of refraction.
// All three channels share the same normal, square root and reciprocal.
float3 glassRay(float slope) {
    const float ior = 1.50;
    const float ratio = (ior-1.0)/(ior+1.0);
    float s2 = slope*slope;
    float k = sqrt(ior*ior + (ior*ior - 1.0)*s2);
    float inv = 1.0 / (k+s2);
    float ray = slope*(k-1.0)*inv;
    float grazing = 1.0 - inversesqrt(1.0+s2);
    float g2 = grazing*grazing;
    float reflection = mix(ratio*ratio,1.0,g2*g2*grazing);
    float a = (1.0+s2)*inv;
    float dispersion = slope*ior*a*a/k;
    return float3(ray,reflection,dispersion);
}

half4 main(float2 xy) {
    float2 h = 0.5 * geom.xy;
    float2 p = xy - geom.w - h;
    float r = min(geom.z, min(h.x, h.y));
    float2 q = abs(p) - h + r;
    bool control = navigation > 0.5 && liquid.x < 0.5;
    float width = max(1.0, min(9.0 * look.x, r * 0.46));
    // Skip distance/normal evaluation in the central cross of a plain
    // rounded plate. A deformed rim still needs the precise inverse map.
    if (control && contour.y < 0.001 && waist.z <= 0.001 &&
        min(q.x,q.y) <= 0.0 && max(q.x,q.y) <= r-width)
        return scene.eval(xy);
    float2 corner = max(q, float2(0.0));
    float reach = length(corner);
    float depth = -(reach + min(max(q.x, q.y), 0.0) - r);
    if (depth < -1.0) return half4(0.0);

    // Clear controls sample the scene once, without changing its colour or
    // coordinates in the interior. Any chosen nav blur is applied to the
    // backdrop before this stage and never to the edge reflections.
    if (control) {
        // The inner lip follows the very same lobes and cubic waist used
        // to clip the moving capsule. A round filter under a curved clip
        // leaves the bright band suspended inside the glass on reversal.
        float2 profileN = float2(0.0);
        bool shaped = navigation > 1.5 && navigation < 2.5 && contour.y >= 0.001 && h.x > h.y;
        if (shaped) {
            float a = r * (1.0 - (contour.x > 0.0 ? 0.105 * contour.y : 0.0));
            float b = r * (1.0 - (contour.x < 0.0 ? 0.105 * contour.y : 0.0));
            float fromLeft = p.x + h.x;
            float untilRight = h.x - p.x;
            if (fromLeft < a || untilRight < b) {
                float endR = fromLeft < a ? a : b;
                float2 axis = float2(fromLeft < a ? fromLeft - a : b - untilRight, p.y);
                float dist = length(axis);
                depth = endR - dist;
                profileN = axis / max(0.001, dist);
            } else {
                float seam = a + (2.0*h.x-a-b) * (0.5 - 0.095*contour.x);
                bool left = fromLeft < seam;
                float span = max(0.001,left ? seam - a : 2.0*h.x - b - seam);
                float s = clamp((left ? fromLeft-a : untilRight-b)/span, 0.0, 1.0);
                float start = r - (left ? a : b);
                float drop = r * 0.165 * contour.y - start;
                float inset = start + drop * s*s*(3.0-2.0*s);
                float slope = drop * 6.0*s*(1.0-s) / span * (left ? 1.0 : -1.0);
                float inv = inversesqrt(1.0 + slope*slope);
                depth = (r - inset - abs(p.y)) * inv;
                profileN = float2(slope,sign(p.y)) * inv;
            }
            if (depth < -1.0) return half4(0.0);
        }
        // Reconstruct the same pinched rail as the Compose clip. Inverse
        // mapping is only for the distance and normal. Never warp the
        // center sample or rescale the scene inside the glass.
        bool narrowed = navigation < 1.5 && waist.z > 0.001 && abs(xy.x-geom.w-waist.x) < waist.y;
        if (narrowed) {
            float u = (xy.x - geom.w - waist.x) / max(waist.y, 0.001);
            float f = max(0.0, 1.0-u*u);
            float amount = waist.z/max(h.y,0.001);
            float ratio = 1.0 - amount*f*f*f;
            float slope = 6.0*amount*u*f*f/max(waist.y,0.001);
            float2 localP = float2(p.x,p.y/ratio);
            float2 ext = abs(localP) - h + r;
            float2 cap = max(ext,float2(0.0));
            float dist = length(cap);
            float2 axis = ext.x > ext.y ? float2(1.0,0.0) : float2(0.0,1.0);
            float2 normal = sign(localP) * (dist > 0.001 ? cap / max(dist,0.001) : axis);
            // The transformed gradient keeps the lit edge at constant
            // thickness as the shoulders change slope.
            float2 grad = float2(normal.x - normal.y*localP.y*slope/ratio,normal.y/ratio);
            float inv = 1.0/max(0.001,length(grad));
            depth = (r - dist - min(max(ext.x,ext.y),0.0))*inv;
            profileN = grad*inv;
            if (depth < -1.0) return half4(0.0);
        }
        if (depth >= width) return scene.eval(xy);

        // Retain the exact signed distance for clipping. Ease the optical
        // normal over a short interval where a flat side meets a round cap.
        // The positive-part polynomial has matching tangents at both ends.
        // Limit each transition to its straight segment. A circle has
        // no joins and keeps its exact radial normal on both axes.
        float2 knee = min(h - r, float2(min(1.55 * look.x, r * 0.10)));
        float2 joinGap = max(knee - abs(q), float2(0.0));
        float2 shoulder = corner + joinGap * joinGap * (0.25 / max(knee,float2(0.001)));
        float2 axis = q.x > q.y ? float2(1.0,0.0) : float2(0.0,1.0);
        float2 n = (shaped || narrowed) ? profileN : sign(p) * (reach > 0.001 ? normalize(shoulder) : axis);
        float t = clamp(depth / width, 0.0, 1.0);
        bool tab = navigation > 1.5 && navigation < 2.5;
        bool pressed = navigation > 3.5;
        float flow = tab ? clamp(liquid.y, -1.0, 1.0) : 0.0;
        float facing = pressed ? clamp(dot(n,prism),-1.0,1.0) * refraction : n.x * flow;

        // The variable slope is zero at the clear face. Limit the
        // projection distance to preserve a monotonic ray map on a swipe.
        float inner = 1.0 - t;
        float3 ray = glassRay(1.25 * meniscus(t));
        float thickness = width * (1.34 + 0.14*facing);
        float focus = 6.75 * t * inner * inner;
        float2 uv = xy - n * (thickness * ray.x * look.y * refraction);
        float3 rgb = float3(scene.eval(uv).rgb);
        if ((tab || pressed) && refraction > 0.0 && dot(prism,prism) > 0.000001) {
            // Project the travel onto the curved face. The normal component
            // carries the split around corners while the tangential component
            // keeps the fringe order continuous when the swipe reverses.
            float power = min(1.0,length(prism));
            float2 travel = prism / max(0.001,power);
            float axisDot = dot(n,travel);
            float visibility = axisDot*axisDot;
            float spread = (1.0 - smoothstep(0.18,1.0,t)) * visibility;
            float2 angle = 0.60*travel + 0.40*axisDot*n;
            float span = (pressed ? 1.24 : 1.87) + 0.35*focus + 0.28*ray.z;
            float2 split = angle * (power*look.x*span*spread*refraction);
            if (dot(split,split)>0.0001)
                rgb = dispersed(uv,rgb,split,smoothstep(0.0,0.36,power));
        }
        // A narrow white caustic travels across the curved shoulders.
        // Its brightness and position are independent of the RGB slider.
        float d = max(depth,0.0)/max(look.x,0.01);
        float incidence = dot(n, optical.xy);
        float power = incidence * incidence;
        float arc = power * power * (incidence < 0.0 ? 0.62 : 1.0);
        float line = 1.0-smoothstep(0.0,0.92,abs(d-1.10));
        float wave = 1.0-smoothstep(0.0,1.30,abs(d-1.95));
        float lead = max(0.0,facing) * smoothstep(0.0,0.20,facing);
        float caustic = 1.0-smoothstep(0.0,0.14,abs(t-(0.29+0.058*facing)));
        float fresnel = ray.y;
        float highlight = (0.028 + 0.41*arc + 1.42*fresnel)*line + 0.30*lead*wave;
        highlight += caustic * focus * (0.035 + 0.12*arc + 0.085*lead);
        // A broader reflected lobe glides continuously past the narrower
        // inner caustic. The source stays neutral when the backdrop is flat.
        float grazing = 1.0 - incidence*incidence;
        float lobe = smoothstep(0.0,1.0,lead) * (0.30+0.70*grazing);
        float returnLight = 1.0 - smoothstep(0.0,0.24,abs(t-0.47+0.10*lead));
        highlight += 0.18 * returnLight * lobe * focus;
        highlight += 0.065 * arc * focus * (1.0-fresnel);
        return half4(half3(mix(rgb,float3(1.0),min(0.92,highlight*look.y))),1.0);
    }

    // Keep the optical path continuous across the shoulder of the bevel.
    // Still glass and the optical center keep a single scene lookup.
    float band = max(1.0, min(15.0 * look.x, min(h.x, h.y) * 0.65));
    float u = clamp(depth / band, 0.0, 1.0);
    float falloff = (1.0 - u) * (1.0 - u);
    float2 centerRay = xy - p * optical.z;
    float2 point = centerRay;
    float rim = 0.0;
    float shade = 0.0;
    float2 split = float2(0.0);

    if (u < 1.0) {
        float2 axis = q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0);
        float2 n = sign(p) * (reach > 0.001 ? corner / max(reach, 0.001) : axis);
        // Preserve centre magnification up to the narrow refracting edge.
        // The distance mapping stays monotone on ordinary controls.
        float3 ray = glassRay(1.25 * falloff);
        float bend = band * 1.37 * ray.x * look.y;
        point += p * (optical.z * 0.38 * falloff) - n * bend;
        float incidence = dot(n, optical.xy);
        float a = max(incidence, 0.0);
        float b = max(-incidence, 0.0);
        float glint = a*a*a*a + 0.50*b*b*b*b;
        float d = max(depth, 0.0) / max(look.x, 0.01);
        float line = 1.0 - smoothstep(0.0, 0.82, abs(d - 1.05));
        float reverse = 1.0 - smoothstep(0.0, 1.30, abs(d - 3.1));
        float outline = 1.0 - smoothstep(0.02, 0.72, d);
        shade = (outline * 0.23 + reverse * 0.078) * look.y;
        rim = look.y * (line * (0.065 + glint * 0.66 + 1.32*ray.y) + falloff * glint * 0.115);
        if (liquid.x > 0.5) {
            // A second curved surface bends the sampled backdrop back toward
            // the inner lip. No dispersion enters the central text area.
            float shoulder = 4.0 * u * (1.0-u);
            point += n * (band * 0.13 * shoulder * falloff);
            float lip = 1.0 - smoothstep(0.0,0.65,abs(d - 2.45));
            float trough = 1.0 - smoothstep(0.0,2.5,abs(d - 4.10));
            rim += lip*(0.06 + b*b*0.32) + glint*falloff*0.16;
            shade += trough*(0.07 + 0.085*a);
        }
        bool panel = liquid.x > 0.5;
        if ((panel || (navigation < 0.5 && optical.z > 0.001)) &&
            dot(prism,prism) > 0.000001 && u < 0.80 && refraction > 0.0) {
            float power = length(prism);
            float2 travel = prism / max(power, 0.001);
            float face = dot(n, travel);
            float edge = 1.0 - smoothstep(0.09, panel ? 0.57 : 0.80, u);
            // Red and blue rays sample opposite sides of the green ray.
            // Shape the moving shoulder while keeping the center stable.
            // A sign change swaps the longer leading and shorter trailing rays.
            float extent = power * edge * (0.18 + 0.82 * abs(face)) * look.y;
            float shoulder = 4.0 * edge * (1.0 - edge);
            float material = panel ? 0.54 : 1.0;
            point -= travel * (1.28 * look.x * power * shoulder * abs(face) * look.y * material);
            float2 dispersion = 0.72 * n * face + 0.28 * travel;
            split = dispersion * ((2.74 + 0.33 * shoulder + 0.28*ray.z) * look.x * extent * material);
            // Dispersion comes only from rays through actual scene detail.
            // No extra spectral wash on a flat background.
        }
        // Keep the magnifier's central zoom and reflections unchanged.
        // Only displacements and dispersion inside the bevel scale down.
        if (refraction < 1.0) {
            point = centerRay + (point - centerRay) * refraction;
            split *= refraction;
        }
    }

    float3 rgb = float3(scene.eval(point).rgb);
    if (dot(split, split) > 0.0001) {
        rgb = dispersed(point,rgb,split,smoothstep(0.0,0.46,length(prism)));
    }
    float lum = dot(rgb, float3(0.213, 0.715, 0.072));
    if (liquid.x > 0.5) {
        // Counteract loss of saturation in diffusion without coloring grays.
        rgb = clamp(float3(lum) + 1.22*(rgb - float3(lum)),0.0,1.0);
        lum = dot(rgb, float3(0.213, 0.715, 0.072));
    }
    float3 base = mix(float3(0.99,0.995,1.0), float3(0.032,0.047,0.08), look.z);
    // Neutral controls preserve the real backdrop color without adding a blue cast.
    if (navigation > 0.5) base = float3(mix(0.99, 0.06, look.z));
    // Roll off the contrast curve near black and white. No extra rays,
    // no neighbourhood sharpening halos and no shift in neutral grays.
    if (definition > 0.0 && navigation < 0.5 && optical.z > 0.001) {
        rgb += 0.52 * definition * (rgb - 0.5) * rgb * (float3(1.0) - rgb);
    }
    float risk = mix(1.0 - lum, lum, look.z);
    float weight = (0.35 + 0.34 * risk) * optical.w;
    if (navigation < 0.5 && optical.z > 0.001) weight *= 1.0 - 0.68 * definition;
    if (optical.z < 0.001 || navigation > 0.5) {
        // Only general panes and the menu use this readability guard.
        float peak = max(rgb.r, max(rgb.g, rgb.b));
        float floorLum = 0.57;
        float day = (floorLum - lum) / max(0.01, 0.985 - lum);
        float night = (peak - 0.37) / max(0.01, peak - 0.08);
        weight = max(weight, clamp(mix(day, night, look.z), 0.0, 0.80));
    }
    // Preserve a clear bevel while leaving the contrast floor under ink.
    if (liquid.x > 0.5) weight *= 0.42 + 0.58*smoothstep(0.05,0.82,u);
    float3 color = mix(rgb, base, weight);
    color = mix(color * (1.0 - shade), float3(1.0), clamp(rim, 0.0, 0.97));
    return half4(half3(clamp(color,0.0,1.0)), 1.0);
}
"""

@TargetApi(31)
internal object Frost {
    fun filter(radius: Float): RenderEffect =
        PlatformEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
            .asComposeRenderEffect()
}

// Some older Skia parsers expect sample(child, position). Only retry
// this known parser error. Any other error goes to the normal blur fallback.
@TargetApi(33)
internal fun compileOptics(): RuntimeShader = try {
    RuntimeShader(OPTICS)
} catch (error: IllegalArgumentException) {
    if (!error.message.orEmpty().contains("cannot swizzle value of type 'shader'")) throw error
    RuntimeShader(OPTICS.replace("scene.eval(", "sample(scene, "))
}

@TargetApi(33)
internal class Lens private constructor(private val shader: RuntimeShader) {
    companion object {
        fun create(): Lens? = try {
            Lens(compileOptics())
        } catch (error: RuntimeException) {
            Log.w("MubifyGlass", "Could not compile lens. Using blur.", error)
            null
        }
    }

    private var failed = false
    private var last: RenderEffect? = null
    private var previous: Frame? = null
    private var gaussian: PlatformEffect? = null
    private var gaussianRadius = 0f

    // The crop origin never changes the optical uniforms. Only a moving
    // prism needs another uniform snapshot between otherwise identical frames.
    // Compile the shader once per mounted pane.
    data class Frame(
        val w: Float, val h: Float, val radius: Float, val pad: Float, val density: Float,
        val strength: Float, val dark: Boolean, val blur: Float,
        val magnification: Float, val tint: Float,
        val prismX: Float = 0f, val prismY: Float = 0f,
        val navigation: Boolean = false, val definition: Float = 0f,
        val menu: Boolean = false, val flow: Float = 0f, val indicator: Boolean = false,
        val button: Boolean = false,
        val navBlurPx: Float = 0f, val refraction: Float = 1f,
        val contour: Offset = Offset.Zero, val shared: Boolean = false,
        val interactive: Boolean = false, val waist: NavWaist = NavWaist.Flat
    ) {
        val clearControl get() = !menu && (navigation || indicator || button)
        val kind get() = when {
            button && interactive -> 4f
            button -> 3f
            indicator -> 2f
            navigation || menu -> 1f
            else -> 0f
        }
        // Standalone buttons stay clear. Shared controls opt into the
        // independent bubble radius selected by their host.
        val effectiveBlur get() = when {
            !clearControl -> blur
            (button && !shared) || !navBlurPx.isFinite() -> 0f
            else -> navBlurPx.coerceIn(0f, MaxNavBlurDp*density)
        }
        // Motion of the white bevel and the filtered color rays are two
        // independent inputs. Neither should prevent the other from updating.
        fun withMotion(glint: Offset, drift: Float, reduced: Boolean, profile: Offset = Offset.Zero,
                       interactive: Boolean = false): Frame {
            if (reduced) return this
            fun finite(x: Float) = if (x.isFinite()) x.coerceIn(-1f, 1f) else 0f
            if (menu || button) {
                if (!interactive) return this
                val x = (finite(glint.x) * 96f).roundToInt() / 96f
                val y = (finite(glint.y) * 96f).roundToInt() / 96f
                if (x == 0f && y == 0f) return this
                return copy(prismX = x, prismY = y, interactive = true)
            }
            if (navigation && !indicator) return this
            if (!indicator) {
                return if (glint == Offset.Zero) this
                    else copy(prismX = glint.x, prismY = glint.y)
            }
            // Quantize only the optical uniforms. Layout still tracks the
            // actual pointer position and the pressure spring on every frame.
            val speed = (finite(drift) * 96f).roundToInt() / 96f
            val split = (finite(glint.x) * 96f).roundToInt() / 96f
            val shape = if (profile.y >= .001f) Offset(finite(profile.x), finite(profile.y))
                else Offset.Zero
            return if (speed == flow && split == prismX && shape == contour) this
                else copy(flow = speed, prismX = split, contour = shape)
        }
    }

    fun filter(frame: Frame): RenderEffect? {
        if (failed) return null
        if (frame == previous) return last
        return try {
            with(frame) {
                // A size/velocity change during a swipe does not also require
                // rebinding the six stationary uniforms. Keep the native
                // shader private to this pane and initialize all on first use.
                val prev = previous
                if (prev == null || prev.w != w || prev.h != h || prev.radius != radius || prev.pad != pad)
                    shader.setFloatUniform("geom", w, h, radius, pad)
                if (prev == null || prev.density != density || prev.strength != strength || prev.dark != dark)
                    shader.setFloatUniform("look", density, strength, if (dark) 1f else 0f)
                if (prev == null || prev.magnification != magnification || prev.tint != tint)
                    shader.setFloatUniform("optical", -.60f, -.80f, magnification, tint)
                if (prev == null || prev.prismX != prismX || prev.prismY != prismY)
                    shader.setFloatUniform("prism", prismX, prismY)
                if (prev == null || prev.kind != kind)
                    shader.setFloatUniform("navigation", kind)
                if (prev == null || prev.definition != definition)
                    shader.setFloatUniform("definition", definition)
                if (prev == null || prev.refraction != refraction)
                    shader.setFloatUniform("refraction", refraction)
                if (prev == null || prev.menu != menu || prev.flow != flow)
                    shader.setFloatUniform("liquid", if (menu) 1f else 0f, flow)
                if (prev == null || prev.waist != waist)
                    shader.setFloatUniform("waist", waist.center, waist.span, waist.inset)
                if (prev == null || prev.contour != contour)
                    shader.setFloatUniform("contour", contour.x, contour.y)
                val sigma = effectiveBlur
                if (sigma > 0f && (gaussian == null || gaussianRadius != sigma)) {
                    gaussian = PlatformEffect.createBlurEffect(sigma, sigma, Shader.TileMode.CLAMP)
                    gaussianRadius = sigma
                }
            }
            // Android snapshots uniforms into each native RenderEffect.
            val lens = PlatformEffect.createRuntimeShaderEffect(shader, "scene")
            val combined = if (frame.effectiveBlur <= 0f) lens
                else PlatformEffect.createChainEffect(lens, checkNotNull(gaussian))
            val effect = combined.asComposeRenderEffect()
            previous = frame
            last = effect
            effect
        } catch (error: UnsatisfiedLinkError) {
            // A host may compile AGSL without the native RenderEffect binding.
            // Avoid retrying that binding every frame. Clear controls draw
            // directly over the original scene if the filter is unavailable.
            Log.w("MubifyGlass", "Runtime shader effect unavailable", error)
            failed = true
            null
        } catch (error: RuntimeException) {
            Log.w("MubifyGlass", "Lens configuration failed. Using blur.", error)
            failed = true
            null
        }
    }
}
