# Gyro Wallpaper

Pixel 7 Pro 向けの、端末の傾きで3層（背景・中景・前景）の視差が動くライブ壁紙です。
アプリ画面（Activity）はなく、ライブ壁紙サービスだけを含みます。

## APK の入手（スマホだけでOK）

1. GitHub に push すると Actions が自動で APK をビルドします（Actions タブから手動実行も可）。
2. ビルドが終わると Releases に `gyro-wallpaper.apk` が添付されます。
   最新版は常に次の URL から直接ダウンロードできます:

   `https://github.com/<ユーザー名>/<リポジトリ名>/releases/latest/download/gyro-wallpaper.apk`

3. ダウンロードした APK を開いてインストール（「提供元不明のアプリ」の許可が必要です）。
4. 設定 → 壁紙とスタイル → 「その他の壁紙」/「ライブ壁紙」から **Gyro Parallax** を選んで適用。

> リポジトリが private の場合、Releases のダウンロードには GitHub へのログインが必要です。

## 収録している壁紙

| 名前 | 内容 |
|---|---|
| **Gyro Parallax** | 夜空・山・森の3レイヤー視差（Canvas 描画、PNG 差し替え可） |
| **Gyro 錦鯉の池** | OpenGL ES の本物の 3D。画面を「水面の窓」に見立て、傾きで目の位置を動かすので鯉の横姿や蓮の花が立体的に見える |
| **Gyro 欄間 昇り龍** | 木彫りの写真から深度を自動生成した透かし彫りの龍。傾けると額縁の奥で彫りがせり出し、陰影と奥の格子が動く |
| **Pixel 7 Pro Teardown** | スマホ内部の分解図の写真から深度を自動生成。カバーガラスのすぐ裏に部品が沈んで並び、傾けると点光源がレンズ・銅のコイル・金属に流れる |

どれも 1 つの APK に入っていて、ライブ壁紙の一覧に別々に表示されます。

### 錦鯉の池の構成（`koi/` パッケージ）

Android に依存しない部分（`Mat4` / `PondMeshes` / `PondShaders` / `PondScene`）が絵作りと動きのすべてを持ち、
描画命令（`DrawCall`）のリストを作ります。`KoiPondRenderer` はそれを GPU で実行するだけです。

| ファイル | 役割 |
|---|---|
| `PondScene.kt` | 鯉 2 匹の遊泳、蓮の配置、傾き→目の位置（オフアクシス透視）、描画命令の組み立て |
| `PondMeshes.kt` | 鯉の体（実物の輪郭から作る回転体）・ひれ、蓮の葉・花びら・花托・おしべ・茎の 3D 形状 |
| `PondShaders.kt` | うろこ・紅白の模様・目、ひれの透け、葉脈と水玉、花びらの色、底の小石と影、水の霞 |
| `KoiPondRenderer.kt` | 底の焼き込み → 影 → 本描画（4x MSAA） |
| `KoiPondWallpaperService.kt` | 壁紙の Surface に GL を載せる。傾けている間 60fps、静止中 30fps |

調整しやすい値（`PondScene`）: `maxEyeShift`（傾けたときの回り込み量）、`eyeHeight`（遠近の強さ）、
鯉の大きさ・速さ（`kois`）、体の長さの倍率（`koiStretch`、太さはそのまま）、葉と花の配置（`layout()`）。

### 欄間 昇り龍の構成（`ranma/` パッケージ ＋ `ci/preprocess_relief.py`）

木彫りの**写真 1 枚**から作ります。写真の差し替えはリポジトリ直下に画像を置いて push するだけです。

1. **前処理（CI でビルド直前に自動実行）** `ci/preprocess_relief.py`
   - リポジトリ直下の最新の画像（.jpg / .jpeg / .png、`git` の最終コミットが新しいもの）を使う。
     名前に `teardown` / `pixel` / `skeleton` / `internal` / `phone` を含む画像は下の Teardown 用なので使わない
   - 黒背景（輝度 18 未満）の余白を自動で切り落とし、長辺 1600px にする → `relief_color.jpg`
   - 透かし穴を 0、彫刻を 255 にしたマスク（輪郭は 1〜2px の階調）→ `relief_mask.png`
   - 深度マップ → `relief_depth.png`。まず AI（Depth Anything V2 Small, ONNX）で推定し、
     取得や推論に失敗したら「距離変換＋多層ガウシアン＋ハイパス」の擬似深度に自動で切り替える。
     最後に元画像の細かな凹凸を 15% 混ぜ、透かし穴は深度 0 にする。
     16 ビット精度のため **R = 上位 8 ビット、G = 下位 8 ビット、B = くぼみ（AO）** に詰めている
   - 出力先は `app/src/main/assets/`。生成済みのものもコミットしてあるので、前処理が動かなくてもビルドできる
   - 手元で試すとき: `pip install -r ci/requirements-relief.txt && python ci/preprocess_relief.py`
     （`RELIEF_NO_AI=1` で擬似深度だけを使う）
2. **描画**（全画面の四角形 1 枚 ＋ フラグメントシェーダー）
   - 視差遮蔽マッピング：24 段のレイマーチ＋線形補間＋二分探索で、傾けると手前の龍や爪がせり出す
   - 透かし穴に届いた視線は、さらに奥の暗い木の格子パネルを見る（彫刻の影も落ちる）
   - 深度から Sobel で法線を出し、傾きに連動して動く暖色の光・自己影・鈍い艶・溝の陰
   - 面取り付きの立体額縁と、額縁から彫刻への落ち影
   - 檜・古木調の色補正（彩度・明るさ・古色・コントラスト）

| ファイル | 役割 |
|---|---|
| `RanmaShaders.kt` | 上の描画のすべて（POM・格子・額縁・光） |
| `RanmaScene.kt` | 調整値：`MAX_EYE_SHIFT`（回り込み量）、`RELIEF_DEPTH`（彫りの深さ）、`GRADE`（色補正）、`RELIGHT`（光の動き）、額縁の幅 など |
| `RanmaRenderer.kt` | assets の 3 枚をテクスチャにして描く |
| `RanmaWallpaperService.kt` | 表示開始時の姿勢を基準に ±25° で最大。非表示中はセンサーも描画も止める |

### Pixel 7 Pro Teardown の構成（`teardown/` パッケージ ＋ `ci/preprocess_teardown.py`）

スマホ内部（スケルトン）の**写真 1 枚**から作ります。差し替えは、名前に `teardown`（または `pixel` / `skeleton` など）を
含む画像をリポジトリ直下に置いて push するだけです（いまは `pixel7pro_teardown.jpg`）。

1. **前処理（CI でビルド直前に自動実行）** `ci/preprocess_teardown.py`
   - 白い余白を検出して本体の外形を求め、さらに外側ベゼル分（短辺の約 4%）を内側へ切り落とす。
     角が丸いので、四隅に余白の明るい画素が残らなくなるまでインセットを広げる。長辺 1600px（Lanczos）→ `teardown_color.jpg`
   - 深度マップ → `teardown_depth.png`（欄間と同じく R/G = 16 ビット深度、B = くぼみ）。
     **穴のマスクは作らない**（黒いバッテリーや基板が穴にならないように）
     - まず AI（Depth Anything V2 Small）、失敗したら「局所コントラスト＋エッジ密度＋多層ブラー」の擬似深度
     - 形状コントラスト：銅色（コイル・フレックス）、金属の明るい縁（レンズ枠・ネジ・チップ）を手前へ、
       細く暗い溝（シャーシの隙間）を奥へ
     - 輝度をガイドにしたエッジ保存平滑化（Guided Filter）、元画像の細部は 5% だけ
   - 手元で試すとき: `python ci/preprocess_teardown.py`（`TEARDOWN_NO_AI=1` で擬似深度だけ）
2. **描画**
   - カバーガラス（画面）のすぐ裏に部品が沈んだ POM（32 段＋線形補間＋二分探索）。部品はガラスより手前に出ない。
     斜めから覗いたとき引き伸ばされる部品の側面は陰として暗く沈め、枠の下にもぐった所もほぼ真っ暗にする
   - 深度から Sobel（2px 間隔）で法線。傾きに合わせて動く、ニュートラル〜やや寒色の白い点光源
   - 銅・金色や明るい金属・ガラスには擬似メタリックの艶、黒い基板・バッテリーはマット。溝の深さに応じた AO
   - ガラス面に傾きで斜めに流れるごく淡い映り込み（5〜8%）
   - スリムなダークアルミの内枠（ヘアライン＋鋭い面取り）と、部品へ落ちる深い影。全体の明るさは約 87%

| ファイル | 役割 |
|---|---|
| `TeardownShaders.kt` | 上の描画のすべて（POM・光・艶・ガラス・内枠） |
| `TeardownScene.kt` | 調整値：`MAX_EYE_SHIFT`、`GLASS_GAP`（ガラスと部品のすき間）、`RELIEF_DEPTH`、`GRADE`（彩度・露出 など）、点光源、ガラスの映り込み |
| `TeardownRenderer.kt` | assets の 2 枚をテクスチャにして描く |
| `TeardownWallpaperService.kt` | 表示開始時の姿勢を基準に ±30° で頭打ち。非表示中はセンサーも描画も止める |

## 仕組み（Gyro Parallax）

| ファイル | 役割 |
|---|---|
| `GyroWallpaperService.kt` | WallpaperService 本体。表示中だけセンサーとフレームループを動かす |
| `TiltTracker.kt` | `TYPE_GRAVITY` から傾きを算出。中立姿勢がゆっくり追従して中心へ戻る |
| `ParallaxLayer.kt` | レイヤーの共通インターフェースと PNG 用 `BitmapLayer` |
| `ShapeLayers.kt` | PNG が無いときの図形レイヤー（夜空・山・森） |
| `LayerFactory.kt` | `assets/layers/*.png` があれば PNG、無ければ図形を使う |

調整しやすいパラメータ:

- `TiltTracker.recenterSeconds` … 中心へ戻る速さ（既定 4 秒）
- `TiltTracker.fullTilt` … 最大まで動く傾き量（既定 0.26 ≒ 15°）
- `TiltTracker.smoothingSeconds` … 動きの滑らかさ
- `GyroWallpaperService.SHIFT_RATIO` … 前景の最大移動量（画面短辺比）
- `LayerFactory.specs` の `depth` … レイヤーごとの動く量

## PNG への差し替え

`app/src/main/assets/layers/` に `background.png` / `midground.png` / `foreground.png` を置くだけです。
詳細は [assets/layers/README.md](app/src/main/assets/layers/README.md) を参照。

## 署名について

既定では `ci/public-release.keystore`（パスワードはビルドスクリプトに記載＝**公開鍵扱い**）で署名します。
毎回同じ鍵なので、新しいビルドを上書きインストールできます。
自分専用の鍵を使いたい場合は、リポジトリの Secrets に以下を登録すると自動でそちらを使います:

- `SIGNING_KEYSTORE_BASE64`（keystore を base64 にしたもの）
- `SIGNING_STORE_PASSWORD` / `SIGNING_KEY_ALIAS` / `SIGNING_KEY_PASSWORD`

※ 鍵を切り替えると署名が変わるため、一度アンインストールしてから入れ直す必要があります。

## ビルド構成

- Gradle Wrapper（`gradlew` / `gradle-wrapper.jar`）は使わず、Actions 内で `gradle/actions/setup-gradle` により Gradle 8.14.3 を導入
- AGP 8.7.3 / Kotlin 2.0.21 / compileSdk・targetSdk 35 / minSdk 26
