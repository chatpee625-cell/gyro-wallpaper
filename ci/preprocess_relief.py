#!/usr/bin/env python3
"""
木彫り写真 → 欄間ライブ壁紙用テクスチャの自動前処理。

リポジトリ直下に置かれた最新の画像（.jpg / .jpeg / .png）を見つけ、
（名前に teardown / pixel / skeleton / internal / phone を含むものはスマホ壁紙用なので除外）
app/src/main/assets/ に次の 3 ファイルを書き出す。

  relief_color.jpg  黒余白を切り落とし、長辺 1600px にした色画像
  relief_mask.png   透かし穴 = 0、彫刻 = 255（境界は 1〜2px のなめらかな階調）
  relief_depth.png  深度マップ（手前ほど大きい）。16 ビット精度を 8 ビット RGB に詰めている
                      R = 深度の上位 8 ビット, G = 下位 8 ビット, B = くぼみ（AO, 128 が平ら）

深度はまず Depth Anything V2 Small（ONNX）で推定し、取得・推論に失敗したら
距離変換＋多層ガウシアン＋ハイパスの擬似深度に自動で切り替える（CI は止めない）。

使い方: python ci/preprocess_relief.py [画像パス]
"""
from __future__ import annotations

import os
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "app" / "src" / "main" / "assets"
LONG_SIDE = 1600
BLACK_LUMA = 18.0
MODEL_URL = "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/main/onnx/model.onnx"
MODEL_CACHE = Path(os.environ.get("RELIEF_MODEL_CACHE", Path.home() / ".cache" / "relief-depth")) / "depth_anything_v2_small.onnx"
IMAGE_EXTS = {".jpg", ".jpeg", ".png"}
# この語を名前に含む画像はスマホ分解図（ci/preprocess_teardown.py 用）。欄間の対象から外す
TEARDOWN_KEYWORDS = ("teardown", "pixel", "skeleton", "internal", "phone")


def log(msg: str) -> None:
    print(f"[relief] {msg}", flush=True)


# ---------------------------------------------------------------- 入力画像の検出

def commit_time(path: Path) -> float:
    """git の最終コミット時刻（未コミットならファイルの更新時刻）"""
    try:
        out = subprocess.run(
            ["git", "log", "-1", "--format=%ct", "--", path.name],
            cwd=ROOT, capture_output=True, text=True, timeout=10,
        ).stdout.strip()
        if out:
            return float(out)
    except Exception:
        pass
    return path.stat().st_mtime


def is_teardown_image(path: Path) -> bool:
    name = path.name.lower()
    return any(k in name for k in TEARDOWN_KEYWORDS)


def find_source() -> Path | None:
    cands = [p for p in ROOT.iterdir()
             if p.is_file() and p.suffix.lower() in IMAGE_EXTS and not is_teardown_image(p)]
    if not cands:
        return None
    # 未コミット（作業中）の画像があれば最優先、なければ最後にコミットされたもの
    return max(cands, key=lambda p: (commit_time(p), p.stat().st_mtime))


# ---------------------------------------------------------------- 基本処理

def luma(rgb: np.ndarray) -> np.ndarray:
    return rgb[..., 0] * 0.299 + rgb[..., 1] * 0.587 + rgb[..., 2] * 0.114


def remove_small(mask: np.ndarray, min_area: int) -> np.ndarray:
    lab, n = ndimage.label(mask)
    if n == 0:
        return mask
    areas = ndimage.sum(mask, lab, index=np.arange(1, n + 1))
    keep = np.zeros(n + 1, bool)
    keep[1:] = areas >= min_area
    return keep[lab]


def auto_crop(rgb: np.ndarray) -> np.ndarray:
    """輝度 18 未満を背景とみなし、彫刻の最小外接矩形で切り抜く"""
    fg = luma(rgb) >= BLACK_LUMA
    fg = ndimage.binary_opening(fg, structure=np.ones((3, 3)))
    fg = remove_small(fg, max(50, fg.size // 2000))
    ys, xs = np.nonzero(fg)
    if len(xs) == 0:
        log("彫刻が見つからないため切り抜きは行いません")
        return rgb
    y0, y1, x0, x1 = ys.min(), ys.max() + 1, xs.min(), xs.max() + 1
    log(f"auto-crop: x {x0}..{x1}, y {y0}..{y1} (元 {rgb.shape[1]}x{rgb.shape[0]})")
    return rgb[y0:y1, x0:x1]


def resize(arr: np.ndarray, w: int, h: int) -> np.ndarray:
    if arr.ndim == 2:
        im = Image.fromarray(arr.astype(np.float32), mode="F")
        return np.asarray(im.resize((w, h), Image.BICUBIC), dtype=np.float32)
    im = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))
    return np.asarray(im.resize((w, h), Image.LANCZOS), dtype=np.float32)


def normalize(a: np.ndarray, m: np.ndarray, lo=1.0, hi=99.0) -> np.ndarray:
    sel = a[m > 0.5] if np.any(m > 0.5) else a.ravel()
    p0, p1 = np.percentile(sel, [lo, hi])
    return np.clip((a - p0) / max(p1 - p0, 1e-6), 0.0, 1.0)


def make_mask(lum: np.ndarray) -> np.ndarray:
    """透かし穴 = 0、彫刻 = 1。境界は 1〜2px のなめらかな階調"""
    hard = lum >= BLACK_LUMA
    min_area = max(30, hard.size // 40000)
    hard = remove_small(hard, min_area)               # 黒地のノイズ粒を消す
    hard = ~remove_small(~hard, min_area)             # 彫りの奥の小さな暗部は穴ではなく木とみなす
    soft = np.clip((lum - (BLACK_LUMA - 8.0)) / 16.0, 0.0, 1.0)
    soft = ndimage.gaussian_filter(soft, 0.8)
    # 判定済みの領域に合わせつつ、輪郭だけ階調を残す
    edge = ndimage.binary_dilation(hard, iterations=2) & ~ndimage.binary_erosion(hard, iterations=2)
    m = np.where(edge, soft, hard.astype(np.float32))
    return np.clip(ndimage.gaussian_filter(m, 0.6), 0.0, 1.0)


# ---------------------------------------------------------------- 深度推定（AI）

def download_model() -> Path:
    if MODEL_CACHE.exists() and MODEL_CACHE.stat().st_size > 10_000_000:
        return MODEL_CACHE
    MODEL_CACHE.parent.mkdir(parents=True, exist_ok=True)
    tmp = MODEL_CACHE.with_suffix(".part")
    log(f"downloading depth model: {MODEL_URL}")
    req = urllib.request.Request(MODEL_URL, headers={"User-Agent": "relief-preprocess"})
    with urllib.request.urlopen(req, timeout=120) as r, open(tmp, "wb") as f:
        while True:
            chunk = r.read(1 << 20)
            if not chunk:
                break
            f.write(chunk)
    tmp.replace(MODEL_CACHE)
    return MODEL_CACHE


def ai_depth(rgb: np.ndarray) -> np.ndarray:
    import onnxruntime as ort  # 失敗したら呼び出し側でフォールバック

    model = download_model()
    sess = ort.InferenceSession(str(model), providers=["CPUExecutionProvider"])
    h, w = rgb.shape[:2]
    # 長辺を 14 の倍数で約 1022px に（細部を拾うため既定の 518 より大きく）
    scale = 1022.0 / max(h, w)
    ih = max(14, int(round(h * scale / 14.0)) * 14)
    iw = max(14, int(round(w * scale / 14.0)) * 14)
    x = resize(rgb, iw, ih) / 255.0
    x = (x - np.array([0.485, 0.456, 0.406])) / np.array([0.229, 0.224, 0.225])
    x = x.transpose(2, 0, 1)[None].astype(np.float32)
    name = sess.get_inputs()[0].name
    t = time.time()
    out = sess.run(None, {name: x})[0]
    log(f"depth-anything inference {time.time() - t:.1f}s, output {out.shape}")
    d = np.squeeze(out).astype(np.float32)          # 相対的な逆深度（大きいほど手前）
    if d.ndim != 2 or not np.isfinite(d).all():
        raise RuntimeError("unexpected depth output")
    return resize(d, w, h)


# ---------------------------------------------------------------- 深度推定（フォールバック）

def fallback_depth(lum: np.ndarray, mask: np.ndarray) -> np.ndarray:
    """距離変換（厚み・丸み）＋多層ガウシアン（起伏）＋ハイパス（鱗の細部）"""
    solid = mask > 0.5
    edt = ndimage.distance_transform_edt(solid)
    r = max(6.0, lum.shape[1] / 70.0)
    thick = 1.0 - (1.0 - np.clip(edt / r, 0.0, 1.0)) ** 2           # 縁が丸く落ちる
    big = ndimage.gaussian_filter(np.clip(edt / (r * 4.0), 0.0, 1.0), r * 0.8)  # 太い部分ほど高い
    l = lum * mask
    layers = sum(ndimage.gaussian_filter(l, s) for s in (2.0, 6.0, 16.0)) / 3.0
    relief = normalize(layers, mask)
    hp = ndimage.gaussian_filter(lum, 0.8) - ndimage.gaussian_filter(lum, 3.0)
    detail = np.clip(0.5 + hp / 60.0, 0.0, 1.0)
    return 0.32 * thick + 0.22 * big + 0.40 * relief + 0.06 * detail


# ---------------------------------------------------------------- 出力

def write_outputs(rgb: np.ndarray, mask: np.ndarray, depth: np.ndarray) -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    # 拡大でぼやけた輪郭を軽く締める（色画像だけ。深度は滑らかなまま）
    color = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8))
    color = color.filter(ImageFilter.UnsharpMask(radius=1.4, percent=85, threshold=2))
    color.save(OUT_DIR / "relief_color.jpg", quality=95, subsampling=0, optimize=True)
    Image.fromarray((mask * 255.0 + 0.5).astype(np.uint8), mode="L").save(OUT_DIR / "relief_mask.png", optimize=True)

    d16 = (np.clip(depth, 0.0, 1.0) * 65535.0 + 0.5).astype(np.uint32)
    blur = ndimage.gaussian_filter(depth, 3.0) * 0.6 + ndimage.gaussian_filter(depth, 9.0) * 0.4
    ao = np.clip(0.5 + (blur - depth) * 4.0, 0.0, 1.0)            # くぼみほど大きい
    packed = np.stack([(d16 >> 8) & 255, d16 & 255, (ao * 255.0 + 0.5).astype(np.uint32)], axis=-1).astype(np.uint8)
    Image.fromarray(packed, mode="RGB").save(OUT_DIR / "relief_depth.png", optimize=True)
    for n in ("relief_color.jpg", "relief_mask.png", "relief_depth.png"):
        log(f"wrote {OUT_DIR / n} ({(OUT_DIR / n).stat().st_size // 1024} KB)")


def main() -> int:
    src = Path(sys.argv[1]) if len(sys.argv) > 1 else find_source()
    if src is None:
        log("リポジトリ直下に画像がありません。既存の assets をそのまま使います")
        return 0
    log(f"source: {src.name}")
    rgb = np.asarray(Image.open(src).convert("RGB"), dtype=np.float32)

    rgb = auto_crop(rgb)
    h, w = rgb.shape[:2]
    s = LONG_SIDE / max(h, w)
    nw, nh = int(round(w * s)), int(round(h * s))
    if s > 1.0:
        log(f"元画像が小さいため {w}x{h} → {nw}x{nh} に拡大します（高解像度の写真ほど精細になります）")
    rgb = resize(rgb, nw, nh)
    lum = luma(rgb)
    mask = make_mask(lum)

    method = "ai"
    try:
        if os.environ.get("RELIEF_NO_AI"):
            raise RuntimeError("RELIEF_NO_AI is set")
        raw = ai_depth(rgb)
        depth = normalize(raw, mask, 2.0, 99.5)
        # AI は大きな前後関係が得意。彫刻の縁の丸みを少し足して輪郭を立体的にする
        edt = ndimage.distance_transform_edt(mask > 0.5)
        r = max(6.0, nw / 70.0)
        rim = 1.0 - (1.0 - np.clip(edt / r, 0.0, 1.0)) ** 2
        depth = depth * 0.85 + rim * 0.15
    except Exception as e:  # noqa: BLE001  モデル取得・推論のどんな失敗でも止めない
        method = "fallback"
        log(f"AI 深度推定を使えません（{type(e).__name__}: {e}）。擬似深度に切り替えます")
        depth = fallback_depth(lum, mask)

    depth = normalize(depth, mask, 0.5, 99.8)
    # 元画像の細かな凹凸を 15% ブレンド
    # （JPEG の粒やノイズを拾わないよう、ごく軽くぼかしてから細部を取り出す）
    hp = ndimage.gaussian_filter(lum, 0.7) - ndimage.gaussian_filter(lum, 2.5)
    detail = np.clip(0.5 + hp / 50.0, 0.0, 1.0)
    depth = depth * 0.85 + detail * 0.15
    depth = normalize(ndimage.gaussian_filter(depth, 0.6), mask, 0.3, 99.9)
    # 彫刻は 0.10〜1.0、透かし穴は 0（強制）
    depth = (0.10 + 0.90 * depth) * mask
    depth[mask < 0.02] = 0.0

    write_outputs(rgb, mask, depth)
    log(f"done (depth: {method})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
