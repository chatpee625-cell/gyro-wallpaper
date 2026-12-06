package com.example.gyrowallpaper.koi

/**
 * GLSL ES 1.00。ワールド座標：画面幅 = 100、水面 z = 0、上が +z。
 */
internal object PondShaders {

    class Source(val vs: String, val fs: String)

    private const val NOISE = """
float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}
float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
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
"""

    private const val COMMON_FS = """
precision highp float;
uniform vec3 uEye;
uniform vec3 uLightDir;
uniform vec3 uWaterColor;
uniform float uFogDensity;
varying vec3 vWorld;
""" + NOISE + """
// 水中：距離に応じて赤から吸収され、水の色に霞む
vec3 underwater(vec3 col, vec3 P) {
    if (P.z >= 0.0) return col;
    vec3 d = uEye - P;
    float dist = -P.z * length(d) / max(d.z, 0.001);
    col *= exp(-dist * vec3(0.011, 0.0045, 0.0055));
    float f = 1.0 - exp(-dist * uFogDensity);
    return mix(col, uWaterColor, f);
}
vec3 sunColor() { return vec3(1.0, 0.96, 0.88); }
vec3 ambientUnder(vec3 n) { return mix(vec3(0.12, 0.15, 0.14), vec3(0.58, 0.66, 0.63), n.z * 0.5 + 0.5); }
vec3 ambientAbove(vec3 n) { return mix(vec3(0.20, 0.21, 0.18), vec3(0.60, 0.66, 0.72), n.z * 0.5 + 0.5); }
"""

    private const val ATTRS = """
attribute vec3 aPos;
attribute vec3 aNormal;
attribute vec2 aUv;
attribute vec2 aExtra;
"""

    /** 鯉の体のしなり（尾ほど大きく、頭から尾へ波が伝わる） */
    private const val KOI_BEND = """
uniform mat4 uModel;
uniform float uPhase;
uniform float uAmp;
uniform float uBend;
uniform float uFlapPhase;
uniform float uIsFin;
uniform float uKoiStretch;   // 体の向き（x）だけに伸ばす倍率。しなりは伸ばす前の形で計算するので動きは変わらない
float lateral(float x) {
    float t = clamp((0.5 - x) / 1.02, 0.0, 1.0);
    return uAmp * pow(t, 1.7) * sin(uPhase - t * 3.6) + uBend * t * t;
}
vec3 bendPos(vec3 p, out float ang) {
    p.z += uIsFin * sin(uFlapPhase + aExtra.y * 0.8) * aExtra.x * 0.035;
    float l0 = lateral(p.x);
    float l1 = lateral(p.x + 0.01);
    ang = atan(l1 - l0, 0.01);
    p.y += l0;
    p.x *= uKoiStretch;
    return p;
}
"""

    private const val KOI_VS = ATTRS + KOI_BEND + """
uniform mat4 uViewProj;
varying vec3 vWorld;
varying vec3 vNormal;
varying vec3 vTangent;
varying vec2 vUv;
varying vec2 vExtra;
void main() {
    float ang;
    vec3 p = bendPos(aPos, ang);
    vExtra = aExtra;
    float c = cos(ang);
    float s = sin(ang);
    vec3 n = aNormal;
    n.xy = vec2(c * n.x - s * n.y, s * n.x + c * n.y);
    n.x /= uKoiStretch;   // 伸ばした分の法線の補正（逆転置）
    vec4 w = uModel * vec4(p, 1.0);
    vWorld = w.xyz;
    vNormal = (uModel * vec4(n, 0.0)).xyz;
    vTangent = (uModel * vec4(c * uKoiStretch, s, 0.0, 0.0)).xyz;
    vUv = aUv;
    gl_Position = uViewProj * w;
}
"""

    private const val STATIC_VS = ATTRS + """
uniform mat4 uModel;
uniform mat4 uViewProj;
varying vec3 vWorld;
varying vec3 vNormal;
varying vec2 vUv;
varying vec2 vExtra;
void main() {
    vec4 w = uModel * vec4(aPos, 1.0);
    vWorld = w.xyz;
    vNormal = (uModel * vec4(aNormal, 0.0)).xyz;
    vUv = aUv;
    vExtra = aExtra;
    gl_Position = uViewProj * w;
}
"""

    private const val SHADOW_PROJECT = """
uniform vec3 uLightDir;
uniform float uFloorZ;
uniform vec4 uShadowRect;
vec4 shadowPosition(vec3 w) {
    vec3 L = normalize(uLightDir);
    vec3 q = w - L * ((w.z - uFloorZ) / L.z);
    vec2 ndc = (q.xy - uShadowRect.xy) / uShadowRect.zw * 2.0 - 1.0;
    return vec4(ndc, 0.0, 1.0);
}
"""

    private const val SHADOW_KOI_VS = ATTRS + KOI_BEND + SHADOW_PROJECT + """
void main() {
    float ang;
    vec3 p = bendPos(aPos, ang);
    gl_Position = shadowPosition((uModel * vec4(p, 1.0)).xyz);
}
"""

    private const val SHADOW_STATIC_VS = ATTRS + SHADOW_PROJECT + """
uniform mat4 uModel;
void main() {
    gl_Position = shadowPosition((uModel * vec4(aPos, 1.0)).xyz);
}
"""

    private const val SHADOW_FS = """
precision mediump float;
uniform float uShadowAlpha;
void main() { gl_FragColor = vec4(uShadowAlpha); }
"""

    /** 鯉の体：うろこ・模様・目・エラ蓋・鼻孔 */
    private const val KOI_BODY_FS = COMMON_FS + """
uniform float uVariety;
uniform vec2 uSeed;
uniform float uPatternBias;
varying vec3 vNormal;
varying vec3 vTangent;
varying vec2 vUv;
void main() {
    float s = vUv.x;
    float a = vUv.y;
    float aa = abs(a);
    vec3 N = normalize(vNormal);
    vec3 T = normalize(vTangent - N * dot(N, vTangent));
    vec3 B = cross(N, T);
    vec3 V = normalize(uEye - vWorld);
    vec3 L = normalize(uLightDir);
    vec2 mp = vec2(s * 0.80, a * 0.28);

    // うろこ（尾側に丸い縁が並ぶ）
    float relief = (1.0 - smoothstep(0.78, 0.82, s)) * smoothstep(0.0, 0.05, s);
    // 千鳥に並んだ円のうち「最も頭側」のものが見える＝丸い縁が尾側を向く
    vec2 sp = mp / 0.017;
    vec2 best = vec2(-99.0);
    vec2 bestRel = vec2(0.0);
    float bestD = 1.0;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            float row = floor(sp.y) + float(j);
            vec2 c = vec2(floor(sp.x + mod(row, 2.0) * 0.5) + float(i) - mod(row, 2.0) * 0.5 + 0.5, row + 0.5);
            vec2 rel = (sp - c) * vec2(1.0, 0.85);
            float d = length(rel);
            if (d < 0.78 && c.x > best.x) { best = c; bestRel = rel; bestD = d / 0.78; }
        }
    }
    float edge = smoothstep(0.80, 0.97, bestD) * relief * (0.6 + 0.4 * vnoise(sp * 0.7));
    vec2 tilt = bestRel * 0.22 * relief;

    vec3 albedo;
    float metal = 0.0;
    float specK = 0.32;
    float shin = 70.0;
    if (uVariety < 0.5) {
        // 紅白
        vec3 white = vec3(0.95, 0.94, 0.92);
        vec3 red = vec3(0.80, 0.11, 0.05);
        vec2 q = mp * 5.5 + uSeed;
        float n = fbm(q);
        float dorsal = 1.0 - smoothstep(0.36, 0.66, aa);
        float along = smoothstep(0.12, 0.2, s) * (1.0 - smoothstep(0.85, 0.87, s));
        float head = smoothstep(0.70, 0.76, s) * (1.0 - smoothstep(0.83, 0.86, s)) * (1.0 - smoothstep(0.12, 0.32, aa));
        float m = n + dorsal * 0.32 - 0.27 + head * 0.40 + uPatternBias;
        float r = smoothstep(0.495, 0.512, m) * along * smoothstep(0.0, 0.12, dorsal);
        albedo = mix(white, red, r);
        albedo *= 1.0 - edge * (0.015 + 0.06 * r);
        // 白地のわずかな透明感
        albedo += vec3(0.02, 0.0, 0.0) * (1.0 - r);
    } else {
        // 山吹黄金（金属光沢）
        albedo = vec3(0.62, 0.42, 0.10) * (1.0 - edge * 0.05);
        albedo = mix(albedo, vec3(0.70, 0.52, 0.16), smoothstep(0.80, 0.92, s) * 0.6);
        metal = 1.0;
        specK = 1.5;
        shin = 38.0;
        tilt *= 0.9;
    }
    // 腹側は淡く
    albedo = mix(albedo, albedo * 0.8 + 0.14, smoothstep(0.75, 1.0, aa) * (1.0 - metal));

    // エラ蓋の線
    float gx = 0.815 + 0.025 * (1.0 - abs(aa - 0.5) * 2.0);
    float gill = (1.0 - smoothstep(0.0, 0.007, abs(s - gx))) * smoothstep(0.15, 0.3, aa) * (1.0 - smoothstep(0.75, 0.9, aa));
    albedo *= 1.0 - gill * 0.2;

    // 目
    float de = length(vec2((s - 0.905) * 0.80, (aa - 0.40) * 0.27)) / 0.0145;
    float eye = 1.0 - smoothstep(0.9, 1.05, de);
    vec3 eyeCol = mix(vec3(0.015, 0.015, 0.02), vec3(0.55, 0.42, 0.18), smoothstep(0.5, 0.78, de));
    albedo = mix(albedo, eyeCol, eye);
    specK = mix(specK, 2.2, eye * (1.0 - metal));
    shin = mix(shin, 160.0, eye);
    float socket = smoothstep(0.95, 1.2, de) * (1.0 - smoothstep(1.2, 1.7, de));
    albedo *= 1.0 - socket * 0.12;

    // 鼻孔
    float dn = length(vec2((s - 0.962) * 0.8, (aa - 0.20) * 0.24)) / 0.0065;
    albedo *= mix(1.0, 0.5, 1.0 - smoothstep(0.7, 1.0, dn));

    vec3 Np = normalize(N + T * tilt.x + B * tilt.y);
    float ndl = dot(Np, L);
    vec3 col = albedo * (ambientUnder(Np) + sunColor() * max(ndl, 0.0) * 0.85 * (1.0 - metal * 0.6));
    vec3 H = normalize(L + V);
    float spc = pow(max(dot(Np, H), 0.0), shin);
    col += mix(vec3(1.0), vec3(1.0, 0.80, 0.40), metal) * spc * specK;
    vec3 R = reflect(-V, Np);
    col += metal * vec3(0.95, 0.68, 0.25) * smoothstep(-0.2, 1.0, R.z) * 0.38;
    float fr = pow(1.0 - max(dot(Np, V), 0.0), 4.0);
    col += vec3(0.30, 0.38, 0.38) * fr * 0.3;
    col = underwater(col, vWorld);
    gl_FragColor = vec4(col, 1.0);
}
"""

    /** ひれ：半透明の膜とすじ */
    private const val FIN_FS = COMMON_FS + """
uniform vec3 uFinColor;
uniform float uFinAlpha;
varying vec3 vNormal;
varying vec3 vTangent;
varying vec2 vUv;
varying vec2 vExtra;
void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uEye - vWorld);
    if (dot(N, V) < 0.0) N = -N;
    vec3 L = normalize(uLightDir);
    float r = vUv.x;
    float rays = 0.90 + 0.10 * cos(vUv.y * 6.2831 * 13.0 + vnoise(vUv * vec2(3.0, 40.0)) * 2.0);
    float edgeFade = 1.0 - smoothstep(0.84, 1.0, r);
    float alpha = uFinAlpha * mix(0.85, 0.35, r) * edgeFade * (0.85 + 0.15 * rays);
    if (vExtra.y > 1.5) alpha *= 0.45;
    vec3 albedo = uFinColor * rays;
    float ndl = dot(N, L);
    vec3 col = albedo * (ambientUnder(N) * 1.2 + 0.15 + sunColor() * (max(ndl, 0.0) * 0.7 + max(-ndl, 0.0) * 0.6));
    col += pow(max(dot(N, normalize(L + V)), 0.0), 40.0) * 0.22;
    col = underwater(col, vWorld);
    gl_FragColor = vec4(col * alpha, alpha);
}
"""

    /** 蓮の葉：葉脈・ろう質の光沢・水玉 */
    private const val LEAF_FS = COMMON_FS + """
uniform float uLeafSeed;
uniform float uCup;
varying vec3 vNormal;
varying vec2 vUv;
varying vec2 vExtra;
void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uEye - vWorld);
    bool back = dot(N, V) < 0.0;
    if (back) N = -N;
    vec3 L = normalize(uLightDir);
    float r = vUv.x;
    vec2 xy = vExtra;
    vec2 bump = vec2(fbm(xy * 4.0 + uLeafSeed), fbm(xy * 4.0 + uLeafSeed + 7.3)) - 0.5;
    N = normalize(N + vec3(bump * 0.35, 0.0));

    float cnt = 21.0;
    float k = fract(vUv.y * cnt + 0.5) - 0.5;
    float arc = abs(k) / cnt * 6.2831 * r;
    float vein = (1.0 - smoothstep(0.002, 0.0065, arc)) * smoothstep(0.05, 0.12, r);
    float n2 = fbm(xy * 9.0 + uLeafSeed);
    float sec = 1.0 - smoothstep(0.0, 0.035, abs(n2 - 0.5));

    vec3 base = mix(vec3(0.16, 0.27, 0.15), vec3(0.27, 0.37, 0.21), fbm(xy * 3.0 + uLeafSeed * 2.0));
    base = mix(base, vec3(0.55, 0.60, 0.33), 1.0 - smoothstep(0.03, 0.09, r));
    base = mix(base, base * vec3(1.18, 1.06, 0.68), smoothstep(0.86, 1.0, r) * 0.55);
    base *= 1.0 + vein * 0.18 + sec * 0.05;
    base *= 0.92 + 0.16 * smoothstep(0.0, 0.5, r) * (1.0 - smoothstep(0.7, 1.0, r));
    if (back) base = vec3(0.50, 0.47, 0.30) * (1.0 + vein * 0.35);

    float ndl = dot(N, L);
    vec3 amb = ambientAbove(N);
    vec3 col = base * (amb * 0.7 + sunColor() * max(ndl, 0.0) * 0.9);
    float fr = pow(1.0 - max(dot(N, V), 0.0), 2.0);
    col += vec3(0.62, 0.70, 0.72) * fr * 0.35;
    col += pow(max(dot(N, normalize(L + V)), 0.0), 12.0) * 0.04;

    if (!back) {
        for (int i = 0; i < 6; i++) {
            float fi = float(i);
            vec2 h = hash22(vec2(uLeafSeed * 13.1 + fi * 7.7, fi * 3.3 + 1.0));
            float spread = mix(0.55, 0.20, uCup);
            float ang = h.x * 6.2831;
            float rad = sqrt(h.y) * spread;
            vec2 c = vec2(cos(ang), sin(ang)) * rad;
            float rr = mix(0.022, 0.055, hash12(vec2(fi, uLeafSeed))) * (i == 0 ? 1.7 : 1.0);
            vec2 dv = (xy - c) / rr;
            float dd = length(dv);
            if (dd < 1.0) {
                vec3 dn = normalize(vec3(dv * 0.95, sqrt(max(1.0 - dd * dd, 0.0))));
                vec3 dc = base * (1.30 - 0.75 * smoothstep(0.55, 1.0, dd));
                dc = dc * (amb * 0.6 + sunColor() * 0.5);
                dc += vec3(1.0) * pow(max(dot(dn, normalize(L + V)), 0.0), 140.0) * 1.5;
                dc += vec3(0.9, 1.0, 0.85) * (1.0 - smoothstep(0.0, 0.35, length(dv + normalize(L.xy + 0.0001) * 0.45))) * 0.3;
                col = mix(col, dc, 1.0 - smoothstep(0.9, 1.0, dd));
            }
        }
    }
    col = underwater(col, vWorld);
    gl_FragColor = vec4(col, 1.0);
}
"""

    /** 蓮の花びら：根元のクリーム色から先端の桃色へ、細い筋、透過光 */
    private const val PETAL_FS = COMMON_FS + """
uniform float uPetalSeed;
varying vec3 vNormal;
varying vec2 vUv;
varying vec2 vExtra;
void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uEye - vWorld);
    if (dot(N, V) < 0.0) N = -N;
    vec3 L = normalize(uLightDir);
    float u = vUv.x;
    float v = vUv.y;
    float pink = smoothstep(0.25, 1.0, u * 0.85 + abs(v) * 0.35);
    vec3 albedo = mix(vec3(0.98, 0.95, 0.88), vec3(0.95, 0.55, 0.70), pink);
    albedo = mix(albedo, vec3(0.85, 0.28, 0.50), smoothstep(0.80, 1.0, u) * 0.65);
    albedo = mix(vec3(0.95, 0.92, 0.68), albedo, smoothstep(0.0, 0.18, u));
    albedo *= 0.94 + 0.06 * cos(v * 46.0 + sin(u * 3.0 + uPetalSeed) * 2.0);
    float ndl = dot(N, L);
    vec3 col = albedo * (ambientAbove(N) * 0.95 + 0.08 + sunColor() * max(ndl, 0.0) * 0.8);
    col += albedo * vec3(1.0, 0.62, 0.72) * max(-ndl, 0.0) * 0.45;
    col += pow(max(dot(N, normalize(L + V)), 0.0), 24.0) * 0.07;
    gl_FragColor = vec4(col, 1.0);
}
"""

    /** 花托とおしべ */
    private const val POD_FS = COMMON_FS + """
uniform float uPart;
varying vec3 vNormal;
varying vec2 vUv;
varying vec2 vExtra;
void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uEye - vWorld);
    if (dot(N, V) < 0.0) N = -N;
    vec3 L = normalize(uLightDir);
    vec3 amb = ambientAbove(N);
    float ndl = max(dot(N, L), 0.0);
    if (uPart < 0.5) {
        vec3 albedo = vec3(0.80, 0.82, 0.38);
        if (vUv.x > 1.5) {
            vec2 xy = vExtra;
            float holes = 1.0 - smoothstep(0.020, 0.028, length(xy));
            for (int i = 0; i < 8; i++) {
                float ang = float(i) * 0.785398 + 0.3;
                vec2 c = vec2(cos(ang), sin(ang)) * 0.125;
                holes = max(holes, 1.0 - smoothstep(0.019, 0.027, length(xy - c)));
            }
            albedo = mix(albedo, vec3(0.22, 0.30, 0.10), holes);
        } else {
            albedo = mix(vec3(0.55, 0.62, 0.25), albedo, vUv.x);
        }
        gl_FragColor = vec4(albedo * (amb * 0.7 + sunColor() * ndl * 0.8), 1.0);
    } else {
        float f = abs(fract(vUv.y * 110.0) - 0.5);
        float fil = 1.0 - smoothstep(0.12, 0.30, f);
        float tip = smoothstep(0.72, 0.9, vUv.x);
        float a = fil * (1.0 - smoothstep(0.95, 1.0, vUv.x));
        vec3 albedo = mix(vec3(0.98, 0.88, 0.50), vec3(1.0, 0.74, 0.18), tip);
        vec3 col = albedo * (amb * 0.8 + sunColor() * ndl * 0.7);
        gl_FragColor = vec4(col * a, a);
    }
}
"""

    private const val STEM_FS = COMMON_FS + """
varying vec3 vNormal;
varying vec2 vUv;
varying vec2 vExtra;
void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uEye - vWorld);
    if (dot(N, V) < 0.0) N = -N;
    vec3 L = normalize(uLightDir);
    float bumps = vnoise(vec2(vUv.x * 90.0, vUv.y * 14.0));
    vec3 albedo = vec3(0.30, 0.42, 0.17) * (0.85 + 0.25 * bumps);
    vec3 amb = vWorld.z < 0.0 ? ambientUnder(N) : ambientAbove(N);
    vec3 col = albedo * (amb + sunColor() * max(dot(N, L), 0.0) * 0.8);
    col = underwater(col, vWorld);
    float a = clamp(1.0 + vWorld.z / 26.0, 0.0, 1.0);
    gl_FragColor = vec4(col * a, a);
}
"""

    /** 池の底の模様（泥と小石）。動かないので起動時に一度だけテクスチャへ焼き込む */
    private const val FLOOR_BAKE_FS = """
precision highp float;
uniform vec4 uShadowRect;
uniform vec3 uLightDir;
varying vec2 vNdc;
""" + NOISE + """
void main() {
    vec2 world = uShadowRect.xy + (vNdc * 0.5 + 0.5) * uShadowRect.zw;
    vec2 p = world / 5.0;
    vec2 ip = floor(p);
    vec2 fp = fract(p);
    vec3 mud = vec3(0.15, 0.14, 0.10) * (0.65 + 0.7 * fbm(world * 0.10));
    mud = mix(mud, mud * vec3(0.75, 0.95, 0.6), smoothstep(0.5, 0.75, fbm(world * 0.03)) * 0.6);
    float density = smoothstep(0.30, 0.70, fbm(world * 0.03 + 3.0));
    vec3 col = mud;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            vec2 g = vec2(float(i), float(j));
            vec2 id = ip + g;
            vec2 o = hash22(id) * 0.6 + 0.2;
            vec2 rel = fp - g - o;
            float h = hash12(id * 1.7);
            float rad = (0.28 + 0.22 * hash12(id * 2.3)) * step(1.0 - density * 0.8, hash12(id * 5.1));
            vec2 e = rel / max(rad, 0.001) * vec2(1.0, 1.0 + 0.4 * h);
            float d = length(e);
            if (d < 1.0) {
                vec3 stone = mix(vec3(0.44, 0.41, 0.36), vec3(0.28, 0.27, 0.25), h);
                stone = mix(stone, vec3(0.47, 0.37, 0.27), step(0.75, hash12(id * 3.1)));
                vec3 sn = normalize(vec3(e * 0.9, sqrt(max(1.0 - d * d, 0.0)) + 0.2));
                float ndl = max(dot(sn, normalize(uLightDir)), 0.0);
                col = mix(stone * (0.32 + 0.38 * ndl), col, smoothstep(0.75, 1.0, d));
            }
        }
    }
    gl_FragColor = vec4(col, 1.0);
}
"""

    /** 池の底：焼き込んだ模様＋影＋水の霞 */
    private const val FLOOR_FS = COMMON_FS + """
uniform sampler2D uShadowMap;
uniform sampler2D uFloorTex;
uniform vec4 uShadowRect;
varying vec3 vNormal;
varying vec2 vUv;
varying vec2 vExtra;
void main() {
    vec2 suv = (vWorld.xy - uShadowRect.xy) / uShadowRect.zw;
    vec3 col = texture2D(uFloorTex, suv).rgb;
    float o = 0.006;
    float sh = texture2D(uShadowMap, suv).a * 0.4
             + texture2D(uShadowMap, suv + vec2(o, 0.0)).a * 0.15
             + texture2D(uShadowMap, suv - vec2(o, 0.0)).a * 0.15
             + texture2D(uShadowMap, suv + vec2(0.0, o)).a * 0.15
             + texture2D(uShadowMap, suv - vec2(0.0, o)).a * 0.15;
    col *= 1.0 - clamp(sh, 0.0, 1.0) * 0.72;
    col = underwater(col, vWorld);
    gl_FragColor = vec4(col, 1.0);
}
"""

    private const val SCREEN_VS = """
attribute vec3 aPos;
varying vec2 vNdc;
void main() {
    vNdc = aPos.xy;
    gl_Position = vec4(aPos.xy, 0.0, 1.0);
}
"""

    /** 水面：ごく淡い空と木々の映り込み（無限遠なので傾けると大きく滑る）。uMode=1 で周辺減光 */
    private const val WATER_FS = """
precision highp float;
uniform vec2 uTilt;
uniform float uAspect;
uniform float uTime;
uniform float uMode;
varying vec2 vNdc;
""" + NOISE + """
void main() {
    vec2 uv = vNdc * 0.5 + 0.5;
    if (uMode > 0.5) {
        vec2 c = uv - 0.5;
        float v = smoothstep(0.30, 0.85, length(c * vec2(1.0, 1.15))) * 0.38;
        gl_FragColor = vec4(0.0, 0.0, 0.0, v);
        return;
    }
    vec2 q = vec2(uv.x, uv.y * uAspect) + uTilt * 0.35;
    vec2 w = vec2(fbm(q * 1.5 + vec2(uTime * 0.02, 0.0)), fbm(q * 1.5 + vec2(3.1, uTime * 0.015))) - 0.5;
    q += w * 0.05;
    vec3 sky = mix(vec3(0.80, 0.86, 0.90), vec3(0.58, 0.68, 0.78), clamp(uv.y, 0.0, 1.0));
    float trees = smoothstep(0.50, 0.64, fbm(q * 2.4 + 5.0) + (1.0 - uv.y) * 0.10);
    trees = max(trees, smoothstep(0.35, 0.0, uv.x + w.x * 0.2) * 0.9);
    float refl = 0.085 * (1.0 - trees);
    gl_FragColor = vec4(sky * refl, refl * 0.35);
}
"""

    val programs: Map<String, Source> = mapOf(
        "koi" to Source(KOI_VS, KOI_BODY_FS),
        "fin" to Source(KOI_VS, FIN_FS),
        "leaf" to Source(STATIC_VS, LEAF_FS),
        "petal" to Source(STATIC_VS, PETAL_FS),
        "pod" to Source(STATIC_VS, POD_FS),
        "stem" to Source(STATIC_VS, STEM_FS),
        "floor" to Source(STATIC_VS, FLOOR_FS),
        "floorBake" to Source(SCREEN_VS, FLOOR_BAKE_FS),
        "water" to Source(SCREEN_VS, WATER_FS),
        "shadowKoi" to Source(SHADOW_KOI_VS, SHADOW_FS),
        "shadowStatic" to Source(SHADOW_STATIC_VS, SHADOW_FS),
    )
}
