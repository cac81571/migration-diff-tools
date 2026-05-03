/**
 * 「コピー」ボタンから実行されます。
 * コピー元パス（移行前／移行後）を各コピー先フォルダへ、相対階層を維持してコピーします。
 * コピー成功したファイルは「コピー先パス」へ追記します。
 */

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption

if (!binding.hasVariable('copyUi')) {
    throw new IllegalStateException('copyUi バインドがありません')
}
def copyUi = binding.getVariable('copyUi')
if (copyUi == null) {
    throw new IllegalStateException('copyUi が null です')
}

copyUi.clearCopyDestTables()
println '[copy] コピー先パステーブルをクリアしました'

def norm = { String s -> s.replace('\\', '/').trim() }
def toLines = { String text ->
    if (text == null || text.trim().isEmpty()) {
        return []
    }
    return text.split("\\R").collect { it.trim() }.findAll { !it.isEmpty() }
}
def resolveSource = { Path projectRoot, String raw ->
    Path p = Paths.get(raw)
    return p.isAbsolute() ? p.normalize() : projectRoot.resolve(raw).normalize()
}
def relativeFromRoot = { Path root, Path src ->
    try {
        return root.relativize(src).normalize()
    } catch (ignored) {
        return src.getFileName()
    }
}
def clearDirectory = { Path dir ->
    if (!Files.exists(dir)) {
        Files.createDirectories(dir)
        return
    }
    if (!Files.isDirectory(dir)) {
        throw new IllegalStateException("コピー先がフォルダではありません: ${dir}")
    }
    List<Path> targets = []
    Files.walk(dir).withCloseable { stream ->
        stream.forEach { Path p ->
            if (!p.equals(dir)) {
                targets.add(p)
            }
        }
    }
    targets.sort { a, b -> b.getNameCount() <=> a.getNameCount() }
    for (Path p : targets) {
        Files.deleteIfExists(p)
    }
}

def copySide = { String label, Path projectRoot, Path copyDestRoot, String sourceMultiline ->
    if (!Files.isDirectory(projectRoot)) {
        throw new IllegalStateException("${label}プロジェクトがフォルダではありません: ${projectRoot}")
    }
    clearDirectory(copyDestRoot)
    println "[copy][${label}] コピー先フォルダを空にしました: ${copyDestRoot}"
    int copied = 0
    List<String> orderedDestRels = []
    for (String raw : toLines(sourceMultiline)) {
        Path src = resolveSource(projectRoot, raw)
        if (!Files.isRegularFile(src)) {
            println "[copy][${label}] コピー元が未存在のためスキップ: ${raw}"
            continue
        }
        Path rel = relativeFromRoot(projectRoot, src)
        Path dst = copyDestRoot.resolve(rel).normalize()
        Path parent = dst.getParent()
        if (parent != null) {
            Files.createDirectories(parent)
        }
        Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
        copied++
        orderedDestRels.add(norm(rel.toString()))
        println "[copy][${label}] コピー: ${src} -> ${dst}"
    }
    println "[copy][${label}] コピー先パス設定（コピー元と同じ順）: ${orderedDestRels.size()} 件"
    return [copied, orderedDestRels]
}

Path beforeRoot = Paths.get((beforeProjectPath ?: '').trim()).normalize().toAbsolutePath()
Path beforeDestRoot = Paths.get((beforeCopyDestPath ?: '').trim()).normalize().toAbsolutePath()
Path afterRoot = Paths.get((afterProjectPath ?: '').trim()).normalize().toAbsolutePath()
Path afterDestRoot = Paths.get((afterCopyDestPath ?: '').trim()).normalize().toAbsolutePath()

def beforeOut = copySide("移行前", beforeRoot, beforeDestRoot, beforeTargetFilePaths ?: '')
copyUi.setBeforeCopyDestPaths((List) beforeOut[1])

def afterOut = copySide("移行後", afterRoot, afterDestRoot, afterTargetFilePaths ?: '')
copyUi.setAfterCopyDestPaths((List) afterOut[1])

println "[copy] 完了: 移行前 ${beforeOut[0]} 件, 移行後 ${afterOut[0]} 件"

null
