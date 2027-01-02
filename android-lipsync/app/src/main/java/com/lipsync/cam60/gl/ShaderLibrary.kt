package com.lipsync.cam60.gl

/**
 * OpenGL ES 3.2 (with GLES 2.0 fallback) shader library tuned for Mali-G57 MC2 (TECNO-CLA6):
 * - Stage 1 (VERTEX_ES3 / FRAGMENT_ES3): OES capture, 9 creative filters, Gyro-EIS vertex matrix.
 * - Stage 2a (TEMPORAL_FRAGMENT_ES3): Motion-masked ping-pong Temporal Denoise (zero lip/eye smear).
 * - Stage 2b (POST_VERTEX_ES3 / POST_FRAGMENT_ES3): AMD FidelityFX CAS, Shadow Lift + Highlight Roll,
 *   3D LUT (GL_TEXTURE_3D 16x16x16), and triangular dithering de-banding.
 * - Supports uRotate90Ccw so MediaCodec ALWAYS receives strictly landscape 1920x1080 frames
 *   (rotated 90° CCW; MediaMuxer orientationHint=90 restores upright 1080x1920 portrait with zero stretch).
 */
object ShaderLibrary {

    const val VERTEX_ES3 = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec4 aTexCoord;
uniform mat4 uTexMatrix;
uniform vec2 uCropScale;
uniform float uFlipX;
uniform float uRotate90Ccw;
uniform vec2 uEisOffset;
uniform float uEisRoll;
uniform float uEisZoom;
out vec2 vTexCoord;
out vec2 vScreenUv;
void main() {
    gl_Position = aPosition;
    vec2 uv = aTexCoord.xy;
    if (uRotate90Ccw > 0.5) {
        uv = vec2(uv.y, 1.0 - uv.x);
    }
    vec2 centered = (uv - 0.5) * uCropScale;
    // GPU Gyroscope EIS transform (zero 30fps HAL penalty)
    float eisScale = clamp(uEisZoom, 0.85, 1.0);
    centered *= eisScale;
    if (abs(uEisRoll) > 0.0001) {
        float c = cos(uEisRoll);
        float s = sin(uEisRoll);
        centered = vec2(centered.x * c - centered.y * s, centered.x * s + centered.y * c);
    }
    centered += uEisOffset;
    centered = clamp(centered, vec2(-0.499), vec2(0.499));
    if (uFlipX > 0.5) {
        centered.x = -centered.x;
    }
    vec2 mapped = centered + 0.5;
    vScreenUv = uv;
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
    vec3 src = texture(uTexture, vTexCoord).rgb;
    float amt = clamp(uIntensity, 0.0, 1.0);

    if (uFilterId == 0 || amt <= 0.001) {
        fragColor = vec4(src, 1.0);
        return;
    }

    vec3 outCol = src;

    if (uFilterId == 1) {
        // Soft Glow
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
        // Clean Warm
        vec3 c = pow(clamp(src, 0.0, 1.0), vec3(0.96, 0.97, 1.01));
        c = c * vec3(1.055, 1.015, 0.945) + vec3(0.012, 0.006, -0.005);
        c = mix(c, c * c * (3.0 - 2.0 * c), 0.22);
        c = applySaturation(c, 1.08);
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    } else if (uFilterId == 3) {
        // Cool Mood
        vec3 c = src;
        float g = luma(c);
        c *= mix(vec3(0.90, 0.98, 1.08), vec3(1.01, 1.00, 1.03), smoothstep(0.2, 0.85, g));
        c = mix(c, c * c * (3.0 - 2.0 * c), 0.34);
        c = applySaturation(c, 0.92);
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    } else if (uFilterId == 4) {
        // Noir
        float g = dot(src, vec3(0.299, 0.587, 0.114));
        g = smoothstep(0.02, 0.98, clamp((g - 0.5) * 1.28 + 0.5, 0.0, 1.0));
        outCol = mix(src, clamp(vec3(g * 0.99, g, g * 1.01), 0.0, 1.0), amt);
    } else if (uFilterId == 5) {
        // Film Grain
        vec3 c = (src * 0.92 + vec3(0.032, 0.026, 0.018)) * vec3(1.04, 1.01, 0.93);
        c = applySaturation(c, 0.88);
        float noise = hash12(vScreenUv * vec2(720.0, 1280.0) + fract(uTime * 17.3) * 100.0) - 0.5;
        float mask = 1.0 - smoothstep(0.4, 0.98, luma(c)) * 0.45;
        c += noise * 0.095 * mask;
        vec2 p = vScreenUv - 0.5;
        c *= clamp(1.0 - dot(p, p) * 0.55, 0.65, 1.0);
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    } else if (uFilterId == 6) {
        // Vivid Pop
        float g = luma(src);
        float curSat = max(src.r, max(src.g, src.b)) - min(src.r, min(src.g, src.b));
        vec3 c = mix(vec3(g), src, mix(1.42, 1.12, curSat));
        c = mix(c, c * c * (3.0 - 2.0 * c), 0.28) * 1.03;
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    } else if (uFilterId == 7) {
        // Soft Beauty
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
        vec3 smoothCol = pow(clamp(sum / weightSum, 0.0, 1.0), vec3(0.95)) * vec3(1.02, 1.005, 0.99);
        outCol = mix(src, clamp(smoothCol, 0.0, 1.0), amt * 0.92);
    } else if (uFilterId == 8) {
        // Vignette
        vec2 p = vScreenUv - 0.5;
        p.x *= 1.15;
        float vig = 1.0 - smoothstep(0.32, 0.86, length(p)) * 0.72;
        vec3 c = src * vig;
        c = mix(c, c * c * (3.0 - 2.0 * c), 0.14);
        outCol = mix(src, clamp(c, 0.0, 1.0), amt);
    }

    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
"""

    // Stage 2 vertex shader for both Temporal NR pass and Final Post pass (handles crop + 90° CCW encode rotation)
    const val POST_VERTEX_ES3 = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec4 aTexCoord;
uniform vec2 uCropScale;
uniform float uRotate90Ccw;
out vec2 vUv;
void main() {
    gl_Position = aPosition;
    vec2 uv = aTexCoord.xy;
    if (uRotate90Ccw > 0.5) {
        uv = vec2(uv.y, 1.0 - uv.x);
    }
    vec2 centered = (uv - 0.5) * uCropScale;
    vUv = centered + 0.5;
}
"""

    // Stage 2a: Motion-masked Temporal Denoise (prevents ghosting on lips/eyes in LipSync mode)
    const val TEMPORAL_FRAGMENT_ES3 = """#version 300 es
precision mediump float;
in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uSceneTex;
uniform sampler2D uPrevTex;
uniform float uStrength;
uniform float uHasHistory;
uniform vec2 uTexelSize;

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec3 cur = texture(uSceneTex, vUv).rgb;
    if (uHasHistory < 0.5 || uStrength <= 0.01) {
        fragColor = vec4(cur, 1.0);
        return;
    }
    vec3 prev = texture(uPrevTex, vUv).rgb;
    // Compare luma + chroma difference across current vs previous frame
    vec3 d = abs(cur - prev);
    float diff = max(d.r, max(d.g, d.b)) * 0.65 + (d.r + d.g + d.b) * 0.12;
    // Also check small neighborhood variance to detect moving edges cleanly
    vec3 n1 = texture(uSceneTex, clamp(vUv + vec2(uTexelSize.x, 0.0), 0.001, 0.999)).rgb;
    vec3 n2 = texture(uSceneTex, clamp(vUv + vec2(0.0, uTexelSize.y), 0.001, 0.999)).rgb;
    float localEdge = abs(luma(n1) - luma(cur)) + abs(luma(n2) - luma(cur));
    float threshold = mix(0.035, 0.095, clamp(uStrength, 0.0, 1.0)) + localEdge * 0.35;
    float motionMask = smoothstep(threshold * 0.35, threshold, diff);
    // Keep at most 0.72 history weight on completely static pixels; 0.0 on moving lips/hands
    float alpha = (1.0 - motionMask) * clamp(uStrength, 0.0, 1.0) * 0.72;
    fragColor = vec4(mix(cur, prev, alpha), 1.0);
}
"""

    // Stage 2b: AMD FidelityFX CAS + Shadow Lift/Highlight Roll + 3D LUT + Triangular Dithering De-banding
    const val POST_FRAGMENT_ES3 = """#version 300 es
precision mediump float;
precision mediump sampler3D;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uSceneTex;
uniform sampler3D uLutTex;
uniform vec2 uTexelSize;
uniform float uCasSharpness;
uniform float uShadowLift;
uniform float uDebanding;
uniform float uLutIntensity;
uniform float uHasLut;
uniform float uTime;

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

void main() {
    vec2 uv = clamp(vUv, vec2(0.0), vec2(1.0));
    vec3 col = texture(uSceneTex, uv).rgb;

    // 1. AMD FidelityFX CAS (Contrast Adaptive Sharpening — crisp detail without halos)
    if (uCasSharpness > 0.01) {
        vec3 b = texture(uSceneTex, clamp(uv + vec2(0.0, -uTexelSize.y), 0.001, 0.999)).rgb;
        vec3 d = texture(uSceneTex, clamp(uv + vec2(-uTexelSize.x, 0.0), 0.001, 0.999)).rgb;
        vec3 f = texture(uSceneTex, clamp(uv + vec2(uTexelSize.x, 0.0), 0.001, 0.999)).rgb;
        vec3 h = texture(uSceneTex, clamp(uv + vec2(0.0, uTexelSize.y), 0.001, 0.999)).rgb;

        vec3 mn = min(col, min(min(b, d), min(f, h)));
        vec3 mx = max(col, max(max(b, d), max(f, h)));
        vec3 amp = sqrt(clamp(min(mn, 1.0 - mx) / max(mx, vec3(0.001)), 0.0, 1.0));
        float peak = -1.0 / (8.0 - 3.0 * clamp(uCasSharpness, 0.0, 1.0));
        vec3 w = amp * peak;
        col = clamp((col + (b + d + f + h) * w) / (1.0 + 4.0 * w), 0.0, 1.0);
    }

    // 2. Shadow Lift + Soft Highlight Recovery
    if (uShadowLift > 0.01) {
        float lift = clamp(uShadowLift, 0.0, 1.0);
        float yL = luma(col);
        float shadowMask = (1.0 - yL) * (1.0 - yL);
        float boost = 1.0 + lift * 0.55 * shadowMask;
        float highlightRoll = yL > 0.84 ? (1.0 - (yL - 0.84) * lift * 0.38) : 1.0;
        col = clamp(col * (boost * highlightRoll), 0.0, 1.0);
    }

    // 3. Hardware 3D LUT (16x16x16 trilinear)
    if (uHasLut > 0.5 && uLutIntensity > 0.01) {
        vec3 lutCoord = col * (15.0 / 16.0) + (0.5 / 16.0);
        vec3 graded = texture(uLutTex, lutCoord).rgb;
        col = mix(col, graded, clamp(uLutIntensity, 0.0, 1.0));
    }

    // 4. Triangular dithering de-banding (removes 8-bit gradients on walls/skin)
    if (uDebanding > 0.5) {
        vec2 seed = uv * vec2(1080.0, 1920.0) + fract(uTime * 11.7) * 37.0;
        float r1 = hash12(seed);
        float r2 = hash12(seed + vec2(17.1, 31.7));
        float dither = (r1 + r2 - 1.0) * (1.0 / 255.0);
        col = clamp(col + dither, 0.0, 1.0);
    }

    fragColor = vec4(col, 1.0);
}
"""

    const val VERTEX_ES2 = """
attribute vec4 aPosition;
attribute vec4 aTexCoord;
uniform mat4 uTexMatrix;
uniform vec2 uCropScale;
uniform float uFlipX;
uniform float uRotate90Ccw;
uniform vec2 uEisOffset;
uniform float uEisRoll;
uniform float uEisZoom;
varying vec2 vTexCoord;
varying vec2 vScreenUv;
void main() {
    gl_Position = aPosition;
    vec2 uv = aTexCoord.xy;
    if (uRotate90Ccw > 0.5) {
        uv = vec2(uv.y, 1.0 - uv.x);
    }
    vec2 centered = (uv - 0.5) * uCropScale * uEisZoom + uEisOffset;
    if (uFlipX > 0.5) {
        centered.x = -centered.x;
    }
    vec2 mapped = clamp(centered, vec2(-0.499), vec2(0.499)) + 0.5;
    vScreenUv = uv;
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
        gl_FragColor = vec4(mix(src, clamp(src * vec3(1.05, 1.01, 0.94), 0.0, 1.0), amt), 1.0);
    } else if (uFilterId == 3) {
        gl_FragColor = vec4(mix(src, clamp(src * vec3(0.92, 0.98, 1.08), 0.0, 1.0), amt), 1.0);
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
