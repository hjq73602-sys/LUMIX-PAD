#version 320 es
precision highp float;

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uLinearImage;   // RGBA16F 线性工作空间图像
uniform sampler2D uSkinMask;      // R8 精准面部肤色蒙版（已去背景、抠五官）
uniform sampler3D uLut3D;         // 33^3 / 65^3 3D LUT 纹理
uniform vec2      uTexelSize;

// 光影（Scene-Linear）
uniform float uExposureEv;
uniform float uContrast;
uniform float uHighlights;
uniform float uShadows;
uniform float uWhites;
uniform float uBlacks;
uniform float uFilmicShoulder;

// 色彩（Bradford WB + OKLab）
uniform float uTempShift;
uniform float uTintShift;
uniform float uVibrance;
uniform float uSaturation;
uniform float uColorDensity;

// 精准面部肤质精修（仅作用于 uSkinMask）
uniform float uSkinSmooth;
uniform float uTextureKeep;
uniform float uShineRemove;
uniform float uSkinBright;
uniform float uSkinRosy;
uniform float uSoftMist;
uniform float uVignette;

// 3D LUT 与 CST 控制
uniform int   uHasLut;
uniform int   uLutInputSpace;     // 0 = V-Log/V-Gamut, 1 = Rec709/sRGB
uniform float uLutStrength;
uniform int   uLutColorOnly;
uniform float uLutSize;

// 交互辅助
uniform int   uShowSkinMask;
uniform int   uSplitCompare;
uniform float uSplitRatio;

// --- 1. Bradford LMS 白平衡色适应 ---
vec3 applyBradfordWB(vec3 linearRgb, float temp, float tint) {
    const mat3 rgbToLms = mat3(
        0.31399022, 0.15537241, 0.01775239,
        0.63951294, 0.75789446, 0.10944209,
        0.04649755, 0.08670142, 0.87256922
    );
    const mat3 lmsToRgb = mat3(
         5.47221206, -1.12524190,  0.02980165,
        -4.64196010,  2.29317094, -0.19318073,
         0.16963708, -0.16789520,  1.16364789
    );
    vec3 lms = rgbToLms * linearRgb;
    vec3 scale = vec3(
        1.0 + temp * 0.22 + tint * 0.06,
        1.0 - tint * 0.16,
        1.0 - temp * 0.24 + tint * 0.06
    );
    return max(vec3(0.0), lmsToRgb * (lms * scale));
}

// --- 2. Panasonic V-Log 精确对数曲线编码（CST） ---
vec3 linearToPanasonicVLog(vec3 x) {
    const float cut1 = 0.01;
    const float b = 0.00873;
    const float c = 0.241514;
    const float d = 0.598206;
    vec3 low = 5.6 * x + 0.125;
    vec3 high = c * log(max(x + b, vec3(1e-6))) / log(10.0) + d;
    return mix(low, high, step(vec3(cut1), x));
}

// --- 3. 四面体 3D LUT 插值（高精度零色带） ---
vec3 sampleLutTetrahedral(sampler3D lutTex, vec3 c, float lutSize) {
    vec3 scaled = clamp(c, 0.0, 1.0) * (lutSize - 1.0);
    vec3 base = floor(scaled);
    vec3 f = scaled - base;
    float inv = 1.0 / lutSize;
    vec3 b0 = (base + 0.5) * inv;
    vec3 dx = vec3(inv, 0.0, 0.0);
    vec3 dy = vec3(0.0, inv, 0.0);
    vec3 dz = vec3(0.0, 0.0, inv);

    vec3 c000 = texture(lutTex, b0).rgb;
    vec3 c111 = texture(lutTex, b0 + dx + dy + dz).rgb;

    if (f.r > f.g) {
        if (f.g > f.b) {
            vec3 c100 = texture(lutTex, b0 + dx).rgb;
            vec3 c110 = texture(lutTex, b0 + dx + dy).rgb;
            return (1.0 - f.r) * c000 + (f.r - f.g) * c100 + (f.g - f.b) * c110 + f.b * c111;
        } else if (f.r > f.b) {
            vec3 c100 = texture(lutTex, b0 + dx).rgb;
            vec3 c101 = texture(lutTex, b0 + dx + dz).rgb;
            return (1.0 - f.r) * c000 + (f.r - f.b) * c100 + (f.b - f.g) * c101 + f.g * c111;
        } else {
            vec3 c001 = texture(lutTex, b0 + dz).rgb;
            vec3 c101 = texture(lutTex, b0 + dx + dz).rgb;
            return (1.0 - f.b) * c000 + (f.b - f.r) * c001 + (f.r - f.g) * c101 + f.g * c111;
        }
    } else {
        if (f.b > f.g) {
            vec3 c001 = texture(lutTex, b0 + dz).rgb;
            vec3 c011 = texture(lutTex, b0 + dy + dz).rgb;
            return (1.0 - f.b) * c000 + (f.b - f.g) * c001 + (f.g - f.r) * c011 + f.r * c111;
        } else if (f.b > f.r) {
            vec3 c010 = texture(lutTex, b0 + dy).rgb;
            vec3 c011 = texture(lutTex, b0 + dy + dz).rgb;
            return (1.0 - f.g) * c000 + (f.g - f.b) * c010 + (f.b - f.r) * c011 + f.r * c111;
        } else {
            vec3 c010 = texture(lutTex, b0 + dy).rgb;
            vec3 c110 = texture(lutTex, b0 + dx + dy).rgb;
            return (1.0 - f.g) * c000 + (f.g - f.r) * c010 + (f.r - f.b) * c110 + f.b * c111;
        }
    }
}

// --- 4. OKLab 感知均匀色彩空间互转 ---
vec3 linearRgbToOklab(vec3 c) {
    float l = 0.4122214708 * c.r + 0.5363325363 * c.g + 0.0514459929 * c.b;
    float m = 0.2119034982 * c.r + 0.6806995451 * c.g + 0.1073969566 * c.b;
    float s = 0.0883024619 * c.r + 0.2817188376 * c.g + 0.6299787005 * c.b;
    float l_ = pow(max(l, 0.0), 1.0 / 3.0);
    float m_ = pow(max(m, 0.0), 1.0 / 3.0);
    float s_ = pow(max(s, 0.0), 1.0 / 3.0);
    return vec3(
        0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_,
        1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_,
        0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_
    );
}

vec3 oklabToLinearRgb(vec3 lab) {
    float l_ = lab.x + 0.3963377774 * lab.y + 0.2158037573 * lab.z;
    float m_ = lab.x - 0.1055613458 * lab.y - 0.0638541728 * lab.z;
    float s_ = lab.x - 0.0894841775 * lab.y - 1.2914855480 * lab.z;
    float l = l_ * l_ * l_;
    float m = m_ * m_ * m_;
    float s = s_ * s_ * s_;
    return max(vec3(0.0), vec3(
         4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
    ));
}

// --- 5. Filmic 高光柔和滚落 ---
vec3 filmicRollOff(vec3 x, float shoulder) {
    vec3 filmic = (x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14);
    return mix(x, filmic, clamp(shoulder, 0.0, 1.0));
}

vec3 linearToSrgb(vec3 c) {
    vec3 lo = 12.92 * c;
    vec3 hi = 1.055 * pow(max(c, vec3(0.0)), vec3(1.0 / 2.4)) - 0.055;
    return clamp(mix(lo, hi, step(vec3(0.0031308), c)), 0.0, 1.0);
}

void main() {
    vec3 origLinear = texture(uLinearImage, vTexCoord).rgb;
    if (uSplitCompare == 1 && vTexCoord.x < uSplitRatio) {
        fragColor = vec4(linearToSrgb(origLinear), 1.0);
        return;
    }

    float skinMask = texture(uSkinMask, vTexCoord).r;

    // 1. 场景线性曝光与 Bradford 白平衡
    vec3 color = origLinear * exp2(uExposureEv);
    color = applyBradfordWB(color, uTempShift, uTintShift);

    // 2. 精准面部肤色蒙版高低频磨皮与去油光（绝不影响背景）
    if (skinMask > 0.01 && (uSkinSmooth > 0.001 || uShineRemove > 0.001 || abs(uSkinBright) > 0.001 || abs(uSkinRosy) > 0.001)) {
        // 局部表面低频采样（5-tap 边缘保持）
        vec3 s1 = texture(uLinearImage, vTexCoord + vec2(uTexelSize.x * 3.0, 0.0)).rgb * exp2(uExposureEv);
        vec3 s2 = texture(uLinearImage, vTexCoord - vec2(uTexelSize.x * 3.0, 0.0)).rgb * exp2(uExposureEv);
        vec3 s3 = texture(uLinearImage, vTexCoord + vec2(0.0, uTexelSize.y * 3.0)).rgb * exp2(uExposureEv);
        vec3 s4 = texture(uLinearImage, vTexCoord - vec2(0.0, uTexelSize.y * 3.0)).rgb * exp2(uExposureEv);
        vec3 lowFreq = (color + s1 + s2 + s3 + s4) * 0.2;
        vec3 highFreq = color - lowFreq;
        float edgeW = clamp(1.0 - length(highFreq) * 5.0, 0.1, 1.0);
        color = mix(color, lowFreq + highFreq * uTextureKeep * 0.5, uSkinSmooth * skinMask * edgeW * 0.85);

        float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
        if (uShineRemove > 0.001 && luma > 0.62) {
            color *= mix(1.0, 0.82, uShineRemove * skinMask * clamp((luma - 0.62) * 2.5, 0.0, 1.0));
        }
        color *= (1.0 + uSkinBright * 0.28 * skinMask);
        color.r *= (1.0 + uSkinRosy * 0.14 * skinMask);
        color.g *= (1.0 - uSkinRosy * 0.04 * skinMask);
    }

    // 3. 分区影调（高光 / 阴影 / 白黑场 / 对比度）
    float lum = dot(color, vec3(0.2126, 0.7152, 0.0722));
    float hiW = smoothstep(0.35, 1.0, lum);
    float shW = 1.0 - smoothstep(0.0, 0.45, lum);
    color *= exp2(uHighlights * 0.8 * hiW + uShadows * 0.9 * shW);
    color = max(vec3(0.0), color + uBlacks * 0.04 * (1.0 - lum) + uWhites * 0.08 * lum);
    color = pow(max(color, vec3(1e-5)), vec3(1.0 + uContrast * 0.55));
    color = filmicRollOff(color, uFilmicShoulder);

    // 4. OKLab 感知均匀色彩与胶片色彩密度
    vec3 lab = linearRgbToOklab(color);
    float chroma = length(lab.yz);
    float hueAngle = atan(lab.z, lab.y); // 肤色保护角
    float skinProtect = 1.0 - 0.5 * exp(-pow((hueAngle - 0.78) / 0.38, 2.0));
    float vibGain = 1.0 + uVibrance * 0.65 * (1.0 - clamp(chroma * 3.0, 0.0, 1.0)) * skinProtect;
    float satGain = 1.0 + uSaturation * 0.75;
    lab.yz *= max(0.0, vibGain * satGain);
    lab.x = max(0.0, lab.x - uColorDensity * 0.18 * chroma);
    color = oklabToLinearRgb(lab);

    // 5. CST 色彩空间对齐 + 四面体 3D LUT
    if (uHasLut == 1 && uLutStrength > 0.001) {
        vec3 lutInput = (uLutInputSpace == 0) ? linearToPanasonicVLog(color) : linearToSrgb(color);
        vec3 lutOutSrgb = sampleLutTetrahedral(uLut3D, lutInput, uLutSize);
        vec3 lutOutLinear = pow(max(lutOutSrgb, vec3(0.0)), vec3(2.2));
        if (uLutColorOnly == 1) {
            vec3 baseLab = linearRgbToOklab(color);
            vec3 lutLab = linearRgbToOklab(lutOutLinear);
            vec3 merged = vec3(baseLab.x, mix(baseLab.yz, lutLab.yz, uLutStrength));
            color = oklabToLinearRgb(merged);
        } else {
            color = mix(color, lutOutLinear, uLutStrength);
        }
    }

    // 6. 1/4 黑柔滤镜与人像暗角
    if (uSoftMist > 0.001) {
        vec3 glow = max(vec3(0.0), color - vec3(0.55));
        color += glow * uSoftMist * 0.35;
    }
    if (abs(uVignette) > 0.001) {
        vec2 p = (vTexCoord - 0.5) * 2.0;
        float r2 = dot(p, p);
        color *= (1.0 + max(0.0, r2 - 0.4) * uVignette * 0.45);
    }

    vec3 outSrgb = linearToSrgb(color);
    if (uShowSkinMask == 1 && skinMask > 0.05) {
        outSrgb = mix(outSrgb, vec3(0.925, 0.282, 0.600), skinMask * 0.48);
    }
    fragColor = vec4(outSrgb, 1.0);
}
