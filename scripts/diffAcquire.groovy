/**
 * 「DIFF取得」ボタンから実行されます。
 * WinMerge を CLI で起動し、HTML レポートを出力します。
 */

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

String wm = (winMergePath ?: '').trim()
if (!wm) {
    println '[diffAcquire] WinMergeパスが空です。'
    return null
}

String leftRaw = (afterDiffFolder ?: '').trim()
String rightRaw = (beforeDiffFolder ?: '').trim()
if (!leftRaw || !rightRaw) {
    println '[diffAcquire] DIFF対象パス（移行後／移行前）のどちらかが空です。'
    return null
}

Path left = Paths.get(leftRaw).normalize().toAbsolutePath()
Path right = Paths.get(rightRaw).normalize().toAbsolutePath()
if (!Files.exists(left) || !Files.exists(right)) {
    println "[diffAcquire] DIFF対象が存在しません。left=${left}, right=${right}"
    return null
}

String nameTemplate = (diffFileName ?: '').trim()
String beforeFileBase = ''
if (Files.isRegularFile(right)) {
    String n = right.getFileName()?.toString() ?: ''
    int dot = n.lastIndexOf('.')
    beforeFileBase = (dot > 0) ? n.substring(0, dot) : n
}
String baseName = nameTemplate.replace('${beforeFileBase}', beforeFileBase).trim()
if (!baseName) {
    baseName = 'diff-report'
}
if (!baseName.toLowerCase().endsWith('.html')) {
    baseName = baseName + '.html'
}

Path outDir = Paths.get((diffOutputFolder ?: '').trim()).normalize().toAbsolutePath()
Files.createDirectories(outDir)
Path report = outDir.resolve(baseName).normalize()
Path reportParent = report.getParent()
if (reportParent != null) {
    Files.createDirectories(reportParent)
}

List<String> cmd = [wm, '/noninteractive', '/minimize', '/r']
cmd << '/or'
cmd << report.toString()
cmd << left.toString()
cmd << right.toString()

println "[diffAcquire] コマンド: ${cmd.join(' ')}"
println "[diffAcquire] report: ${report}"

new ProcessBuilder(cmd).inheritIO().start()

null
