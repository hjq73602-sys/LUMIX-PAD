#version 320 es
precision highp float;

layout(location = 0) in vec2 aPos;       // [-1, 1] 网格顶点
layout(location = 1) in vec2 aTexCoord;  // [0, 1] 纹理坐标

// 关键面部锚点（由 MediaPipe 478 点归一化传入，范围 [0, 1]）
uniform vec2 uLeftEye;
uniform vec2 uRightEye;
uniform vec2 uNose;
uniform vec2 uMouth;
uniform vec2 uLeftCheek;
uniform vec2 uRightCheek;
uniform vec2 uLeftJaw;
uniform vec2 uRightJaw;
uniform vec2 uChin;
uniform int  uHasFace;

// 脸型轮廓与五官液化参数（0..1 或 -1..1）
uniform float uFaceSlim;
uniform float uFaceNarrow;
uniform float uCheekbone;
uniform float uJawline;
uniform float uChinLength;
uniform float uDoubleChin;
uniform float uEyeEnlarge;
uniform float uEyeDistance;
uniform float uNoseSlim;
uniform float uMouthSmile;
uniform float uLipPlump;

out vec2 vTexCoord;

vec2 applyPush(vec2 uv, vec2 center, vec2 delta, float radius) {
    vec2 d = uv - center;
    float dist2 = dot(d, d);
    float r2 = radius * radius;
    if (dist2 < r2) {
        float t = 1.0 - dist2 / r2;
        return uv - delta * (t * t);
    }
    return uv;
}

vec2 applyRadialScale(vec2 uv, vec2 center, float strength, float radius) {
    vec2 d = uv - center;
    float dist2 = dot(d, d);
    float r2 = radius * radius;
    if (dist2 < r2) {
        float t = 1.0 - dist2 / r2;
        return center + d * (1.0 - strength * t * t);
    }
    return uv;
}

void main() {
    vec2 uv = aTexCoord;
    if (uHasFace == 1) {
        // 1. 瘦脸 + 窄脸 + 颧骨内推 + 下颌收紧
        if (uFaceSlim > 0.001) {
            float s = uFaceSlim * 0.042;
            uv = applyPush(uv, uLeftCheek + vec2(0.0, 0.04), vec2(s, -s * 0.12), 0.18);
            uv = applyPush(uv, uRightCheek + vec2(0.0, 0.04), vec2(-s, -s * 0.12), 0.18);
            uv = applyPush(uv, uLeftJaw, vec2(s * 0.9, -s * 0.15), 0.15);
            uv = applyPush(uv, uRightJaw, vec2(-s * 0.9, -s * 0.15), 0.15);
        }
        if (uFaceNarrow > 0.001) {
            float s = uFaceNarrow * 0.036;
            uv = applyPush(uv, uLeftCheek - vec2(0.02, 0.0), vec2(s, 0.0), 0.22);
            uv = applyPush(uv, uRightCheek + vec2(0.02, 0.0), vec2(-s, 0.0), 0.22);
        }
        if (uCheekbone > 0.001) {
            float s = uCheekbone * 0.032;
            uv = applyPush(uv, uLeftCheek, vec2(s, 0.0), 0.12);
            uv = applyPush(uv, uRightCheek, vec2(-s, 0.0), 0.12);
        }
        if (uJawline > 0.001) {
            float s = uJawline * 0.038;
            uv = applyPush(uv, uLeftJaw, vec2(s, -s * 0.22), 0.13);
            uv = applyPush(uv, uRightJaw, vec2(-s, -s * 0.22), 0.13);
        }
        if (abs(uChinLength) > 0.001) {
            uv = applyPush(uv, uChin, vec2(0.0, uChinLength * 0.028), 0.14);
        }
        if (uDoubleChin > 0.001) {
            float s = uDoubleChin * 0.042;
            uv = applyPush(uv, uChin + vec2(0.0, 0.035), vec2(0.0, -s), 0.15);
        }
        // 2. 五官精细调整：大眼、眼距、缩鼻翼、嘴角微笑、唇形
        if (uEyeEnlarge > 0.001) {
            uv = applyRadialScale(uv, uLeftEye, uEyeEnlarge * 0.24, 0.07);
            uv = applyRadialScale(uv, uRightEye, uEyeEnlarge * 0.24, 0.07);
        }
        if (abs(uEyeDistance) > 0.001) {
            float s = uEyeDistance * 0.016;
            uv = applyPush(uv, uLeftEye, vec2(-s, 0.0), 0.08);
            uv = applyPush(uv, uRightEye, vec2(s, 0.0), 0.08);
        }
        if (uNoseSlim > 0.001) {
            float s = uNoseSlim * 0.020;
            uv = applyPush(uv, uNose - vec2(0.03, 0.0), vec2(s, 0.0), 0.07);
            uv = applyPush(uv, uNose + vec2(0.03, 0.0), vec2(-s, 0.0), 0.07);
        }
        if (uMouthSmile > 0.001) {
            float s = uMouthSmile * 0.020;
            uv = applyPush(uv, uMouth - vec2(0.05, 0.0), vec2(-s * 0.18, -s), 0.06);
            uv = applyPush(uv, uMouth + vec2(0.05, 0.0), vec2(s * 0.18, -s), 0.06);
        }
        if (abs(uLipPlump) > 0.001) {
            uv = applyRadialScale(uv, uMouth, uLipPlump * 0.16, 0.07);
        }
    }
    vTexCoord = clamp(uv, vec2(0.0), vec2(1.0));
    gl_Position = vec4(aPos, 0.0, 1.0);
}
