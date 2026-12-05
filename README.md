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
| **Gyro 欄間 昇り龍** | 欅の透かし彫りの欄間。龍・瑞雲・宝珠を木の色だけで彫り、傾けると彫りの奥行き・陰影と奥の障子が動く |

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
鯉の大きさ・速さ（`kois`）、葉と花の配置（`layout()`）。

### 欄間 昇り龍の構成（`ranma/` パッケージ）

彫刻は 3D モデルではなく、起動時に CPU で「彫る」高さマップです。シェーダーが画素ごとに視線を高さマップの中へ
たどる（視差遮蔽マッピング）ので、傾けると彫りの側面が見え、透かしの奥の障子がずれて見えます。

| ファイル | 役割 |
|---|---|
| `RanmaCarving.kt` | 彫刻の道具：曲線に沿った丸彫り（胴・鱗・腹板・背びれ）、渦巻き・目・宝珠、額縁。高さ／くぼみ／法線を出力 |
| `RanmaDesign.kt` | 図案：龍の胴の S 字、頭（角・たてがみ・髭・牙）、四肢と爪、瑞雲、火炎宝珠 |
| `RanmaShaders.kt` | 視差遮蔽・自己影・欅の木目・使い込んだ艶・障子と組子 |
| `RanmaScene.kt` | 傾き→目の位置と光の向き。`MAX_EYE_SHIFT`（回り込み量）、`EYE_HEIGHT`、`DEPTH_WORLD`（彫りの深さ） |
| `RanmaRenderer.kt` / `RanmaWallpaperService.kt` | テクスチャ化と描画。傾けている間だけ 60fps、静止中はほぼ止まる |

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
