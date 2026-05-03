/**
 * 「コピー」ボタンから実行されます。
 * コピー元パス（移行前／移行後）を各コピー先フォルダへ、相対階層を維持してコピーします。
 * コピー後、コピー先フォルダを走査して「コピー先パス」に相対パスを表示します（パス順ソート）。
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

if (!binding.hasVariable('collectUi')) {
    throw new IllegalStateException('collectUi バインドがありません')
}
def collectUi = binding.getVariable('collectUi')
if (collectUi == null) {
    throw new IllegalStateException('collectUi が null です')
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
        println "[copy][${label}] コピー: ${src} -> ${dst}"
    }
    return copied
}

/** コピー先フォルダ配下の通常ファイルを走査し、ルートからの相対パス一覧をソートして返す */
def listSortedRelPathsUnder = { Path root ->
    List<String> rels = []
    if (!Files.isDirectory(root)) {
        return rels
    }
    Files.walk(root).withCloseable { stream ->
        stream.forEach { Path p ->
            if (Files.isRegularFile(p)) {
                rels.add(norm(root.relativize(p.normalize()).toString()))
            }
        }
    }
    rels.sort(String.CASE_INSENSITIVE_ORDER)
    return rels
}

Path beforeRoot = Paths.get((beforeProjectPath ?: '').trim()).normalize().toAbsolutePath()
Path beforeDestRoot = Paths.get((beforeCopyDestPath ?: '').trim()).normalize().toAbsolutePath()
Path afterRoot = Paths.get((afterProjectPath ?: '').trim()).normalize().toAbsolutePath()
Path afterDestRoot = Paths.get((afterCopyDestPath ?: '').trim()).normalize().toAbsolutePath()

int beforeCopied = copySide("移行前", beforeRoot, beforeDestRoot, beforeTargetFilePaths ?: '')
List<String> beforeListed = listSortedRelPathsUnder(beforeDestRoot)
copyUi.setBeforeCopyDestPaths(beforeListed)
println "[copy][移行前] コピー先パス表示（フォルダ走査・ソート）: ${beforeListed.size()} 件"

int afterCopied = copySide("移行後", afterRoot, afterDestRoot, afterTargetFilePaths ?: '')
List<String> afterListed = listSortedRelPathsUnder(afterDestRoot)
copyUi.setAfterCopyDestPaths(afterListed)
println "[copy][移行後] コピー先パス表示（フォルダ走査・ソート）: ${afterListed.size()} 件"

collectUi.sortCopySourceTablesByPath()
println '[copy] コピー元パスをファイルパス順にソートしました'

println "[copy] 完了: 移行前 ${beforeCopied} 件, 移行後 ${afterCopied} 件"

null
