package com.example.gyrowallpaper.ranma

/**
 * 欄間のシェーダー。画面全体の四角形 1 枚に、高さマップの中を視線でたどって（視差遮蔽マッピング）
 * 彫刻を描く。透かしの奥には障子と組子が見える。
 */
internal object RanmaShaders {

    const val VS = """
attribute vec2 aPos;
varying vec2 vNdc;
void main() {
    vNdc = aPos;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    const val FS = """
precision highp float;
uniform sampler2D uHeightTex;
uniform sampler2D uNormalTex;
uniform vec2 uPanel;
uniform vec3 uEye;
uniform vec3 uLight;
uniform float uDepth;
uniform float uBgDepth;
varying vec2 vNdc;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1.0, 0.0)), f.x),
               mix(hash12(i + vec2(0.0, 1.0)), hash12(i + vec2(1.0, 1.0)), f.x), f.y);
}
float fbm(vec2 p) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        s += a * vnoise(p);
        p = p * 2.03 + vec2(1.7, 9.2);
        a *= 0.5;
    }
    return s;
}

float heightAt(vec2 uv) { return texture2D(uHeightTex, uv).r; }

// 欅の木目。p はワールド座標（z は彫りの深さ方向）。region: 0 彫刻/縦框, 1 横框
vec3 wood(vec3 p, float horizontal) {
    vec2 q = horizontal > 0.5 ? p.yx : p.xy;
    float warp = fbm(vec2(q.x * 0.06, q.y * 0.010)) * 7.0 + fbm(vec2(q.x * 0.3, q.y * 0.05)) * 0.8;
    float w = q.x * 0.45 + warp * 0.7 + p.z * 0.35;
    float ring = fract(w);
    float late = smoothstep(0.55, 0.95, ring) * (1.0 - smoothstep(0.95, 1.0, ring));
    float pores = vnoise(vec2(q.x * 4.0, q.y * 0.22)) * 0.5 + vnoise(vec2(q.x * 9.0, q.y * 0.6)) * 0.5;
    vec3 early = vec3(0.70, 0.48, 0.27);
    vec3 dark = vec3(0.58, 0.37, 0.19);
    vec3 col = mix(early, dark, late * 0.45);
    col *= 0.94 + 0.08 * pores;
    col *= 0.92 + 0.14 * vnoise(q * vec2(0.04, 0.012));
    return col;
}

// 透かしの奥：ほの明るい障子と組子
vec3 shoji(vec2 p) {
    vec3 paper = vec3(0.075, 0.062, 0.050);
    paper *= 0.70 + 0.45 * smoothstep(-1.2, 0.8, p.x / uPanel.x * 1.4 + p.y / uPanel.y * 0.8);
    paper *= 0.95 + 0.05 * vnoise(p * 0.9);
    vec2 cell = vec2(12.0, 17.0);
    vec2 g = abs(fract(p / cell + 0.5) - 0.5) * cell;
    float bar = 1.0 - smoothstep(0.35, 0.65, min(g.x, g.y));
    vec3 kumiko = vec3(0.030, 0.022, 0.016);
    return mix(paper, kumiko, bar * 0.7);
}

void main() {
    vec2 world = vNdc * 0.5 * uPanel;
    vec3 P = vec3(world, 0.0);
    vec3 r = normalize(P - uEye);
    vec2 uv0 = world / uPanel + 0.5;
    vec2 dUV = (r.xy / -r.z) * uDepth / uPanel;

    // ---- 視差遮蔽：表面に当たるまで奥へ
    const int STEPS = 40;
    float stepL = 1.0 / float(STEPS);
    float layer = 0.0;
    vec2 uv = uv0;
    float surf = 1.0 - heightAt(uv);
    float prevLayer = 0.0;
    float prevSurf = surf;
    for (int i = 0; i < STEPS; i++) {
        if (layer >= surf) break;
        prevLayer = layer;
        prevSurf = surf;
        layer += stepL;
        uv = uv0 + dUV * layer;
        surf = 1.0 - heightAt(uv);
    }
    // 二分探索で境目を詰める
    float lo = prevLayer;
    float hi = layer;
    for (int k = 0; k < 6; k++) {
        float mid = 0.5 * (lo + hi);
        float sm = 1.0 - heightAt(uv0 + dUV * mid);
        if (mid >= sm) hi = mid; else lo = mid;
    }
    layer = hi;
    uv = uv0 + dUV * layer;

    vec4 hs = texture2D(uHeightTex, uv);
    float cover = hs.a;
    vec3 hitW = vec3((uv - 0.5) * uPanel, -layer * uDepth);

    // ---- 背景（透かしの奥）
    vec3 bgP = P + r * (uBgDepth / -r.z);
    vec3 bg = shoji(bgP.xy);

    // ---- 木の陰影
    vec3 n = normalize(texture2D(uNormalTex, uv).xyz * 2.0 - 1.0);
    vec3 L = normalize(uLight);
    vec3 V = normalize(uEye - hitW);

    // 自己影：光の方向へ高さマップをたどる
    vec2 dUVL = (L.xy / L.z) * uDepth / uPanel;
    float shadow = 0.0;
    const int SSTEPS = 14;
    float jit = hash12(gl_FragCoord.xy) * 0.9;
    for (int j = 1; j <= SSTEPS; j++) {
        float t = (float(j) - jit) / float(SSTEPS) * layer;
        float rayDepth = layer - t;
        float s = 1.0 - heightAt(uv + dUVL * t);
        shadow = max(shadow, clamp((rayDepth - s) * 6.0, 0.0, 1.0) * (1.0 - 0.6 * float(j) / float(SSTEPS)));
    }
    float lit = 1.0 - shadow * 0.92;

    float cav = hs.g * 2.0 - 1.0;
    float ao = 1.0 - smoothstep(0.0, 0.6, cav) * 0.55;
    float wear = smoothstep(0.0, -0.5, cav);
    vec3 albedo = wood(hitW, step(0.75, hs.b));
    albedo = mix(albedo, albedo * 1.18 + 0.02, wear * 0.6);
    albedo *= mix(1.0, 0.45, layer);

    float ndl = max(dot(n, L), 0.0);
    vec3 lightCol = vec3(1.0, 0.90, 0.74);
    vec3 col = albedo * (vec3(0.16, 0.13, 0.10) * (0.5 + 0.5 * n.z) * ao + lightCol * ndl * lit * 0.88 * mix(1.0, 0.8, 1.0 - ao));
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(n, H), 0.0), 24.0) * (0.06 + 0.12 * wear) * lit;
    col += lightCol * spec;

    // 透かしの側面（鋸で挽いた面）は光が回りにくく、少し沈んだ色
    float wall = smoothstep(0.35, 0.85, 1.0 - n.z);
    col *= mix(1.0, 0.62, wall);
    vec3 outCol = mix(bg, col, smoothstep(0.30, 0.70, cover));
    // 周辺をわずかに暗く
    vec2 c = vNdc;
    outCol *= 1.0 - 0.30 * smoothstep(0.4, 1.4, length(c * vec2(1.0, 0.8)));
    gl_FragColor = vec4(outCol, 1.0);
}
"""
}
