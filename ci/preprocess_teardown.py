#!/usr/bin/env python3
"""
スマホ分解図（スケルトン）写真 → 「Pixel 7 Pro Teardown」ライブ壁紙用テクスチャの自動前処理。

リポジトリ直下の画像のうち、名前に teardown / pixel / skeleton / internal / phone を含む
最新のもの（.jpg / .jpeg / .png）を見つけ、app/src/main/assets/ に次の 2 ファイルを書き出す。

  teardown_color.jpg  白い余白と外側のベゼルを切り落とし、長辺 1600px にした色画像
  teardown_depth.png  深度マップ（手前ほど大きい）。16 ビット精度を 8 ビット RGB に詰めている
                        R = 深度の上位 8 ビット, G = 下位 8 ビット, B = くぼみ（AO, 128 が平ら）

欄間と違い「穴」は作らない（黒いバッテリーや基板を穴と誤認しないよう、マスクは使わない）。
深度はまず Depth Anything V2 Small（ONNX）で推定し、取得・推論に失敗したら
エッジ密度＋局所コントラスト＋多層ブラーの擬似深度に自動で切り替える（CI は止めない）。
どちらの場合も、銅色（コイル・フレックス）、金属の明るい縁（レンズ枠・ネジ・チップ）を手前へ、
細く暗い溝（シャーシの隙間）を奥へ押し出してから、輝度をガイドにしたエッジ保存平滑化をかける。

使い方: python ci/preprocess_teardown.py [画像パス]
"""
from __future__ import annotations

import os
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage

sys.path.insert(0, str(Path(__file__).resolve().parent))
import preprocess_relief as relief  # noqa: E402  共通の処理（画像検出・AI 深度・リサイズ）

OUT_DIR = relief.OUT_DIR
LONG_SIDE = 1600
INSET = 0.04          # 外側ベゼルを落とすセーフインセット（短辺に対する比）
DETAIL = 0.05         # 元画像の細部を深度に混ぜる割合（5% 以下）


def log(msg: str) -> None:
    print(f"[teardown] {msg}", flush=True)


def find_source() -> Path | None:
    cands = [p for p in relief.ROOT.iterdir()
             if p.is_file() and p.suffix.lower() in relief.IMAGE_EXTS and relief.is_teardown_image(p)]
    if not cands:
        return None
    return max(cands, key=lambda p: (relief.commit_time(p), p.stat().st_mtime))


# ---------------------------------------------------------------- 切り抜き

def saturation(rgb: np.ndarray) -> np.ndarray:
    mx = rgb.max(axis=2)
    mn = rgb.min(axis=2)
    return (mx - mn) / np.maximum(mx, 1.0)


def backdrop_like(rgb: np.ndarray, lum: np.ndarray) -> np.ndarray:
    """余白らしい画素：明るめで色が薄く、模様のない面（白〜灰色の背景や、その上の淡い影）"""
    m = ndimage.uniform_filter(lum, 5)
    std = np.sqrt(np.maximum(ndimage.uniform_filter(lum * lum, 5) - m * m, 0.0))
    return (lum > 100.0) & (saturation(rgb) < 0.20) & (std < 6.0)


def body_span(dark_frac: np.ndarray, thresh: float = 0.30) -> tuple[int, int] | None:
    idx = np.nonzero(dark_frac > thresh)[0]
    if len(idx) == 0:
        return None
    return int(idx[0]), int(idx[-1]) + 1


def auto_crop(rgb: np.ndarray) -> np.ndarray:
    """白い余白 → 本体の外形、さらに外側ベゼル分（セーフインセット）を切り落とす"""
    h, w = rgb.shape[:2]
    lum = relief.luma(rgb)
    # 本体は暗い（黒い枠・基板・バッテリー）。暗い画素が 3 割を超える列・行を本体とみなす
    dark = ndimage.binary_opening(lum < 110.0, structure=np.ones((3, 3)))
    xs = body_span(dark.mean(axis=0))
    ys = body_span(dark.mean(axis=1))
    if xs and ys and xs[1] - xs[0] > w * 0.5 and ys[1] - ys[0] > h * 0.5:
        (x0, x1), (y0, y1) = xs, ys
        log(f"本体の外形: x {x0}..{x1}, y {y0}..{y1} (元 {w}x{h})")
    else:
        y0, y1, x0, x1 = 0, h, 0, w
        log("本体の外形を検出できないため、画像全体からセーフインセットだけ切ります")

    # 外側ベゼル分を内側へ。角が丸いので、四隅に余白らしい明るい画素が残らなくなるまで広げる
    # 余白らしい画素のうち、画像の外周につながっているもの（本体内の灰色の金属は黒い枠で隔てられる）
    cand = backdrop_like(rgb, lum) | ((lum > 185.0) & (saturation(rgb) < 0.20))
    lab, _ = ndimage.label(cand)
    edge = np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))
    bg = np.isin(lab, edge[edge > 0])
    ins = int(round(INSET * min(x1 - x0, y1 - y0)))
    limit = int(0.12 * min(x1 - x0, y1 - y0))
    while ins < limit:
        a, b, c, d = y0 + ins, y1 - ins, x0 + ins, x1 - ins
        k = max(2, ins // 5)
        corners = [bg[a:a + k, c:c + k], bg[a:a + k, d - k:d], bg[b - k:b, c:c + k], bg[b - k:b, d - k:d]]
        if not any(cc.any() for cc in corners):
            break
        ins += 1
    a, b, c, d = y0 + ins, y1 - ins, x0 + ins, x1 - ins
    log(f"auto-crop: inset {ins}px → x {c}..{d}, y {a}..{b}")
    return rgb[a:b, c:d]


# ---------------------------------------------------------------- 深度の材料

def smoothstep(e0: float, e1: float, x: np.ndarray) -> np.ndarray:
    t = np.clip((x - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def copper_map(rgb: np.ndarray) -> np.ndarray:
    """銅・金色（ワイヤレス充電コイル、カメラ周りのフレックス）。彩度の高い橙色"""
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    span = np.maximum(r - b, 1.0)
    hue = (g - b) / span                       # 橙 ≈ 0.3〜0.6
    m = (smoothstep(18.0, 45.0, r - b) * smoothstep(0.22, 0.40, saturation(rgb))
         * smoothstep(0.05, 0.20, hue) * (1.0 - smoothstep(0.80, 0.95, hue))
         * (r >= g) * smoothstep(40.0, 80.0, r))
    return ndimage.gaussian_filter(m.astype(np.float32), 1.0)


def metal_map(rgb: np.ndarray, lum: np.ndarray, w: int) -> np.ndarray:
    """金属・ガラスの明るい縁（レンズ枠、ネジ頭、チップの縁、シールド）。色の薄い明るい凸部"""
    k = max(5, int(w / 40)) | 1
    tophat = lum - ndimage.grey_opening(lum, size=(k, k))
    neutral = 1.0 - smoothstep(0.25, 0.45, saturation(rgb))
    m = smoothstep(20.0, 80.0, tophat) * neutral
    return ndimage.gaussian_filter(m, 2.0)


def groove_map(lum: np.ndarray, w: int) -> np.ndarray:
    """細く暗い溝（シャーシや部品の隙間）。大きな黒い面（バッテリー・基板）は拾わない"""
    k = max(5, int(w / 70)) | 1
    blackhat = ndimage.grey_closing(lum, size=(k, k)) - lum
    m = smoothstep(16.0, 60.0, blackhat)
    return ndimage.gaussian_filter(m, 1.5)


def edge_density(lum: np.ndarray, w: int) -> np.ndarray:
    """部品が密集した所（基板上のチップ群・コネクタ）ほど大きい"""
    g = np.hypot(ndimage.sobel(lum, axis=1), ndimage.sobel(lum, axis=0))
    d = ndimage.gaussian_filter(g, w / 90.0)
    return relief.normalize(d, np.ones_like(d), 2.0, 98.0)


def local_contrast(lum: np.ndarray, w: int) -> np.ndarray:
    """周囲より明るい面は手前、暗い面は奥。広い黒い面は周囲と同じ高さになる"""
    lc = ndimage.gaussian_filter(lum, 1.2) - ndimage.gaussian_filter(lum, w / 18.0)
    return np.tanh(lc / 55.0)


def fallback_depth(rgb: np.ndarray, lum: np.ndarray) -> np.ndarray:
    """エッジ密度＋局所コントラスト＋多層ブラー"""
    w = lum.shape[1]
    lc = local_contrast(lum, w)
    layers = sum(ndimage.gaussian_filter(lc, s) for s in (3.0, w / 90.0, w / 35.0)) / 3.0
    ed = edge_density(lum, w)
    return 0.5 + 0.35 * layers + 0.12 * (ed - 0.5)


def ai_base(rgb: np.ndarray) -> np.ndarray:
    raw = relief.ai_depth(rgb)
    ones = np.ones(raw.shape, np.float32)
    d = relief.normalize(raw, ones, 2.0, 99.5)
    # 真上から撮った写真なので、画面全体の傾き（大きなうねり）は落とし、部品単位の前後だけ残す
    w = d.shape[1]
    d = d - 0.7 * ndimage.gaussian_filter(d, w / 5.0)
    return relief.normalize(d, ones, 1.0, 99.5)


def guided_filter(guide: np.ndarray, src: np.ndarray, r: int, eps: float) -> np.ndarray:
    """輝度をガイドにしたエッジ保存平滑化（He et al. の Guided Filter）"""
    size = 2 * r + 1
    box = lambda a: ndimage.uniform_filter(a, size=size, mode="reflect")  # noqa: E731
    mi, ms = box(guide), box(src)
    cov = box(guide * src) - mi * ms
    var = box(guide * guide) - mi * mi
    a = cov / (var + eps)
    b = ms - a * mi
    return box(a) * guide + box(b)


# ---------------------------------------------------------------- 出力

def write_outputs(rgb: np.ndarray, depth: np.ndarray) -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    color = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8))
    color = color.filter(ImageFilter.UnsharpMask(radius=1.2, percent=70, threshold=2))
    color.save(OUT_DIR / "teardown_color.jpg", quality=95, subsampling=0, optimize=True)

    d16 = (np.clip(depth, 0.0, 1.0) * 65535.0 + 0.5).astype(np.uint32)
    blur = ndimage.gaussian_filter(depth, 3.0) * 0.6 + ndimage.gaussian_filter(depth, 10.0) * 0.4
    ao = np.clip(0.5 + (blur - depth) * 4.0, 0.0, 1.0)            # くぼみほど大きい
    packed = np.stack([(d16 >> 8) & 255, d16 & 255, (ao * 255.0 + 0.5).astype(np.uint32)], axis=-1).astype(np.uint8)
    Image.fromarray(packed, mode="RGB").save(OUT_DIR / "teardown_depth.png", optimize=True)
    for n in ("teardown_color.jpg", "teardown_depth.png"):
        log(f"wrote {OUT_DIR / n} ({(OUT_DIR / n).stat().st_size // 1024} KB)")


def main() -> int:
    src = Path(sys.argv[1]) if len(sys.argv) > 1 else find_source()
    if src is None:
        log("リポジトリ直下に分解図の画像（名前に teardown / pixel など）がありません。既存の assets をそのまま使います")
        return 0
    log(f"source: {src.name}")
    rgb = np.asarray(Image.open(src).convert("RGB"), dtype=np.float32)

    rgb = auto_crop(rgb)
    h, w = rgb.shape[:2]
    s = LONG_SIDE / max(h, w)
    nw, nh = int(round(w * s)), int(round(h * s))
    if s > 1.0:
        log(f"元画像が小さいため {w}x{h} → {nw}x{nh} に拡大します（高解像度の写真ほど精細になります）")
    rgb = relief.resize(rgb, nw, nh)
    lum = relief.luma(rgb)
    ones = np.ones_like(lum)

    method = "ai"
    heur = relief.normalize(fallback_depth(rgb, lum), ones, 1.0, 99.0)
    try:
        if os.environ.get("RELIEF_NO_AI") or os.environ.get("TEARDOWN_NO_AI"):
            raise RuntimeError("AI depth disabled by environment")
        # AI は部品ごとの前後関係、擬似深度は面の明暗による段差を受け持つ
        depth = 0.65 * ai_base(rgb) + 0.35 * heur
    except Exception as e:  # noqa: BLE001  モデル取得・推論のどんな失敗でも止めない
        method = "fallback"
        log(f"AI 深度推定を使えません（{type(e).__name__}: {e}）。擬似深度に切り替えます")
        depth = heur

    # 形状コントラスト：レンズ枠・コイル・フレックス・チップを手前へ、シャーシの溝を奥へ
    copper = copper_map(rgb)
    metal = metal_map(rgb, lum, nw)
    groove = groove_map(lum, nw)
    depth = depth + 0.16 * copper + 0.08 * metal - 0.20 * groove
    # 多層ブラーで部品の塊ごとになだらかにまとめ、細かな凹凸のとげを抑える
    depth = 0.4 * depth + 0.35 * ndimage.gaussian_filter(depth, 3.0) + 0.25 * ndimage.gaussian_filter(depth, 8.0)
    depth = relief.normalize(depth, ones, 0.5, 99.7)

    # 輝度をガイドにしたエッジ保存平滑化（部品の輪郭は鋭いまま、面はなめらか）
    g = lum / 255.0
    depth = guided_filter(g, depth, r=max(4, nw // 150), eps=5e-3)
    depth = guided_filter(g, depth, r=2, eps=1e-3)

    # 元画像の細かな凹凸を 5% だけ（JPEG の粒を拾わないよう軽くぼかしてから）
    hp = ndimage.gaussian_filter(lum, 0.7) - ndimage.gaussian_filter(lum, 2.5)
    detail = np.clip(0.5 + hp / 50.0, 0.0, 1.0)
    depth = depth * (1.0 - DETAIL) + detail * DETAIL
    depth = relief.normalize(depth, ones, 0.3, 99.9)
    # 0 = いちばん奥の溝、1 = ガラスのすぐ裏。穴は作らない
    depth = 0.04 + 0.96 * depth

    write_outputs(rgb, depth)
    log(f"done (depth: {method})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
