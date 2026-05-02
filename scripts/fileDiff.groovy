/**
 * 「ファイルDIFF」ボタンから実行されます。
 * WinMerge で単一ファイル同士を比較する例です。
 */

import java.nio.file.Path

String wm = winMergePath?.trim()
if (!wm) {
    println '[fileDiff] WinMergeパスが空です。左ペインの WinMergeパス を設定してください。'
    return null
}

Path left = Path.of(afterDiffFolder ?: '', diffFileNameForFileDiff ?: '').normalize()
Path right = Path.of(beforeDiffFolder ?: '', diffFileNameForFileDiff ?: '').normalize()

println "[fileDiff] WinMerge を起動します:"
println "  left : ${left}"
println "  right: ${right}"

new ProcessBuilder(wm, left.toString(), right.toString()).inheritIO().start()

null
