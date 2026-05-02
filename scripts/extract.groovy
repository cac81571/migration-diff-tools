/**
 * 「抽出」ボタンから実行されます。
 */

println "[extract] 移行前プロジェクト=${beforeProjectPath ?: ''}"
println "[extract] 移行後プロジェクト=${afterProjectPath ?: ''}"
println "[extract] 移行後 対象ファイルパス（現在の入力）:"
println(afterTargetFilePaths ?: '(空)')

null
