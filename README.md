# migration-diff-tools

移行前／移行後のプロジェクトパス・コピー先一覧・DIFF 出力などをまとめて扱う **Swing デスクトップツール**です。FlatLaf ベースの UI と、収集・コピー・抽出・DIFF 取得などの処理から Groovy スクリプトを呼び出せます。

## 動作環境

- **Java 17** 以上
- **Apache Maven 3.x**

## ビルドと起動

コンパイル後に実行してください（`exec:java` だけだと古い `target/classes` が残る場合があるため、`compile` とセットが安全です）。

```bash
mvn compile exec:java
```

プロファイルで既定ゴールをまとめる場合:

```bash
mvn -Prun-app
```

成果物一式（依存 JAR を `lib/` にコピーした runnable JAR の用意）:

```bash
mvn package
java -jar target/migration-diff-tools-1.0-SNAPSHOT.jar
```

メインクラス: `jp.example.migrationdiff.MigrationDiffToolApp`

## ユーザデータの保存場所

ウィンドウ入力値などは次のディレクトリ配下に保存されます。

| OS | パス |
|----|------|
| Windows | `%USERPROFILE%\migration-diff-tools\` |
| その他 | `~/migration-diff-tools/` |

代表ファイル:

| ファイル | 内容 |
|----------|------|
| `ui-state.xml` | テキストフィールド・分割ペイン比率・DIFF パス形状モードなど |
| `before-copy-dest-diff-filename-rules.csv` | 移行前コピー先行に応じた DIFF ファイル名／移行後行選択などのルール（下記） |

クラスパス同梱の CSV／プロパティより、上記ユーザディレクトリのファイルが **優先** されます。

## 設定ファイル（リソース／上書き）

リポジトリ内の既定ファイル（必要に応じてユーザディレクトリへコピーして編集）:

| リソース | 説明 |
|----------|------|
| [`before-copy-dest-diff-filename-rules.csv`](src/main/resources/before-copy-dest-diff-filename-rules.csv) | 移行前コピー先テーブル向けルール（列仕様は下記） |
| [`copy-dest-filter-presets.csv`](src/main/resources/copy-dest-filter-presets.csv) | コピー先一覧のフィルタプリセット |
| [`diff-file-names.properties`](src/main/resources/diff-file-names.properties) | DIFF ファイル名コンボの候補 |
| [`extract-scripts.properties`](src/main/resources/extract-scripts.properties) | 抽出スクリプトの候補 |

## `before-copy-dest-diff-filename-rules.csv` の列

UTF-8。`#` 始まりはコメント。先頭がヘッダー行と認識される行はスキップできます。

| 列 | 意味 |
|----|------|
| **第1列** | `ファイル` / `フォルダ`（または `FILE` / `FOLDER`）。ルール種別および **DIFF 対象パスの形状** に関わるフラグとしても参照されます（詳細は「DIFF 対象パスの形状」）。 |
| **第2列** | マッチパターン。`* ? [` や `{}` を含む場合は glob（Java `PathMatcher`）、それ以外は大文字小文字無視の完全一致。**ファイル名列とフォルダ列の両方** を試し、どちらかが一致すればヒットします。 |
| **第3列** | DIFF ファイル名テンプレート。`${beforeFileBase}`、`${replace(beforeFileBase,"old","new")}` など（CSV 内の `"` は `""` でエスケープ）。 |
| **第4列（任意）** | 移行後「コピー先」テーブルの **行選択用** の検索語（同様に `${...}` 展開）。各行のファイル名／フォルダの **両方** と照合します。空またはヒットなしのときは移行後の選択は変えません。 |

ルールは **上から順に** 評価し、最初に一致した行が DIFF ファイル名コンボなどに使われます。

## DIFF 対象パスの形状（移行前／移行後の連動）

移行前 DIFF ラベル横の **「ファイル」「フォルダ」** は、ある種のモードとフォールバック用の既定形状を切り替えます。

1. **移行前コピー先テーブルを操作したあと（CSV 優先モード）**  
   - **移行前の現在選択行だけ** でルール CSV に `findFirstMatch` します。  
   - **一致したルールの第1列**（ファイル／フォルダ）を、**移行前・移行後の両方の DIFF 対象パス** にそのまま共通適用します。  
   - どのルールにも当たらない場合は、ボタンで選んだ「ファイル」（ファイル名＋フォルダ）／「フォルダ」（フォルダ列のみ）にフォールバックします。

2. **「ファイル」または「フォルダ」ボタンを押したあと（ボタン優先モード）**  
   - CSV の第1列は参照せず、**両方の DIFF 対象** をボタンの意味どおりに組み立てます。

この優先モードは `ui-state.xml` の `diff.pathShapeMode`（`buttons` / `csvBefore`）として保存されます。キーが無い既存状態では `buttons` とみなします。

## デバッグ

ルール評価のログを標準出力ではなくアプリ内ログへ出す場合（既定は有効）:

```bash
java -Dmigration-diff-tools.debugBeforeCopyDiffRules=false -jar ...
```

## クラス構成（概要）

パッケージはすべて `jp.example.migrationdiff` です（標準ライブラリの Swing 型は省略または親のみ記載）。

```mermaid
flowchart TB
  App["MigrationDiffToolApp"]
  Frame["MigrationDiffToolFrame"]
  JFrame["JFrame"]

  App -->|"main で生成"| Frame
  Frame -->|"extends"| JFrame

  Frame --> CfgHead["設定/ルール"]
  Frame --> UiHead["UIブリッジ"]
  Frame --> SvcHead["サービス/実行"]

  CfgHead --> DiffName["DiffFileNameConfig"]
  DiffName --> ExtractScript["ExtractScriptConfig"]
  ExtractScript --> Preset["CopyDestFilterPresetConfig"]
  Preset --> RuleCsv["BeforeCopyDestDiffFileNameRulesConfig"]
  RuleCsv --> State["UiStateStore"]

  UiHead --> CopyBridge["CopyUiBridge"]
  CopyBridge --> CollectBridge["CollectUiBridge"]
  CollectBridge --> ExtractBridge["ExtractUiBridge"]
  ExtractBridge --> Placeholder["PlaceholderTextField -> JTextField"]

  SvcHead --> CollectCopy["CollectCopyClearService"]
  CollectCopy --> DiffAcquire["DiffAcquireService"]
  DiffAcquire --> Groovy["GroovyScriptRunner"]
  Groovy --> PathGrid["PathGridTables"]
  PathGrid --> Index["ProjectPathIndex"]

  CollectCopy -.-> CollectBridge
  CollectCopy -.-> CopyBridge
  CollectCopy -.-> PathGrid
  CopyBridge -.-> PathGrid
  CollectBridge -.-> PathGrid
```

補足:

- **`MigrationDiffToolFrame`** 内に `Icon` 実装のプライベートクラス（フォルダ形アイコン）など UI 用の入れ子型がありますが、上図では省略しています。
- **`BeforeCopyDestDiffFileNameRulesConfig`** には `Rule` レコード・`RowKind` 列挙などがあります。
- **`GroovyScriptRunner.RunOutcome`** はスクリプト実行結果の値オブジェクトです。

## ライセンス・構成

本リポジトリにライセンスファイルが無い場合は、利用条件はリポジトリ所有者に従ってください。

- **UI**: FlatLaf / Swing  
- **スクリプト**: Apache Groovy  
