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

String beforePathRaw = (beforeDiffFolder ?: '').trim()
String afterPathRaw = (afterDiffFolder ?: '').trim()
String fileNameTemplate = (diffFileNameForFileDiff ?: '').trim()

String beforeFileBase = ''
if (beforePathRaw) {
    Path beforePath = Path.of(beforePathRaw).normalize()
    String name = beforePath.getFileName()?.toString() ?: ''
    int dot = name.lastIndexOf('.')
    beforeFileBase = (dot > 0) ? name.substring(0, dot) : name
}
String resolvedName = fileNameTemplate.replace('${beforeFileBase}', beforeFileBase)

Path left = Path.of(afterPathRaw ?: '', resolvedName ?: '').normalize()
Path right = Path.of(beforePathRaw ?: '', resolvedName ?: '').normalize()

println "[fileDiff] WinMerge を起動します:"
println "  left : ${left}"
println "  right: ${right}"
if (fileNameTemplate) {
    println "  template: ${fileNameTemplate} -> ${resolvedName}"
}

new ProcessBuilder(wm, left.toString(), right.toString()).inheritIO().start()

null
