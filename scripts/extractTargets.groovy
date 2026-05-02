/**
 * 「収集」ボタンから実行されます。
 * UI の値はそのまま変数としてバインドされています（例: afterFeatureName, afterProjectPath）。
 *
 * 実装のヒント:
 * - afterFeatureName / afterProjectPath を基にファイル一覧を検索し、afterTargetFilePaths へ書き戻す場合は
 *   Swing 側で JTextArea を更新するフックが必要です（現状はログのみ）。
 */

println "[extractTargets] 機能名=${afterFeatureName ?: ''}"
println "  afterProjectPath=${afterProjectPath ?: ''}"
println "  beforeProjectPathIndexFile=${beforeProjectPathIndexFile ?: ''}"
println "  afterProjectPathIndexFile=${afterProjectPathIndexFile ?: ''}"

null
