# Andromaius

[![build](https://github.com/amplextro/andromaius/actions/workflows/build.yml/badge.svg)](https://github.com/amplextro/andromaius/actions/workflows/build.yml)

Android Studio を起動せずに Android エミュレータ（AVD）を管理する軽量デスクトップ GUI。

> **名前の由来**: エミューの学名 *Dromaius novaehollandiae* × **Andro**id。
> 学名の語源はギリシャ語 *dromaios* ——「速く走る者」。
> エミューは飛べないが、誰よりも速く走る。エミュレータもそうであってほしい。

## 機能

- AVD の一覧表示・状態監視（3秒ごとに自動更新）
- 起動 / コールドブート / 停止
- AVD の作成 — デバイスとシステムイメージは検索付きピッカーで選択
  - デバイスには画面サイズ・解像度・density を表示
  - 未インストールのシステムイメージは作成時に自動ダウンロード
  - `hw.keyboard=yes` を自動設定（ホストのキーボードがそのまま使える）
- 削除 / データワイプ（確認ダイアログ付き）
- config.ini の編集 — 検索・値のインライン編集・キーの追加削除、外部エディタ/Explorer で開くのも対応
- ダークモード（システム追従 + 手動切替）

## 必要なもの

- Android SDK（`ANDROID_HOME` / `ANDROID_SDK_ROOT` / `%LOCALAPPDATA%\Android\Sdk` の順で探索)
- AVD 作成機能には cmdline-tools（`sdkmanager` / `avdmanager`）
- JDK 21+（実行用。Android Studio 同梱の JBR でOK）

## ビルドと実行

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

# 開発実行
.\gradlew.bat run

# 配布用 uber jar（build\compose\jars\ に生成）
.\gradlew.bat packageUberJarForCurrentOS
```

uber jar は `javaw -jar andromaius-windows-x64-<version>.jar` で起動できる（ショートカット推奨）。

## ライセンス

[MIT](LICENSE)

## 技術スタック

Kotlin / Compose Multiplatform (Desktop) / Material 3

エミュレータ操作は `emulator` / `adb` / `avdmanager` / `sdkmanager` コマンドの薄いラッパー。
デバイス定義（画面サイズ等）は cmdline-tools 同梱の `sdklib.core.jar` 内の `devices.xml` を直接パースしている。
