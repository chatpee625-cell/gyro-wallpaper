package com.example.gyrowallpaper.ranma

/**
 * 欄間のシェーダー。木彫り写真（色・深度・透かしマスク）を画面全体の四角形 1 枚に貼り、
 * 視差遮蔽マッピング（POM）で彫りの奥行きを出す。
 *
 * 奥行きの並び（手前 → 奥）:
 *   z = 0                    立体の額縁の前面（画面）
 *   z = -recess              彫刻のいちばん手前
 *   z = -recess - uDepth     彫刻のいちばん奥（深度 0 = 透かし穴）
 *   さらに uBgDepth 奥       暗い木の格子パネル（透かし穴から見える）
 * 座標の単位は「画面幅 = 100」。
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
uniform sampler2D uColorTex;
uniform sampler2D uDepthTex;   // R = 深度上位 8bit, G = 下位 8bit, B = くぼみ(AO)
uniform sampler2D uMaskTex;    // 透かし穴 0, 彫刻 1
uniform vec2 uTexel;           // 1 / テクスチャの大きさ
uniform vec2 uPanel;           // 画面の大きさ（幅 100）
uniform vec2 uImgHalf;         // 写真を置く大きさの半分
uniform vec3 uEye;
uniform vec3 uLight;
uniform vec3 uFrame;           // 額縁の幅, 面取りの幅, 彫刻の沈み込み
uniform float uDepth;          // 彫りの深さ
uniform float uBgDepth;        // 彫刻の奥から格子パネルまで
uniform float uRelight;        // 傾きに連動する光の効き（0 = 写真のまま）
uniform vec4 uGrade;           // 彩度, 明るさ, 古色（暖かみ）, コントラスト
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

// 写真の上が t = 0（Android の GLUtils も WebGL も画像の 1 行目が t = 0）
vec2 toUv(vec2 w) { return vec2(w.x / (2.0 * uImgHalf.x) + 0.5, 0.5 - w.y / (2.0 * uImgHalf.y)); }
float inImage(vec2 uv) { return step(0.0, uv.x) * step(uv.x, 1.0) * step(0.0, uv.y) * step(uv.y, 1.0); }
float depthAt(vec2 uv) {
    vec3 t = texture2D(uDepthTex, uv).rgb;
    return (t.r * 65280.0 + t.g * 255.0) / 65535.0 * inImage(uv);
}
float maskAt(vec2 uv) { return texture2D(uMaskTex, uv).r * inImage(uv); }

// 檜・古木調への色補正
vec3 grade(vec3 c) {
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    c = mix(vec3(l), c, uGrade.x);
    c = (c - 0.45) * uGrade.w + 0.45;
    c *= uGrade.y;
    c *= vec3(1.0 + uGrade.z, 1.0 + uGrade.z * 0.15, 1.0 - uGrade.z * 1.6);
    return max(c, 0.0);
}

// 木目（額縁・格子用）。q.x が木目に直交する向き
vec3 woodGrain(vec2 q, vec3 light, vec3 dark) {
    float warp = vnoise(vec2(q.x * 0.35, q.y * 0.03)) * 3.0 + vnoise(vec2(q.x * 1.3, q.y * 0.12)) * 0.6;
    float ring = fract(q.x * 0.9 + warp);
    float late = smoothstep(0.6, 0.95, ring) * (1.0 - smoothstep(0.95, 1.0, ring));
    vec3 c = mix(light, dark, late * 0.55);
    c *= 0.93 + 0.10 * vnoise(vec2(q.x * 7.0, q.y * 0.5));
    return c;
}

// 立体の額縁。o = 開口部から外へ測った距離
vec3 frameShade(vec2 P, float o, vec3 L, vec3 V) {
    vec2 open = 0.5 * uPanel - uFrame.x;
    vec2 q = abs(P) - open;
    bool horiz = q.y > q.x;
    vec2 inward = horiz ? vec2(0.0, -sign(P.y)) : vec2(-sign(P.x), 0.0);
    float bw = uFrame.y;
    vec3 n;
    if (o < bw) {
        // 面取り：開口部へ向かって斜めに落ち込む
        n = normalize(vec3(inward * (uFrame.z / bw), 1.0));
    } else {
        // 平らな面に丸い玉縁と細い溝
        float t = (o - bw) / max(uFrame.x - bw, 0.01);
        float slope = 0.0;
        float b = (t - 0.22) / 0.14;
        if (abs(b) < 1.0) slope = -b * 1.6;
        float g = (t - 0.55) / 0.05;
        if (abs(g) < 1.0) slope += g * 1.2;
        n = normalize(vec3(inward * slope, 1.0));
    }
    vec2 gq = horiz ? vec2(P.y * 3.0, P.x) : vec2(P.x * 3.0, P.y);
    vec3 alb = grade(woodGrain(gq, vec3(0.80, 0.62, 0.42), vec3(0.62, 0.44, 0.27))) * 0.92;
    float diff = max(dot(n, L), 0.0);
    vec3 H = normalize(L + V);
    float spec = pow(max(dot(n, H), 0.0), 24.0) * 0.08;
    vec3 c = alb * (0.32 + 0.78 * diff) + vec3(1.0, 0.86, 0.66) * spec;
    // 留め（四隅の斜めの継ぎ目）と外周
    float miter = abs(q.x - q.y);
    c *= 1.0 - 0.45 * (1.0 - smoothstep(0.06, 0.22, miter)) * step(0.0, min(q.x, q.y) + uFrame.x);
    float outer = uFrame.x - o;
    c *= 0.65 + 0.35 * smoothstep(0.0, 0.5, outer);
    return c;
}

// 透かし穴の奥：暗い木の格子パネル
vec3 lattice(vec2 p, vec3 L) {
    vec2 cell = vec2(8.0, 11.0);
    vec2 g = abs(fract(p / cell + 0.5) - 0.5) * cell;
    float bx = 1.0 - smoothstep(0.55, 0.85, g.x);
    float by = 1.0 - smoothstep(0.55, 0.85, g.y);
    float bar = max(bx, by);
    // 桟の丸み（光の当たり方）
    float roundX = clamp(g.x / 0.85, 0.0, 1.0);
    float roundY = clamp(g.y / 0.85, 0.0, 1.0);
    float lit = bx > by ? (1.0 - roundX * roundX) : (1.0 - roundY * roundY);
    vec2 gq = bx > by ? vec2(p.x * 3.0, p.y) : vec2(p.y * 3.0, p.x);
    vec3 wood = woodGrain(gq, vec3(0.34, 0.24, 0.15), vec3(0.24, 0.16, 0.10));
    vec3 gap = vec3(0.035, 0.026, 0.018) * (0.8 + 0.4 * vnoise(p * 0.15));
    vec3 c = mix(gap, wood * (0.45 + 0.55 * lit) * (0.5 + 0.5 * max(L.z, 0.0)), bar);
    return c;
}

void main() {
    vec2 P = vNdc * 0.5 * uPanel;
    vec3 r = normalize(vec3(P, 0.0) - uEye);
    vec2 slope = r.xy / -r.z;
    vec3 L = normalize(uLight);
    vec3 V = -r;
    vec2 open = 0.5 * uPanel - uFrame.x;

    // ---- 額縁
    float o = max(abs(P.x) - open.x, abs(P.y) - open.y);
    if (o > 0.0) {
        gl_FragColor = vec4(frameShade(P, o, L, V), 1.0);
        return;
    }
    // 斜めから覗くと、彫刻の手前で面取りの内側に当たる
    vec2 Pc = P + slope * uFrame.z;
    float oc = max(abs(Pc.x) - open.x, abs(Pc.y) - open.y);
    if (oc > 0.0) {
        vec3 c = frameShade(Pc, min(oc, uFrame.y * 0.5), L, V) * 0.80;
        gl_FragColor = vec4(c, 1.0);
        return;
    }

    // ---- 視差遮蔽：彫刻の表面に当たるまで奥へ（24 段＋線形補間＋二分探索）
    vec2 uvTop = toUv(Pc);
    vec2 dW = slope * uDepth;
    vec2 dUV = vec2(dW.x / (2.0 * uImgHalf.x), -dW.y / (2.0 * uImgHalf.y));
    const int STEPS = 24;
    float stepL = 1.0 / float(STEPS);
    float layer = 0.0;
    float prevLayer = 0.0;
    float surf = 1.0 - depthAt(uvTop);
    float prevSurf = surf;
    for (int i = 0; i < STEPS; i++) {
        if (layer >= surf) break;
        prevLayer = layer;
        prevSurf = surf;
        layer += stepL;
        surf = 1.0 - depthAt(uvTop + dUV * layer);
    }
    float after = surf - layer;
    float before = prevSurf - prevLayer;
    float wgt = clamp(after / (after - before + 1e-5), 0.0, 1.0);
    float lo = prevLayer;
    float hi = mix(layer, prevLayer, wgt);
    if (hi < lo + 1e-4) hi = layer;
    for (int k = 0; k < 3; k++) {
        float mid = 0.5 * (lo + hi);
        if (mid >= 1.0 - depthAt(uvTop + dUV * mid)) hi = mid; else lo = mid;
    }
    layer = hi;
    vec2 uv = uvTop + dUV * layer;

    // ---- 透かし穴の奥の格子
    vec2 Pb = Pc + slope * (uDepth + uBgDepth);
    vec3 bg = lattice(Pb, L);
    // 彫刻が格子に落とす影
    vec2 Ps = Pb + (L.xy / max(L.z, 0.2)) * (uBgDepth + uDepth * 0.4);
    bg *= 1.0 - 0.75 * maskAt(toUv(Ps));
    bg *= 0.70;
    float hole = max(1.0 - maskAt(uv), smoothstep(0.92, 0.975, layer));

    // ---- 木彫りの陰影
    vec3 base = grade(texture2D(uColorTex, uv).rgb);

    // 深度から Sobel で法線
    vec2 tx = uTexel * 3.0;   // 広めにとって面をなめらかに
    float tl = depthAt(uv + vec2(-tx.x, -tx.y));
    float tc = depthAt(uv + vec2(0.0, -tx.y));
    float tr = depthAt(uv + vec2(tx.x, -tx.y));
    float ml = depthAt(uv + vec2(-tx.x, 0.0));
    float mr = depthAt(uv + vec2(tx.x, 0.0));
    float bl = depthAt(uv + vec2(-tx.x, tx.y));
    float bc = depthAt(uv + vec2(0.0, tx.y));
    float br = depthAt(uv + vec2(tx.x, tx.y));
    float gx = (tr + 2.0 * mr + br) - (tl + 2.0 * ml + bl);
    float gy = (bl + 2.0 * bc + br) - (tl + 2.0 * tc + tr);   // 下向き（画像の行方向）
    vec2 texW = 2.0 * uImgHalf * tx;
    float dzdx = gx / 8.0 * uDepth / texW.x;
    float dzdy = -gy / 8.0 * uDepth / texW.y;
    vec3 n = normalize(vec3(-dzdx, -dzdy, 1.0));
    // 透かしの側面（急な壁）。写真の縁の色が引き伸ばされるので、陰の中として暗く沈める
    float steep = smoothstep(2.5, 6.0, length(vec2(dzdx, dzdy)));

    // 写真に写り込んだ光（正面やや上から）を、傾きに合わせて動く光に置き換える
    vec3 L0 = normalize(vec3(-0.10, 0.35, 0.93));
    float d1 = max(dot(n, L), 0.0);
    float d0 = max(dot(n, L0), 0.0);
    float shade = clamp((0.45 + 0.55 * d1) / (0.45 + 0.55 * d0), 0.65, 1.45);
    vec3 col = base * mix(1.0, shade, uRelight);

    // 傾きで動く自己影
    vec2 lW = (L.xy / max(L.z, 0.2)) * uDepth;
    vec2 dUVL = vec2(lW.x / (2.0 * uImgHalf.x), -lW.y / (2.0 * uImgHalf.y));
    float occ = 0.0;
    float jit = 0.25 + 0.5 * hash12(gl_FragCoord.xy);
    for (int j = 1; j <= 10; j++) {
        float t = (float(j) - jit) / 10.0 * layer;
        float s = 1.0 - depthAt(uv + dUVL * t);
        occ = max(occ, clamp(((layer - t) - s) / (0.015 + 0.40 * t), 0.0, 1.0));
    }
    col *= 1.0 - occ * 0.45 * uRelight;
    col *= mix(1.0, 0.5, steep);

    // 溝の陰（AO）と奥ほど暗く
    float cav = texture2D(uDepthTex, uv).b * 2.0 - 1.0;
    col *= 1.0 - smoothstep(0.0, 0.6, cav) * 0.45;
    col *= mix(1.0, 0.72, layer);

    // 鈍い木肌の艶
    vec3 H = normalize(L + V);
    col += vec3(1.0, 0.85, 0.62) * pow(max(dot(n, H), 0.0), 20.0) * 0.07 * (1.0 - occ);

    // 額縁から彫刻への落ち影
    float hz = uFrame.z + layer * uDepth;
    vec2 Ph = Pc + slope * layer * uDepth;
    vec2 Pf = Ph + (L.xy / max(L.z, 0.2)) * hz;
    float of = max(abs(Pf.x) - open.x, abs(Pf.y) - open.y);
    float fshadow = smoothstep(-1.2, 1.0, of);
    vec3 outCol = mix(col, bg, hole);
    outCol *= 1.0 - 0.22 * fshadow;
    // 額縁際の暗がり
    float edge = -max(abs(Pc.x) - open.x, abs(Pc.y) - open.y);
    outCol *= 0.92 + 0.08 * smoothstep(0.0, 2.5, edge);
    gl_FragColor = vec4(outCol, 1.0);
}
"""
}
