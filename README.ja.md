# <img src="docs/brand/recora-icon.svg" width="160" height="160" vspace="14" alt="Recora logo"><br>Recora

**保存したものを、もう一度見つける。**

[Automology Labs](https://www.automologylabs.com) によるオープンソースプロジェクト

[English](README.md) | [Español](README.es.md) | [Français](README.fr.md) | [हिन्दी](README.hi.md) | 日本語 | [Português (Brasil)](README.pt-BR.md) | [简体中文](README.zh-CN.md)

[![Latest release](https://img.shields.io/badge/release-v0.8.8-0B7A6C?style=flat-square)](https://github.com/AutomologyLabs/Recora/releases/latest)
[![CI](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml/badge.svg?branch=main&style=flat-square)](https://github.com/AutomologyLabs/Recora/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-GPL--3.0-0070BA?style=flat-square)](LICENSE)

## Recora とは

Recora は、スマホに保存したものを 1 つの検索できるライブラリにまとめる Android アプリです。スクリーンショットと写真は自動で取り込み、音声メモ・テキストメモ・ブックマーク・ファイルは共有シートから受け取ります。デバイス上の AI が各アイテムを説明してオフライン検索用にインデックスするので、保存から時間が経っても内容で探せます。

データは端末の外に出ません。アカウントもクラウドバックエンドも API キーもありません。ネットワークを使うのは 2 つだけです。要求したときにオンデバイスモデルをダウンロードすることと、ブックマークしたページのタイトルを読むことです。[ADR-009](docs/architecture/decisions/ADR-009-local-only-ai.md) を参照してください。

| 分野 | Recora の扱い |
| --- | --- |
| **取り込み** | スクリーンショットと写真の自動インデックス化に加え、共有シートで他のすべてを受け取ります。複数画像の取り込みはまとめることも別々にすることもできます。 |
| **理解** | 端末上の OCR(ML Kit)、画像ラベル(ML Kit)、音声認識(Vosk)、テキストのエンリッチメント(LiteRT-LM)が各アイテムを説明します。 |
| **検索** | レキシカルとセマンティックを組み合わせたハイブリッド検索。オフラインで動き、結果は元のファイルにつながります。 |
| **プライバシー** | すべての処理は端末内で行われます。削除した項目は 30 日間ゴミ箱に残ります。 |
| **画面** | タイムラインズームとピンチで密度を変えられるギャラリー、ナビゲーションドロワー、詳細ビューア、ホーム画面ウィジェット、タップ時の触覚フィードバック。 |
| **言語** | 英語、スペイン語、フランス語、ヒンディー語、日本語、ブラジルポルトガル語、簡体字中国語。 |

## 主な特徴

- **ローカルファースト。** すべてのメモリは端末に残り、検索はネットワークなしで動きます。
- **デバイス上の AI。** エンリッチメント、OCR、ラベル付け、文字起こしはすべてローカルで実行されます(LiteRT-LM、ML Kit、MediaPipe、Vosk)。モデルは APK に含めず、検証済みダイジェスト付きでダウンロードします。
- **ハイブリッド検索。** レキシカル索引とセマンティック索引を組み合わせるので、正確な語でも意味でもアイテムが見つかります。
- **原本が正。** ラベルや要約などの派生データは作り直せます。元のファイルが書き変わることはありません。
- **7 言語対応。** 画面に表示する文字列はすべて 7 ロケールで提供します。

## インストール

Recora には Android 15 以降が必要です。

[最新リリース](https://github.com/AutomologyLabs/Recora/releases/latest)から APK をダウンロードしてインストールしてください。初回起動時に写真の権限を許可するとスクリーンショットがインデックスされ、設定からオンデバイスモデルをダウンロードできます。

ソースからビルドする場合:

```
git clone https://github.com/AutomologyLabs/Recora.git
cd Recora
./gradlew :app:assembleDebug
```

ビルドには JDK 27(Temurin 推奨)と、プラットフォーム `android-37.2` を含む Android SDK が必要です。Gradle はラッパーで動くので別途インストールは不要です。API キーやバックエンドの設定はありません。

## 使い方

| 操作 | 場所 |
| --- | --- |
| 保存する | どのアプリからでも Recora に共有します。スクリーンショットや写真はカメラフォルダに置くだけでも構いません。 |
| 探す | ギャラリーまたはホーム画面ウィジェットから検索します。フィルタで種類と日付を絞れます。 |
| 説明のされ方を変える | 設定にエンリッチメントのプロンプトとモデルの操作があります。 |
| 消す | 削除するとアイテムはゴミ箱へ移り、30 日間そこに残ります。 |

## ドキュメント

- [アーキテクチャ](docs/architecture/architecture.md): モジュールの境界と依存のルール
- [データモデル](docs/architecture/data-model.md): Room スキーマと、コンテンツと派生データの関係
- [デバイス上の AI](docs/architecture/on-device-ai.md): ローカルモデルのスタックとモデルの配信方法
- [決定記録](docs/architecture/decisions/): 製品の境界、検索設計、データの所有権、ローカル専用 AI ポリシーに関する 9 件の ADR
- [ベンチマーク手法](docs/benchmark/methodology.md): 検索品質の測り方
- [実装状況](docs/development/IMPLEMENTATION_STATE.md): リリース済みのものと進行中のもの

## コントリビューション

バグ報告とプルリクエストを歓迎します。[CONTRIBUTING.md](CONTRIBUTING.md) にツールチェーン、テストコマンド、変更が守るべきルール(7 ロケール全体での文字列の一致を含む)を書いています。

## ライセンス

Recora は [GNU GPL v3](LICENSE) で提供されます。このプロジェクトには、第三者の MIT ライセンスのソースコードに由来する Android 実装が含まれます。帰属と同梱ライブラリのライセンスについては [NOTICE](NOTICE) を参照してください。

Copyright © 2026 [Automology Labs](https://www.automologylabs.com). 第三者のコードとライブラリには、それぞれのライセンスが適用されます。
