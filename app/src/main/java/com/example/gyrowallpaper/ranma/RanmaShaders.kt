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

float heightAt(vec2 uv) {
    vec4 t = texture2D(uHeightTex, uv);
    return (t.r * 255.0 * 256.0 + t.b * 255.0) / 65535.0;
}

// 檜・楠の木目。p はワールド座標（z は彫りの深さ方向）。horizontal: 横框
vec3 wood(vec3 p, float horizontal) {
    vec2 q = horizontal > 0.5 ? p.yx : p.xy;
    float warp = fbm(vec2(q.x * 0.06, q.y * 0.010)) * 7.0 + fbm(vec2(q.x * 0.3, q.y * 0.05)) * 0.8;
    float w = q.x * 0.45 + warp * 0.7 + p.z * 0.35;
    float ring = fract(w);
    float late = smoothstep(0.55, 0.95, ring) * (1.0 - smoothstep(0.95, 1.0, ring));
    float fine = 0.5 + 0.5 * sin(q.x * 11.0 + warp * 9.0 + p.z * 4.0);
    float pores = vnoise(vec2(q.x * 6.0, q.y * 0.35));
    vec3 early = vec3(0.76, 0.56, 0.34);
    vec3 dark = vec3(0.64, 0.44, 0.24);
    vec3 col = mix(early, dark, late * 0.35);
    col *= 0.97 + 0.04 * fine;
    col *= 0.96 + 0.06 * pores;
    col *= 0.93 + 0.12 * vnoise(q * vec2(0.05, 0.015));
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

    // ---- 木の陰影（光の計算はリニア空間で行い、最後にガンマを戻す）
    vec4 nt = texture2D(uNormalTex, uv);
    vec3 n = normalize(nt.xyz * 2.0 - 1.0);
    // 透かしの側面に当たったときは、高さの勾配から滑らかな横向きの法線を作る（画素の筋を出さない）
    vec2 o = vec2(0.30) / uPanel;
    vec2 g = vec2(heightAt(uv + vec2(o.x, 0.0)) - heightAt(uv - vec2(o.x, 0.0)),
                  heightAt(uv + vec2(0.0, o.y)) - heightAt(uv - vec2(0.0, o.y))) * uDepth / 0.60;
    float steep = smoothstep(2.0, 5.0, length(g));
    vec3 wallN = normalize(vec3(-normalize(g + 1e-5), 0.35));
    n = normalize(mix(n, wallN, steep));
    vec3 L = normalize(uLight);
    vec3 V = normalize(uEye - hitW);

    // 自己影：光の方向へ高さマップをたどる。遠い遮りほど影がぼける
    vec2 dUVL = (L.xy / L.z) * uDepth / uPanel;
    float occ = 0.0;
    const int SSTEPS = 14;
    float jit = hash12(gl_FragCoord.xy);
    for (int j = 1; j <= SSTEPS; j++) {
        float t = (float(j) - jit) / float(SSTEPS) * layer;
        float rayDepth = layer - t;
        float s = 1.0 - heightAt(uv + dUVL * t);
        occ = max(occ, clamp((rayDepth - s) / (0.008 + 0.18 * t), 0.0, 1.0));
    }
    float lit = 1.0 - occ * 0.88;

    float cav = hs.g * 2.0 - 1.0;   // + = 細かなくぼみ
    float big = nt.a * 2.0 - 1.0;   // + = 周りより低い所
    float ao = (1.0 - smoothstep(0.0, 0.75, cav) * 0.70) * (1.0 - smoothstep(0.0, 0.8, big) * 0.50);
    float edge = smoothstep(0.0, -0.6, cav);

    // 横框だけ木目を横向きに（枠の幅はデザイン側と同じ 5.5）
    vec2 eg = 0.5 * uPanel - abs(hitW.xy);
    float horiz = step(min(eg.x, eg.y), 5.5) * step(eg.y, eg.x);
    vec3 albedo = wood(hitW, horiz);
    // 奥まった所は手垢と埃でやや濃く赤み、角は擦れて明るい
    albedo *= mix(vec3(1.0), vec3(0.70, 0.58, 0.48), smoothstep(0.05, 0.8, cav) * 0.8);
    albedo = mix(albedo, min(albedo * 1.14 + 0.03, vec3(1.0)), edge * 0.6);
    albedo *= mix(1.0, 0.55, layer);
    vec3 alb = pow(albedo, vec3(2.2));

    float ndl = dot(n, L);
    float key = clamp((ndl + 0.08) / 1.08, 0.0, 1.0);
    key *= key;
    vec3 lightCol = vec3(1.0, 0.88, 0.70) * 1.35;
    vec3 fillCol = vec3(0.80, 0.80, 0.82) * 0.15;
    vec3 lin = alb * (lightCol * key * lit * (0.45 + 0.55 * ao) + fillCol * (0.45 + 0.55 * n.z) * ao);
    // 薄く油の染みた艶（ごく控えめ、広い）
    vec3 H = normalize(L + V);
    lin += lightCol * pow(max(dot(n, H), 0.0), 14.0) * 0.025 * lit * ao;
    // 側面（鋸で挽いた面）
    lin *= mix(1.0, 0.60, steep);
    vec3 col = pow(lin, vec3(1.0 / 2.2));

    // 透かし（穴）は高さ 0 なので、底まで届いた視線だけが奥の背景を見る
    float woodMask = max(1.0 - smoothstep(0.95, 0.995, layer), smoothstep(0.3, 0.7, cover) * step(layer, 0.95));
    vec3 outCol = mix(bg, col, woodMask);
    // 周辺をわずかに暗く
    vec2 c = vNdc;
    outCol *= 1.0 - 0.30 * smoothstep(0.4, 1.4, length(c * vec2(1.0, 0.8)));
    // 写真らしさ：ごく弱い粒状感
    outCol += (hash12(gl_FragCoord.xy + 17.0) - 0.5) * 0.012;
    gl_FragColor = vec4(outCol, 1.0);
}
"""
}
