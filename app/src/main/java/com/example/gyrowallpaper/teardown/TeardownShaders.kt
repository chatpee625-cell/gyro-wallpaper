package com.example.gyrowallpaper.teardown

/**
 * 「Pixel 7 Pro Teardown」のシェーダー。分解図の写真（色・深度）を画面全体の四角形 1 枚に貼り、
 * 視差遮蔽マッピング（POM）で、カバーガラスのすぐ裏に部品が沈んで並んでいるように見せる。
 *
 * 奥行きの並び（手前 → 奥）:
 *   z = 0                    カバーガラスとダークアルミの内枠の上面（画面）
 *   z = -gap                 部品のいちばん手前（深度 1）
 *   z = -gap - uDepth        いちばん奥の溝（深度 0）
 * 部品はガラスより手前には出ない。座標の単位は「画面幅 = 100」。
 */
internal object TeardownShaders {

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
uniform vec2 uTexel;           // 1 / テクスチャの大きさ
uniform vec2 uPanel;           // 画面の大きさ（幅 100）
uniform vec2 uImgHalf;         // 写真を置く大きさの半分
uniform vec3 uEye;
uniform vec3 uLightPos;        // 点光源（ガラス面の上、傾きに合わせて動く）
uniform vec3 uLightCol;        // ニュートラル〜やや寒色の白
uniform vec4 uFrame;           // 枠の幅, 面取りの幅, 開口部の角の丸み, ガラスから部品の最前面まで
uniform float uDepth;          // 部品の高低差
uniform float uRelight;        // 傾きに連動する光の効き（0 = 写真のまま）
uniform vec4 uGlass;           // 映り込みの帯の位置, 帯の幅, 強さ, 2 本目の帯までの距離
uniform vec4 uGrade;           // 彩度, 露出（全体の明るさ）, 寒色寄り, コントラスト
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
vec2 toDuv(vec2 dw) { return vec2(dw.x / (2.0 * uImgHalf.x), -dw.y / (2.0 * uImgHalf.y)); }
float depthAt(vec2 uv) {
    vec3 t = texture2D(uDepthTex, uv).rgb;
    return (t.r * 65280.0 + t.g * 255.0) / 65535.0;
}

// 枠の開口部（角の丸い長方形）までの符号付き距離。外（枠の側）が正
float sdOpen(vec2 p) {
    vec2 q = abs(p) - (0.5 * uPanel - uFrame.x - uFrame.z);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - uFrame.z;
}
// 開口部から枠へ向かう向き
vec2 outwardDir(vec2 p) {
    vec2 q = abs(p) - (0.5 * uPanel - uFrame.x - uFrame.z);
    vec2 g = (q.x > 0.0 && q.y > 0.0) ? normalize(q) : (q.x > q.y ? vec2(1.0, 0.0) : vec2(0.0, 1.0));
    return g * vec2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
}

vec3 grade(vec3 c) {
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    c = mix(vec3(l), c, uGrade.x);
    c = (c - 0.42) * uGrade.w + 0.42;
    c *= vec3(1.0 - uGrade.z, 1.0, 1.0 + uGrade.z);
    return max(c, 0.0);
}

// 点光源の向きと、ゆるやかな距離減衰（真下で 1）
vec3 lightDir(vec3 S) { return normalize(uLightPos - S); }
float lightAtt(vec3 S) {
    vec3 d = uLightPos - S;
    float h2 = uLightPos.z * uLightPos.z;
    return (h2 * 3.5) / (dot(d, d) + h2 * 2.5);
}

// ダークアルミの内枠（ヘアライン仕上げ、内側に鋭い 45° の面取り）。o = 開口部から外へ測った距離
vec3 frameShade(vec2 P, float o, vec3 V) {
    vec2 ow = outwardDir(P);
    float bw = uFrame.y;
    vec3 S = vec3(P, 0.0);
    vec3 L = lightDir(S);
    vec3 H = normalize(L + V);
    float att = lightAtt(S);
    float along = abs(ow.x) > abs(ow.y) ? P.y : P.x;
    float hair = vnoise(vec2(o * 30.0, along * 0.25)) * 0.6 + vnoise(vec2(o * 80.0, along * 0.7)) * 0.4;
    vec3 n = o < bw ? normalize(vec3(-ow, 1.0)) : vec3(0.0, 0.0, 1.0);
    n = normalize(n + vec3(ow * (hair - 0.5) * 0.08, 0.0));
    vec3 alb = vec3(0.070, 0.075, 0.085) * (0.85 + 0.30 * hair);
    float nh = max(dot(n, H), 0.0);
    vec3 c = alb * (0.40 + 0.90 * max(dot(n, L), 0.0) * att);
    c += uLightCol * (pow(nh, 80.0) * 0.50 + pow(nh, 10.0) * 0.05) * att;
    // 面取りの稜線（ダイヤカットの細い光）
    float ridge = exp(-pow((o - bw) / 0.09, 2.0)) + 0.7 * exp(-pow(o / 0.07, 2.0));
    float rh = pow(max(dot(normalize(vec3(-ow * 0.45, 1.0)), H), 0.0), 16.0);
    c += uLightCol * ridge * (0.08 + 0.55 * rh) * att;
    // 画面の端に向かってわずかに暗く
    c *= 0.82 + 0.18 * smoothstep(uFrame.x, uFrame.x * 0.5, o);
    return c;
}

// 斜めから覗いたときに見える枠の内壁。zf = 壁の上端 0 〜 部品の高さ 1
vec3 wallShade(vec2 P, float zf, vec3 V) {
    vec2 ow = outwardDir(P);
    vec3 n = vec3(-ow, 0.0);
    vec3 S = vec3(P, -zf * uFrame.w);
    vec3 L = lightDir(S);
    vec3 H = normalize(L + V);
    vec3 alb = vec3(0.060, 0.064, 0.072);
    vec3 c = alb * (0.30 + 0.90 * max(dot(n, L), 0.0)) * mix(1.0, 0.45, zf);
    c += uLightCol * pow(max(dot(n, H), 0.0), 40.0) * 0.12 * (1.0 - zf * 0.6);
    return c;
}

// ガラスの裏の部品
vec3 boardShade(vec2 P, vec2 slope, vec3 V) {
    float gap = uFrame.w;
    vec2 Pc = P + slope * gap;

    // ---- 視差遮蔽：部品の表面に当たるまで奥へ（32 段＋線形補間＋二分探索）
    vec2 uvTop = toUv(Pc);
    vec2 dUV = toDuv(slope * uDepth);
    const int STEPS = 32;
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
    float hz = gap + layer * uDepth;          // ガラス面からの深さ
    vec2 Ph = P + slope * hz;
    vec3 S = vec3(Ph, -hz);

    vec3 raw = texture2D(uColorTex, uv).rgb;
    vec3 base = grade(raw);

    // ---- 深度から Sobel（2px 間隔）で法線
    vec2 tx = uTexel * 2.0;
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
    float slopeLen = length(vec2(dzdx, dzdy));
    float edgeness = smoothstep(0.35, 2.2, slopeLen);
    // 部品の側面（急な壁）。斜めから覗くと写真の縁の色が引き伸ばされるので、陰の中として暗く沈める
    float steep = smoothstep(2.5, 6.0, slopeLen);

    // ---- 写真に写り込んだ正面の光を、傾きで動く点光源に置き換える
    vec3 L = lightDir(S);
    float att = lightAtt(S);
    vec3 L0 = normalize(vec3(0.0, 0.25, 0.97));
    float d1 = max(dot(n, L), 0.0) * att;
    float d0 = max(dot(n, L0), 0.0);
    float shade = clamp((0.50 + 0.50 * d1) / (0.50 + 0.50 * d0), 0.68, 1.32);
    vec3 c = base * mix(1.0, shade, uRelight);

    // 傾きで動く部品の影
    vec2 dUVL = toDuv((L.xy / max(L.z, 0.25)) * uDepth);
    float occ = 0.0;
    float jit = 0.25 + 0.5 * hash12(gl_FragCoord.xy);
    for (int j = 1; j <= 8; j++) {
        float t = (float(j) - jit) / 8.0 * layer;
        float s = 1.0 - depthAt(uv + dUVL * t);
        occ = max(occ, clamp(((layer - t) - s) / (0.02 + 0.45 * t), 0.0, 1.0));
    }
    c *= 1.0 - occ * 0.40 * uRelight;

    // 溝の深さに応じた陰（AO）と、奥ほど暗く
    float cav = texture2D(uDepthTex, uv).b * 2.0 - 1.0;
    c *= 1.0 - smoothstep(0.0, 0.6, cav) * 0.50;
    c *= mix(1.0, 0.62, layer);

    // ---- 擬似メタリック：銅・金（コイル、フレックス）、明るい金属（ブラケット、ネジ、レンズ枠、シールド）、
    //      暗い青みのガラス（レンズ、SoC）は艶を足し、黒い基板・バッテリーはマットのまま
    float l = dot(raw, vec3(0.299, 0.587, 0.114));
    float mx = max(raw.r, max(raw.g, raw.b));
    float mn = min(raw.r, min(raw.g, raw.b));
    float sat = (mx - mn) / (mx + 1e-3);
    float copper = smoothstep(0.22, 0.42, sat) * smoothstep(0.05, 0.14, raw.r - raw.b) * smoothstep(0.12, 0.28, l);
    float metal = smoothstep(0.34, 0.68, l) * (1.0 - smoothstep(0.16, 0.30, sat));
    float glass = smoothstep(0.015, 0.06, raw.b - raw.r) * (1.0 - smoothstep(0.25, 0.45, l));
    float matte = 1.0 - smoothstep(0.07, 0.20, l);
    vec3 H = normalize(L + V);
    float nh = max(dot(n, H), 0.0);
    float lit = (1.0 - occ * 0.8) * att * (1.0 + 1.0 * edgeness);
    vec3 copperTint = mix(vec3(1.0, 0.64, 0.40), min(raw * 1.8, vec3(1.0)), 0.4);
    vec3 spec = copper * copperTint * (pow(nh, 36.0) * 0.55 + pow(nh, 6.0) * 0.07)
              + metal * uLightCol * (pow(nh, 64.0) * 0.32 + pow(nh, 8.0) * 0.04)
              + uLightCol * pow(nh, 28.0) * 0.025 * (1.0 - matte);
    c += spec * lit;
    c += glass * uLightCol * pow(nh, 90.0) * 0.45 * att * (1.0 - occ * 0.8);

    // ---- 内枠が部品に落とす深い影と、壁際の暗がり
    vec2 Pf = Ph + L.xy / max(L.z, 0.2) * hz;
    float pen = 0.25 + 0.10 * hz;
    c *= 1.0 - 0.62 * smoothstep(-pen, pen, sdOpen(Pf));
    c *= mix(1.0, 0.55, steep);
    float e = -sdOpen(Ph);
    c *= 0.60 + 0.40 * smoothstep(0.0, 2.0 + 0.5 * hz, e);
    // 枠の下にもぐり込んだ所はほとんど光が届かない
    c *= mix(1.0, 0.18, smoothstep(0.0, 2.5, -e));
    return c;
}

void main() {
    vec2 P = vNdc * 0.5 * uPanel;
    vec3 r = normalize(vec3(P, 0.0) - uEye);
    vec2 slope = r.xy / -r.z;
    vec3 V = -r;
    float gap = uFrame.w;

    vec3 col;
    float o = sdOpen(P);
    if (o > 0.0) {
        col = frameShade(P, o, V);
    } else {
        float oc = sdOpen(P + slope * gap);
        if (oc > 0.0) {
            // 部品に届く前に枠の内壁に当たる
            float zf = clamp(-o / max(oc - o, 1e-4), 0.0, 1.0);
            col = wallShade(P + slope * gap * zf, zf, V);
        } else {
            col = boardShade(P, slope, V);
        }
    }
    col *= uGrade.y;

    // ---- カバーガラス：傾きに合わせて斜めに流れる、ごく淡い映り込み（5〜8%）
    vec2 gd = normalize(vec2(0.55, 0.83));
    float u = dot(P, gd) / uPanel.x;
    float b1 = exp(-pow((u - uGlass.x) / uGlass.y, 2.0));
    float b2 = exp(-pow((u - uGlass.x - uGlass.w) / (uGlass.y * 0.28), 2.0)) * 0.55;
    float g = uGlass.z * (b1 + b2 + 0.12);
    col += (vec3(0.94, 0.97, 1.0) - col) * g;
    gl_FragColor = vec4(col, 1.0);
}
"""
}
