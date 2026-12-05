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

## 仕組み

| ファイル | 役割 |
|---|---|
| `GyroWallpaperService.kt` | WallpaperService 本体。表示中だけセンサーとフレームループを動かす |
| `TiltTracker.kt` | `TYPE_GRAVITY` から傾きを算出。中立姿勢がゆっくり追従して中心へ戻る |
| `ParallaxLayer.kt` | レイヤーの共通インターフェースと PNG 用 `BitmapLayer` |
| `ShapeLayers.kt` | PNG が無いときの図形レイヤー（夜空・山・森） |
| `LayerFactory.kt` | `assets/layers/*.png` があれば PNG、無ければ図形を使う |

調整しやすいパラメータ:

- `TiltTracker.recenterSeconds` … 中心へ戻る速さ（既定 2.5 秒）
- `TiltTracker.fullTilt` … 最大まで動く傾き量（既定 0.34 ≒ 20°）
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
