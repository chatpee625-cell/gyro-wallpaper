package com.example.gyrowallpaper.koi

/**
 * GLSL ES 1.00 シェーダー。座標はすべて「画面ピクセル（左上原点・y下向き）」で渡す。
 */
internal object KoiShaders {

    /** 四角形スプライト（池の底・影・浮き葉・花びら） */
    const val SPRITE_VS = """
attribute vec2 aPos;
uniform vec2 uScreen;
uniform vec2 uCenter;
uniform vec2 uSize;
uniform float uRot;
varying vec2 vUv;
void main() {
    vec2 p = aPos * uSize;
    float c = cos(uRot);
    float s = sin(uRot);
    p = vec2(c * p.x - s * p.y, s * p.x + c * p.y) + uCenter;
    vec2 ndc = p / uScreen * 2.0 - 1.0;
    gl_Position = vec4(ndc.x, -ndc.y, 0.0, 1.0);
    vUv = aPos + 0.5;
}
"""

    /** 鯉：体に沿ったメッシュを、尾ほど大きく左右にしならせる */
    const val KOI_VS = """
attribute vec2 aMesh;
uniform vec2 uScreen;
uniform vec2 uCenter;
uniform float uLen;
uniform float uWid;
uniform float uAngle;
uniform float uPhase;
uniform float uAmp;
uniform float uBend;
varying vec2 vUv;
void main() {
    float t = aMesh.x;
    float tail = 1.0 - t;
    float lat = uAmp * pow(tail, 1.6) * sin(uPhase - t * 3.2)
              + uBend * (t - 0.62) * (t - 0.62);
    vec2 p = vec2((t - 0.6) * uLen, aMesh.y * uWid + lat * uLen);
    float c = cos(uAngle);
    float s = sin(uAngle);
    p = vec2(c * p.x - s * p.y, s * p.x + c * p.y) + uCenter;
    vec2 ndc = p / uScreen * 2.0 - 1.0;
    gl_Position = vec4(ndc.x, -ndc.y, 0.0, 1.0);
    vUv = vec2(t, aMesh.y + 0.5);
}
"""

    /** 乗算済みアルファのテクスチャを、水の色で霞ませて描く。uShadow=1 で黒い影として描く */
    const val TINT_FS = """
precision mediump float;
uniform sampler2D uTex;
uniform vec3 uFogColor;
uniform float uFog;
uniform float uAlpha;
uniform float uShadow;
varying vec2 vUv;
void main() {
    vec4 t = texture2D(uTex, vUv);
    vec3 rgb = mix(t.rgb, uFogColor * t.a, uFog);
    rgb = mix(rgb, vec3(0.0), uShadow);
    gl_FragColor = vec4(rgb, t.a) * uAlpha;
}
"""

    /** 池の底：小石テクスチャ＋ゆらめく光の網目（コースティクス） */
    const val FLOOR_FS = """
precision highp float;
uniform sampler2D uTex;
uniform vec3 uFogColor;
uniform float uFog;
uniform float uTime;
uniform vec2 uWorld;
varying vec2 vUv;

float caustic(vec2 uv, float time) {
    const float TAU = 6.28318530718;
    vec2 p = mod(uv * TAU, TAU) - 250.0;
    vec2 i = p;
    float c = 1.0;
    float inten = 0.005;
    for (int n = 0; n < 4; n++) {
        float t = time * (1.0 - (3.5 / float(n + 1)));
        i = p + vec2(cos(t - i.x) + sin(t + i.y), sin(t - i.y) + cos(t + i.x));
        c += 1.0 / length(vec2(p.x / (sin(i.x + t) / inten), p.y / (cos(i.y + t) / inten)));
    }
    c /= 4.0;
    c = 1.17 - pow(c, 1.4);
    return clamp(pow(abs(c), 8.0), 0.0, 2.0);
}

void main() {
    vec3 base = texture2D(uTex, vUv).rgb;
    vec2 world = vUv * uWorld / 520.0;
    float c = caustic(world, uTime * 0.45 + 23.0);
    vec3 lit = base * (0.62 + vec3(0.85, 1.0, 0.8) * c * 0.75);
    gl_FragColor = vec4(mix(lit, uFogColor, uFog), 1.0);
}
"""

    /** 全画面用 */
    const val FULLSCREEN_VS = """
attribute vec2 aPos;
uniform vec2 uScreen;
varying vec2 vPx;
void main() {
    gl_Position = vec4(aPos * 2.0, 0.0, 1.0);
    vPx = vec2((aPos.x + 0.5) * uScreen.x, (0.5 - aPos.y) * uScreen.y);
}
"""

    /**
     * 水面：波の法線で底を屈折させ、空と木々の映り込み・きらめきを足す。
     * 映り込みは「無限遠」にあるので、傾けると池の底より大きく動く → 奥行き感。
     */
    const val WATER_FS = """
precision highp float;
uniform sampler2D uScene;
uniform vec2 uScreen;
uniform float uTime;
uniform vec2 uTilt;
uniform float uWaveAmp;
uniform vec4 uRipples[8];
varying vec2 vPx;

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

vec2 waveSlope(vec2 p, float t) {
    vec2 g = vec2(0.0);
    vec2 d1 = vec2(0.80, 0.60);  float k1 = 0.011; float a1 = 1.6;
    vec2 d2 = vec2(-0.55, 0.83); float k2 = 0.019; float a2 = 0.9;
    vec2 d3 = vec2(0.96, -0.28); float k3 = 0.031; float a3 = 0.5;
    vec2 d4 = vec2(-0.31, -0.95); float k4 = 0.047; float a4 = 0.3;
    g += d1 * k1 * a1 * cos(dot(d1, p) * k1 + t * 0.9);
    g += d2 * k2 * a2 * cos(dot(d2, p) * k2 + t * 1.3);
    g += d3 * k3 * a3 * cos(dot(d3, p) * k3 + t * 1.7);
    g += d4 * k4 * a4 * cos(dot(d4, p) * k4 + t * 2.3);
    g *= uWaveAmp;
    float unit = uScreen.x / 1440.0;
    for (int i = 0; i < 8; i++) {
        vec4 r = uRipples[i];
        if (r.w > 0.0) {
            vec2 d = p - r.xy;
            float dist = length(d) + 0.001;
            float front = r.z * 260.0 * unit;
            float x = dist - front;
            float width = (40.0 + r.z * 60.0) * unit;
            float env = exp(-x * x / (width * width)) * r.w * exp(-r.z * 0.9);
            float freq = 0.075 / unit;
            g += (d / dist) * env * cos(x * freq) * 0.32;
        }
    }
    return g;
}

vec3 sky(vec2 q) {
    vec3 col = mix(vec3(0.75, 0.86, 0.92), vec3(0.40, 0.55, 0.66), q.y);
    float sun = exp(-dot(q - vec2(0.74, 0.20), q - vec2(0.74, 0.20)) * 30.0);
    col += vec3(1.0, 0.95, 0.82) * sun * 0.9;
    float canopy = smoothstep(0.95, 0.15, length((q - vec2(0.0, -0.1)) * vec2(1.0, 0.8)));
    canopy = max(canopy, smoothstep(0.55, 0.0, length((q - vec2(1.15, 0.95)) * vec2(1.0, 0.9))));
    float n = vnoise(q * 9.0) * 0.6 + vnoise(q * 23.0) * 0.4;
    float leaves = smoothstep(0.42, 0.58, n * 0.7 + canopy * 0.55);
    return mix(col, vec3(0.03, 0.06, 0.04), leaves);
}

void main() {
    float t = mod(uTime, 1000.0);
    vec2 slope = waveSlope(vPx, t);
    vec3 n = normalize(vec3(-slope, 1.0));

    // 屈折：法線の傾きぶん底をずらす
    float unit = uScreen.x / 1440.0;
    vec2 refr = vPx + n.xy * 90.0 * unit;
    vec2 uv = vec2(refr.x / uScreen.x, 1.0 - refr.y / uScreen.y);
    vec3 scene = texture2D(uScene, uv).rgb;

    // 映り込み（傾けると大きく滑る）
    vec2 q = vPx / uScreen - uTilt * 0.22 + n.xy * 1.6;
    vec3 refl = sky(q);
    float fres = 0.10 + 0.5 * (1.0 - n.z);
    float lum = dot(refl, vec3(0.3, 0.59, 0.11));
    vec3 col = scene + refl * fres * smoothstep(0.08, 0.6, lum);

    // きらめき：視線を傾きで変えるので、傾けると光る場所が移る
    vec3 v = normalize(vec3(uTilt * 0.45, 1.0));
    vec3 l = normalize(vec3(-0.10, -0.16, 1.0));
    vec3 h = normalize(l + v);
    float nh = max(dot(n, h), 0.0);
    float spec = pow(nh, 900.0) * 1.6 + pow(nh, 90.0) * 0.06;
    col += vec3(1.0, 0.97, 0.88) * spec;

    // 周辺をわずかに暗く
    vec2 c = vPx / uScreen - 0.5;
    col *= 1.0 - dot(c, c) * 0.55;
    gl_FragColor = vec4(col, 1.0);
}
"""
}
