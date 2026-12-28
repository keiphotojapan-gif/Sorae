# Sorae

個人利用向けの Android 音楽プレーヤー。Kotlin と Jetpack Compose を使用しています。

## 開発方針

- 独自の音波モチーフと Liquid Glass に着想を得た UI
- ライト・ダーク・アルバムアート連動カラー
- 既存の再生、ライブラリ、同期歌詞、クロスフェード、音質設定、再生統計の基盤を維持
- 利用許諾のある音源・サービスを対象とし、提供元の規約に従う
- Android スマートフォンを主対象とする

現在は開発中です。機能の動作、外部サービスの利用可否、ビルド結果は個別に検証します。

## ビルド

Android SDK と JDK 17 を用意し、`./gradlew :app:assembleDevDebug` を実行します。

## ライセンスとクレジット

Sorae は既存のオープンソースソフトウェアを基にした独立プロジェクトです。元の開発者・貢献者への著作権表示と各ライセンスは [第三者著作権表示](licenses/UPSTREAM_NOTICE.md) に保持しています。Sorae は元プロジェクトや音楽サービスの公式アプリではありません。

GNU GPL v3.0。詳細は [LICENSE](LICENSE)、[MAINTAINERS.md](MAINTAINERS.md)、`licenses/` を参照してください。
