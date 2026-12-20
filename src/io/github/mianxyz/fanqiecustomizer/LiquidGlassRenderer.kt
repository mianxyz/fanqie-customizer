package io.github.mianxyz.fanqiecustomizer

import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Independent Android SDK implementation of a refractive glass pipeline, not upstream source.
 * Input is the node's own recorded backdrop, in local pixels; record foreground icons separately.
 * API 33+: source -> Gaussian blur -> AGSL refraction/material -> RenderNode.
 * Call on the rendering/UI thread. alpha is tint opacity percent (0..100), corner is px.
 * A false result asks the caller to install its existing Gaussian fallback on this node.
 */
class LiquidGlassRenderer(private val log: Consumer<String>?) {
    private var cachedEffect: RenderEffect? = null
    private var cachedParams: Params? = null
    private var api33State: Any? = null
    private var disabled = false
    private var initialized = false

    fun apply(
        node: RenderNode?,
        width: Int,
        height: Int,
        corner: Float,
        density: Float,
        blur: Int,
        alpha: Int,
        dark: Boolean,
        pill: Boolean,
        dragging: Boolean
    ): Boolean = applyParams(node, Rules.params(width, height, corner, density, blur, alpha, dark, pill, dragging))

    /** Continuous pill material: activity 0..1, direction -1..1 (right positive). Old API remains valid. */
    fun apply(
        node: RenderNode?,
        width: Int,
        height: Int,
        corner: Float,
        density: Float,
        blur: Int,
        alpha: Int,
        dark: Boolean,
        pill: Boolean,
        activity: Float,
        direction: Float
    ): Boolean = applyParams(node, Rules.params(width, height, corner, density, blur, alpha, dark, pill, activity, direction))

    private fun applyParams(node: RenderNode?, params: Params): Boolean {
        if (disabled || Build.VERSION.SDK_INT < 33 || node == null || !Rules.validSize(params.width, params.height)) {
            return false
        }
        return try {
            if (cachedEffect == null || params != cachedParams) {
                val holder = api33State ?: Api33.newState().also { api33State = it }
                val effect = Api33.create(holder, params)
                cachedEffect = effect
                cachedParams = params
            }
            // Reattach even when the same effect is reused for a different node or fallback replaced it.
            node.setRenderEffect(cachedEffect)
            if (!initialized) {
                initialized = true
                emit("LiquidGlass initialized mode=${if (params.pill) "pill" else "bar"} params=$params")
            }
            true
        } catch (error: RuntimeException) {
            disable(error)
        } catch (error: LinkageError) {
            disable(error)
        }
    }

    private fun disable(error: Throwable): Boolean {
        disabled = true
        cachedEffect = null
        cachedParams = null
        emit("LiquidGlass disabled; Gaussian fallback: ${error.javaClass.simpleName} ${error.message}")
        return false
    }

    /** Clear native/cache references; a failed shader stays disabled for this renderer's lifetime. */
    fun reset() {
        cachedEffect = null
        cachedParams = null
        api33State = null
    }

    private fun emit(message: String) {
        if (log != null) {
            try {
                log.accept(message)
            } catch (_: RuntimeException) {
            }
        }
    }

    /** Kept behind the API gate so API 31/32 never instantiate RuntimeShader. */
    private object Api33 {
        class State {
            var shader: RuntimeShader? = null
            var blur: RenderEffect? = null
            var blurRadius: Float = -1f
        }

        fun newState(): Any = State()

        fun create(holder: Any, p: Params): RenderEffect {
            if (Build.VERSION.SDK_INT < 33) throw UnsupportedOperationException("Runtime shaders require API 33")
            val state = holder as State
            val shader = state.shader ?: RuntimeShader(SOURCE).also { state.shader = it }
            shader.setFloatUniform("size", p.width.toFloat(), p.height.toFloat())
            shader.setFloatUniform("corner", p.corner)
            shader.setFloatUniform("density", p.density)
            shader.setFloatUniform("alpha", p.alpha / 100f)
            shader.setFloatUniform("dark", if (p.dark) 1f else 0f)
            shader.setFloatUniform("pill", if (p.pill) 1f else 0f)
            shader.setFloatUniform("dragging", if (p.dragging) 1f else 0f)
            shader.setFloatUniform("activity", p.activity)
            shader.setFloatUniform("direction", p.direction)
            val outer = RenderEffect.createRuntimeShaderEffect(shader, "content")
            val radius = Rules.blurRadius(p.blur, p.density) +
                (if (p.pill) 1.5f * p.density * (1f - p.activity) else 0f)
            if (radius <= 0f) return outer
            val inner = if (state.blur != null && radius == state.blurRadius) {
                state.blur!!
            } else {
                RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP).also {
                    state.blur = it
                    state.blurRadius = radius
                }
            }
            return RenderEffect.createChainEffect(outer, inner)
        }
    }

    /**
     * Analytic underdamped spring: upstream DampedDragAnimation scale X/Y use
     * damping 0.6/0.7, stiffness 250; velocity uses 0.5/300. No Android runtime required.
     */
    class Spring(initial: Float) {
        @JvmField var value: Float = initial
        @JvmField var velocity: Float = 0f
        @JvmField var target: Float = initial

        fun step(seconds: Float, stiffness: Float, damping: Float) {
            if (!seconds.isFinite() || seconds <= 0f || !stiffness.isFinite() || stiffness <= 0f || !damping.isFinite()) return
            val dt = minOf(seconds, 0.064f).toDouble()
            val safeDamping = damping.toDouble().coerceIn(0.001, 0.9999)
            val omega = sqrt(stiffness.toDouble())
            val decay = safeDamping * omega
            val freq = omega * sqrt(1.0 - safeDamping * safeDamping)
            val displacement = (value - target).toDouble()
            val b = (velocity + decay * displacement) / freq
            val c = cos(freq * dt)
            val sn = sin(freq * dt)
            val e = exp(-decay * dt)
            value = target + (e * (displacement * c + b * sn)).toFloat()
            velocity = (e * ((-decay * displacement + freq * b) * c +
                (-decay * b - freq * displacement) * sn)).toFloat()
        }

        fun settled(): Boolean = abs(value - target) < 0.001f && abs(velocity) < 0.005f
    }

    @JvmRecord
    data class Params(
        val width: Int,
        val height: Int,
        val corner: Float,
        val density: Float,
        val blur: Int,
        val alpha: Int,
        val dark: Boolean,
        val pill: Boolean,
        val dragging: Boolean,
        val activity: Float,
        val direction: Float
    )

    /** Pure Kotlin: usable with android.jar stubs without constructing graphics objects. */
    object Rules {
        @JvmRecord
        data class Bounce(
            val posDamping: Float,
            val sxDamping: Float,
            val syDamping: Float,
            val pressScale: Float,
            val velocityScale: Float
        )

        @JvmStatic
        fun bounceMap(value: Int, low: Float, middle: Float, high: Float): Float {
            val x = value.coerceIn(0, 100) / 50f
            var t = if (x <= 1f) x else x - 1f
            t = t * t * (3f - 2f * t)
            return if (x <= 1f) low + (middle - low) * t else middle + (high - middle) * t
        }

        @JvmStatic
        fun damping(value: Float): Float = if (value.isFinite()) value.coerceIn(0.301f, 0.919f) else 0.5f

        @JvmStatic
        fun bounce(value: Int): Bounce = Bounce(
            damping(bounceMap(value, 0.86f, 0.50f, 0.34f)),
            damping(bounceMap(value, 0.88f, 0.60f, 0.38f)),
            damping(bounceMap(value, 0.90f, 0.70f, 0.44f)),
            bounceMap(value, 1.08f, 1.16f, 1.22f),
            bounceMap(value, 0.01f, 0.04f, 0.08f)
        )

        @JvmStatic
        fun barPressScale(value: Int): Float = bounceMap(value, 1.015f, 1.028f, 1.042f)

        @JvmStatic
        fun barDamping(value: Int): Float = damping(bounceMap(value, 0.919f, 0.68f, 0.38f))

        @JvmStatic
        fun barScale(value: Float): Float = if (value.isFinite()) value.coerceIn(0.97f, 1.06f) else 1f

        @JvmStatic
        fun resetBarScale(spring: Spring) {
            spring.value = 1f
            spring.target = 1f
            spring.velocity = 0f
        }

        @JvmStatic
        fun stepBarScale(spring: Spring, dt: Float, bounce: Int) {
            spring.target = barScale(spring.target)
            if (!spring.value.isFinite() || !spring.velocity.isFinite()) resetBarScale(spring)
            spring.step(dt, 250f, barDamping(bounce))
            spring.value = barScale(spring.value)
            if (spring.settled()) {
                spring.value = spring.target
                spring.velocity = 0f
            }
        }

        @JvmStatic
        fun supported(api: Int): Boolean = api >= 33

        @JvmStatic
        fun validSize(width: Int, height: Int): Boolean =
            width > 0 && height > 0 && width <= 32768 && height <= 32768

        @JvmStatic
        fun density(value: Float): Float = if (value.isFinite()) value.coerceIn(0.25f, 8f) else 1f

        @JvmStatic
        fun blur(value: Int): Int = value.coerceIn(0, 2)

        @JvmStatic
        fun alpha(value: Int): Int = value.coerceIn(0, 100)

        @JvmStatic
        fun corner(value: Float, width: Int, height: Int): Float {
            val finite = if (value.isFinite()) value else 0f
            return finite.coerceIn(0f, minOf(maxOf(0, width), maxOf(0, height)) * 0.5f)
        }

        @JvmStatic
        fun blurRadius(value: Int, density: Float): Float {
            val level = blur(value)
            return (if (level == 0) 0f else if (level == 1) 1f else 2.5f) * density(density)
        }

        @JvmStatic
        fun activity(value: Float): Float = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

        @JvmStatic
        fun direction(value: Float): Float = if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f

        @JvmStatic
        fun params(
            width: Int,
            height: Int,
            corner: Float,
            density: Float,
            blur: Int,
            alpha: Int,
            dark: Boolean,
            pill: Boolean,
            activity: Float,
            direction: Float
        ): Params = Params(
            width, height, corner(corner, width, height), density(density),
            blur(blur), alpha(alpha), dark, pill, false, activity(activity), direction(direction)
        )

        @JvmStatic
        fun params(
            width: Int,
            height: Int,
            corner: Float,
            density: Float,
            blur: Int,
            alpha: Int,
            dark: Boolean,
            pill: Boolean,
            dragging: Boolean
        ): Params = Params(
            width, height, corner(corner, width, height), density(density),
            blur(blur), alpha(alpha), dark, pill, dragging, if (dragging) 1f else 0f, 0f
        )
    }

    companion object {
        @JvmField
        val SOURCE = """
            uniform shader content;
            uniform float2 size;
            uniform float corner;
            uniform float density;
            uniform float alpha;
            uniform float dark;
            uniform float pill;
            uniform float dragging;
            uniform float activity;
            uniform float direction;

            float roundbox(float2 p, float2 b, float r) {
                float2 q = abs(p) - b + float2(r);
                return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
            }
            float2 bounded(float2 p) {
                return clamp(p, float2(0.5), max(size - float2(0.5), float2(0.5)));
            }
            half4 main(float2 xy) {
                float2 halfSize = size * 0.5;
                float2 p = xy - halfSize;
                float radius = mix(corner, min(halfSize.x, halfSize.y), pill);
                float dist = roundbox(p, halfSize, radius);
                float aa = clamp(density * 0.45, 0.75, 1.5);
                float coverage = 1.0 - smoothstep(-aa, aa, dist);
                if (coverage <= 0.0) return half4(0.0);

                // Central differences remain stable at straight edges and at the box centre.
                float epsilon = max(0.5, density * 0.35);
                float2 gradient = float2(
                    roundbox(p + float2(epsilon, 0.0), halfSize, radius)
                      - roundbox(p - float2(epsilon, 0.0), halfSize, radius),
                    roundbox(p + float2(0.0, epsilon), halfSize, radius)
                      - roundbox(p - float2(0.0, epsilon), halfSize, radius));
                float2 normal = gradient / max(length(gradient), 0.0001);
                float depth = max(-dist, 0.0);
                float bevel = min(max(7.0 * density, radius * 0.32), min(halfSize.x, halfSize.y));
                float edge = 1.0 - smoothstep(0.0, max(bevel, 0.5), depth);
                float slope = 1.0 - sqrt(max(0.0, 1.0 - edge * edge));
                // Only pills fade from a quiet surface to a lens; panels retain their original material.
                float materialActivity = mix(1.0, activity, pill);
                float3 surfaceNormal = normalize(float3(normal * slope * 0.88 * materialActivity, 1.0));
                // Nonlinear curved-surface refraction; cap displacement for tiny nodes.
                float bend = min(14.0 * density, min(halfSize.x, halfSize.y) * 0.48) * materialActivity;
                float2 offset = -normal * bend * slope * (0.35 + 0.65 * slope);
                float centre = 1.0 - smoothstep(0.0, 1.0,
                    length(p / max(halfSize, float2(0.5))));
                float magnification = mix(1.08, 1.14, pill * centre);
                magnification = mix(1.0, magnification, materialActivity);
                float2 uv = halfSize + p / magnification + offset;
                float dispersion = min(0.32 * density, 0.75) * slope * materialActivity;
                half4 middle = content.eval(bounded(uv));
                half4 red = content.eval(bounded(uv + normal * dispersion));
                half4 blue = content.eval(bounded(uv - normal * dispersion));
                float3 rgb = float3(float(red.r) / max(float(red.a), 0.0001),
                    float(middle.g) / max(float(middle.a), 0.0001),
                    float(blue.b) / max(float(blue.a), 0.0001));
                float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
                float saturation = max(max(rgb.r, rgb.g), rgb.b) - min(min(rgb.r, rgb.g), rgb.b);
                rgb = mix(float3(luma), rgb, 1.0 + 0.20 * (1.0 - saturation));
                float3 tint = mix(float3(0.97, 0.985, 1.0), float3(0.055, 0.065, 0.085), dark);
                float tintAmount = alpha * mix(0.28, 0.40, dark)
                    * mix(1.10, 0.85, luma) * mix(1.0, 0.58, dragging);
                tintAmount = mix(tintAmount, mix(mix(0.10, 0.16, dark), tintAmount * 0.20, activity), pill);
                rgb = mix(rgb, tint, tintAmount);

                float lightShift = direction * pill * activity * 0.65;
                float3 lightA = normalize(float3(-0.55 + lightShift, -0.70, 0.55));
                float3 lightB = normalize(float3(0.60, 0.65, 0.45));
                float specular = pow(max(dot(surfaceNormal, normalize(lightA + float3(0.0, 0.0, 1.0))), 0.0), 28.0)
                    + 0.45 * pow(max(dot(surfaceNormal, normalize(lightB + float3(0.0, 0.0, 1.0))), 0.0), 34.0);
                float fresnel = 0.04 + 0.96 * pow(1.0 - surfaceNormal.z, 5.0);
                float rim = exp(-abs(dist + aa * 0.25) / max(0.65, density * 0.65));
                float directional = 0.35 + 0.65 * abs(dot(normal, normalize(float2(-0.65 + lightShift, -0.76))));
                // Soft inner contour complements the caller's external Canvas shadow.
                float innerShadow = pill * exp(-depth / max(1.0, 2.0 * density))
                    * (0.035 + 0.035 * max(dot(normal, normalize(float2(0.6, 0.8))), 0.0)) * materialActivity;
                rgb *= 1.0 - innerShadow;
                rgb += float3(1.0, 0.985, 0.95) * (specular * slope * 0.26
                    + rim * directional * (0.28 + fresnel * 0.38)) * materialActivity;
                float outAlpha = clamp(float(middle.a) * coverage * mix(1.0, 0.88, dragging), 0.0, 1.0);
                float4 liquidColor = float4(clamp(rgb, 0.0, 1.0) * outAlpha, outAlpha);
                // Quiet pill is a solid-color translucent fog, never a copy of the raw backdrop.
                float fogAlpha = coverage * mix(0.46, 0.28, dark);
                float3 fogRgb = mix(float3(0.88, 0.90, 0.93), float3(0.28, 0.30, 0.34), dark);
                float4 fogColor = float4(fogRgb * fogAlpha, fogAlpha);
                return half4(mix(liquidColor, mix(fogColor, liquidColor, activity), pill));
            }
        """.trimIndent() + "\n"

        @JvmStatic
        fun supported(api: Int): Boolean = Rules.supported(api)

        @JvmStatic
        fun blurRadius(blur: Int, density: Float): Float = Rules.blurRadius(blur, density)
    }
}
