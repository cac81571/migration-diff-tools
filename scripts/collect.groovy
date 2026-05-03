/**
 * 「収集」ボタンから実行されます。
 * 移行前／移行後の対象パス（テキスト）をチェックし、存在するファイルのみコピー元パスへ追記します。
 */

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

if (!binding.hasVariable('collectUi')) {
    throw new IllegalStateException('collectUi バインドがありません')
}
def collectUi = binding.getVariable('collectUi')
if (collectUi == null) {
    throw new IllegalStateException('collectUi が null です')
}

collectUi.clearCopySourceTables()
println '[collect] コピー元パステーブルをクリアしました'

def norm = { String s -> s.replace('\\', '/').trim() }
def toLines = { String text ->
    if (text == null || text.trim().isEmpty()) {
        return []
    }
    return text.split("\\R").collect { it.trim() }.findAll { !it.isEmpty() }
}
def resolveCandidate = { Path root, String raw ->
    Path p = Paths.get(raw)
    return p.isAbsolute() ? p.normalize() : root.resolve(raw).normalize()
}
def toUiPath = { Path root, Path abs ->
    try {
        return norm(root.relativize(abs).toString())
    } catch (ignored) {
        return norm(abs.toString())
    }
}
def fileNameOf = { String raw ->
    try {
        Path p = Paths.get(raw)
        Path fn = p.getFileName()
        return fn == null ? "" : fn.toString()
    } catch (ignored) {
        String s = norm(raw)
        int pos = s.lastIndexOf('/')
        return pos >= 0 ? s.substring(pos + 1) : s
    }
}
def buildFilePathList = { Path root ->
    List<Path> list = []
    Files.walk(root).withCloseable { stream ->
        stream.forEach { Path p ->
            if (Files.isRegularFile(p)) {
                list.add(p.normalize())
            }
        }
    }
    return list
}
def findByFileName = { List<Path> list, String fileName ->
    if (fileName == null || fileName.trim().isEmpty()) {
        return null
    }
    return list.find { Path p ->
        try {
            return p.getFileName().toString().equalsIgnoreCase(fileName)
        } catch (ignored) {
            return false
        }
    }
}

Path beforeRoot = Paths.get((beforeProjectPath ?: '').trim()).normalize().toAbsolutePath()
Path afterRoot = Paths.get((afterProjectPath ?: '').trim()).normalize().toAbsolutePath()
if (!Files.isDirectory(beforeRoot)) {
    throw new IllegalStateException("移行前プロジェクトがフォルダではありません: ${beforeRoot}")
}
if (!Files.isDirectory(afterRoot)) {
    throw new IllegalStateException("移行後プロジェクトがフォルダではありません: ${afterRoot}")
}

List<Path> beforeFilePathList = buildFilePathList(beforeRoot)
List<Path> afterFilePathList = buildFilePathList(afterRoot)

int beforeAdded = 0
for (String raw : toLines(beforeAdditionalFiles ?: '')) {
    Path candidate = resolveCandidate(beforeRoot, raw)
    if (Files.isRegularFile(candidate)) {
        collectUi.appendBeforeCopySourceRelative(toUiPath(beforeRoot, candidate))
        beforeAdded++
    } else {
        String name = fileNameOf(raw)
        Path hit = findByFileName(beforeFilePathList, name)
        if (hit != null && Files.isRegularFile(hit)) {
            collectUi.appendBeforeCopySourceRelative(toUiPath(beforeRoot, hit))
            beforeAdded++
            println "[collect][移行前] 未存在のためファイル名検索で補完: ${raw} -> ${toUiPath(beforeRoot, hit)}"
        } else {
            println "[collect][移行前] 未存在かつファイル名検索も未ヒット: ${raw}"
        }
    }
}

int afterAdded = 0
for (String raw : toLines(afterAdditionalFiles ?: '')) {
    Path candidate = resolveCandidate(afterRoot, raw)
    if (Files.isRegularFile(candidate)) {
        collectUi.appendAfterCopySourceRelative(toUiPath(afterRoot, candidate))
        afterAdded++
    } else {
        String name = fileNameOf(raw)
        Path hit = findByFileName(afterFilePathList, name)
        if (hit != null && Files.isRegularFile(hit)) {
            collectUi.appendAfterCopySourceRelative(toUiPath(afterRoot, hit))
            afterAdded++
            println "[collect][移行後] 未存在のためファイル名検索で補完: ${raw} -> ${toUiPath(afterRoot, hit)}"
        } else {
            println "[collect][移行後] 未存在かつファイル名検索も未ヒット: ${raw}"
        }
    }
}

println "[collect] 収集完了: 移行前 ${beforeAdded} 件, 移行後 ${afterAdded} 件 をコピー元パスへ追加"

collectUi.sortCopySourceTablesByPath()
println '[collect] コピー元パスをファイルパス順にソートしました'

null
