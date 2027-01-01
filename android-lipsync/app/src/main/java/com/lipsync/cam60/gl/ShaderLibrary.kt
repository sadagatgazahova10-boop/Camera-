package com.lipsync.cam60.gl

/**
 * OpenGL ES 3.2 (with GLES 2.0 fallback) shader library for real-time 1080p60 video filters.
 * Tuned for ARM Mali-G57 MC2 — single-pass fragment shaders with minimal texture taps.
 */
object ShaderLibrary {

    const val VERTEX_ES3 = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec4 aTexCoord;
uniform mat4 uTexMatrix;
uniform vec2 uCropScale;
uniform float uFlipX;
out vec2 vTexCoord;
out vec2 vScreenUv;
void main() {
    gl_Position = aPosition;
    vec2 centered = (aTexCoord.xy - 0.5) * uCropScale;
    if (uFlipX > 0.5) {
        centered.x = -centered.x;
    }
    vec2 mapped = centered + 0.5;
    vScreenUv = aTexCoord.xy;
    vTexCoord = (uTexMatrix * vec4(mapped, 0.0, 1.0)).xy;
}
"""

    const val FRAGMENT_ES3 = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision mediump float;

in vec2 vTexCoord;
in vec2 vScreenUv;
out vec4 fragColor;

uniform samplerExternalOES uTexture;
uniform int uFilterId;
uniform float uIntensity;
uniform float uTime;
uniform vec2 uTexelSize;

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 applySaturation(vec3 c, float sat) {
    float g = luma(c);
    return mix(vec3(g), c, sat);
}

vec3 sampleOffset(vec2 uv, vec2 off) {
    return texture(uTexture, clamp(uv + off, vec2(0.001), vec2(0.999))).rgb;
}

void main() {
    vec4 baseSample = texture(uTexture, vTexCoord);
    vec3 src = baseSample.rgb;
    float amt = clamp(uIntensity, 0.0, 1.0);

    if (uFilterId == 0 || amt <= 0.001) {
        fragColor = vec4(src, 1.0);
        return;
    }

    vec3 outCol = src;

    if (uFilterId == 1) {
        // Soft Glow (dream skin / subtle halation)
        vec2 o = uTexelSize * 3.2;
        vec3 blur = (
            sampleOffset(vTexCoord, vec2( o.x,  0.0)) +
            sampleOffset(vTexCoord, vec2(-o.x,  0.0)) +
            sampleOffset(vTexCoord, vec2( 0.0,  o.y)) +
            sampleOffset(vTexCoord, vec2( 0.0, -o.y)) +
            sampleOffset(vTexCoord, vec2( o.x,  o.y)) +
            sampleOffset(vTexCoord, vec2(-o.x,  o.y)) +
            sampleOffset(vTexCoord, vec2( o.x, -o.y)) +
            sampleOffset(vTexCoord, vec2(-o.x, -o.y))
        ) * 0.125;
        vec3 bloom = max(blur - vec3(0.32), vec3(0.0)) * 1.45;
        vec3 lifted = src * 0.96 + blur * 0.08 + bloom * 0.55;
        lifted = pow(clamp(lifted, 0.0, 1.0), vec3(0.95));
        lifted *= vec3(1.03, 1.00, 0.97);
        outCol = mix(src, lifted, amt);
    } else if (uFilterId == 2) {
        // Clean Warm (iPhone-inspired balanced skin warmth)
        vec3 c = src;
        c = pow(clamp(c, 0.0, 1.0), vec3(0.96, 0.97, 1.01));
        c = c * vec3(1.055, 1.015, 0.945) + vec3(0.012, 0.006, -0.005);
        // Gentle S-curve
        c = mix(c, c * c * (3.0 - 2.0 * c), 0.22);
        c = applySaturation(c, 1.08);
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    } else if (uFilterId == 3) {
        // Cool Mood (cinema cool teal shadows, crisp contrast)
        vec3 c = src;
        float g = luma(c);
        vec3 shadowTint = vec3(0.90, 0.98, 1.08);
        vec3 highTint = vec3(1.01, 1.00, 1.03);
        c *= mix(shadowTint, highTint, smoothstep(0.2, 0.85, g));
        c = mix(c, c * c * (3.0 - 2.0 * c), 0.34);
        c = applySaturation(c, 0.92);
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    } else if (uFilterId == 4) {
        // Noir (deep high-contrast B&W)
        float g = dot(src, vec3(0.299, 0.587, 0.114));
        g = clamp((g - 0.5) * 1.28 + 0.5, 0.0, 1.0);
        g = smoothstep(0.02, 0.98, g);
        vec3 bw = vec3(g * 0.99, g, g * 1.01);
        outCol = mix(src, clamp(bw, 0.0, 1.0), amt);
    } else if (uFilterId == 5) {
        // Film Grain (warm lifted blacks + subtle organic grain)
        vec3 c = src;
        c = c * 0.92 + vec3(0.032, 0.026, 0.018);
        c = c * vec3(1.04, 1.01, 0.93);
        c = applySaturation(c, 0.88);
        float noise = hash12(vScreenUv * vec2(720.0, 1280.0) + fract(uTime * 17.3) * 100.0) - 0.5;
        float mask = 1.0 - smoothstep(0.4, 0.98, luma(c)) * 0.45;
        c += noise * 0.095 * mask;
        vec2 p = vScreenUv - 0.5;
        float vig = 1.0 - dot(p, p) * 0.55;
        c *= clamp(vig, 0.65, 1.0);
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    } else if (uFilterId == 6) {
        // Vivid Pop (punchy saturation for Instagram Reels)
        vec3 c = src;
        float g = luma(c);
        float mx = max(c.r, max(c.g, c.b));
        float mn = min(c.r, min(c.g, c.b));
        float curSat = mx - mn;
        float boost = mix(1.42, 1.12, curSat);
        c = mix(vec3(g), c, boost);
        c = mix(c, c * c * (3.0 - 2.0 * c), 0.28);
        c = c * 1.03;
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    } else if (uFilterId == 7) {
        // Soft Beauty (fast edge-preserving bilateral approximation)
        vec2 o = uTexelSize * 2.4;
        vec3 sum = src * 2.0;
        float weightSum = 2.0;
        vec2 offsets[8] = vec2[8](
            vec2( o.x,  0.0), vec2(-o.x,  0.0),
            vec2( 0.0,  o.y), vec2( 0.0, -o.y),
            vec2( o.x,  o.y), vec2(-o.x,  o.y),
            vec2( o.x, -o.y), vec2(-o.x, -o.y)
        );
        for (int i = 0; i < 8; i++) {
            vec3 s = sampleOffset(vTexCoord, offsets[i]);
            float diff = length(s - src);
            float w = exp(-(diff * diff) / 0.014);
            sum += s * w;
            weightSum += w;
        }
        vec3 smoothCol = sum / weightSum;
        // Subtle brightening and healthy warmth without losing eyes/lips sharpness
        smoothCol = pow(clamp(smoothCol, 0.0, 1.0), vec3(0.95));
        smoothCol *= vec3(1.02, 1.005, 0.99);
        outCol = mix(src, clamp(smoothCol, 0.0, 1.0), amt * 0.92);
    } else if (uFilterId == 8) {
        // Vignette (smooth optical edge falloff)
        vec2 p = vScreenUv - 0.5;
        p.x *= 1.15;
        float d = length(p);
        float vig = 1.0 - smoothstep(0.32, 0.86, d) * 0.72;
        vec3 c = src * vig;
        c = mix(c, c * c * (3.0 - 2.0 * c), 0.14);
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    }

    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
"""

    const val VERTEX_ES2 = """
attribute vec4 aPosition;
attribute vec4 aTexCoord;
uniform mat4 uTexMatrix;
uniform vec2 uCropScale;
uniform float uFlipX;
varying vec2 vTexCoord;
varying vec2 vScreenUv;
void main() {
    gl_Position = aPosition;
    vec2 centered = (aTexCoord.xy - 0.5) * uCropScale;
    if (uFlipX > 0.5) {
        centered.x = -centered.x;
    }
    vec2 mapped = centered + 0.5;
    vScreenUv = aTexCoord.xy;
    vTexCoord = (uTexMatrix * vec4(mapped, 0.0, 1.0)).xy;
}
"""

    const val FRAGMENT_ES2 = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
varying vec2 vTexCoord;
varying vec2 vScreenUv;
uniform samplerExternalOES uTexture;
uniform int uFilterId;
uniform float uIntensity;
uniform float uTime;
uniform vec2 uTexelSize;
void main() {
    vec3 src = texture2D(uTexture, vTexCoord).rgb;
    float amt = clamp(uIntensity, 0.0, 1.0);
    if (uFilterId == 4) {
        float g = dot(src, vec3(0.299, 0.587, 0.114));
        g = clamp((g - 0.5) * 1.25 + 0.5, 0.0, 1.0);
        gl_FragColor = vec4(mix(src, vec3(g), amt), 1.0);
    } else if (uFilterId == 2) {
        vec3 c = clamp(src * vec3(1.05, 1.01, 0.94), 0.0, 1.0);
        gl_FragColor = vec4(mix(src, c, amt), 1.0);
    } else if (uFilterId == 3) {
        vec3 c = clamp(src * vec3(0.92, 0.98, 1.08), 0.0, 1.0);
        gl_FragColor = vec4(mix(src, c, amt), 1.0);
    } else if (uFilterId == 8) {
        vec2 p = vScreenUv - 0.5;
        float vig = 1.0 - smoothstep(0.3, 0.85, length(p)) * 0.65;
        gl_FragColor = vec4(mix(src, src * vig, amt), 1.0);
    } else {
        gl_FragColor = vec4(src, 1.0);
    }
}
"""
}
