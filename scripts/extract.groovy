/**

 * 「抽出」ボタンから実行されます。

 * 実行前に UI が各プロジェクト直下を走査し、ファイルパス一覧を

 * ~/migration-diff-tools/path-index/<フォルダ絶対パスのSHA-256(hex)> に書き出します。

 * Groovy では beforeProjectPathIndexFile / afterProjectPathIndexFile でそのパスを参照できます。

 *

 * 移行前: Esam + 機能名 + "-pages.xml" を一覧から検索し、見つからなければログ出力のうえ中断。

 * xhtml は pages.xml の view-id を収集（重複除去）し、一覧に存在するファイルのみ移行前対象パスへ追記。

 */



import java.nio.charset.StandardCharsets

import java.nio.file.Files

import java.nio.file.Path

import java.nio.file.Paths



println "[extract] 移行前プロジェクト=${beforeProjectPath ?: ''}"

println "[extract] 移行前パス一覧ファイル=${beforeProjectPathIndexFile ?: ''}"

println "[extract] 移行後プロジェクト=${afterProjectPath ?: ''}"

println "[extract] 移行後パス一覧ファイル=${afterProjectPathIndexFile ?: ''}"

println "[extract] 移行後 コピー元パス（現在の入力・抽出では未変更）:"

println(afterTargetFilePaths ?: '(空)')



def feature = (afterFeatureName ?: '').trim()

if (!feature) {

    throw new IllegalStateException('機能名が空です')

}



if (!binding.hasVariable('extractUi')) {

    throw new IllegalStateException('extractUi バインドがありません')

}

def extractUiBridge = binding.getVariable('extractUi')

if (extractUiBridge == null) {

    throw new IllegalStateException('extractUi が null です')

}



Path projectRoot = Paths.get((beforeProjectPath ?: '').trim()).normalize().toAbsolutePath()

if (!Files.isDirectory(projectRoot)) {

    throw new IllegalStateException("移行前プロジェクトがフォルダではありません: ${projectRoot}")

}



Path indexPath = Paths.get((beforeProjectPathIndexFile ?: '').trim())

if (!Files.isRegularFile(indexPath)) {

    throw new IllegalStateException("移行前パス一覧がありません: ${indexPath}")

}



List<String> indexLines = Files.readAllLines(indexPath, StandardCharsets.UTF_8).collect { it.trim() }.findAll { !it.isEmpty() }



String pagesFileName = "Esam${feature}-pages.xml"

String pagesAbs = indexLines.find { line ->

    try {

        String base = Paths.get(line).fileName.toString()

        return base.equalsIgnoreCase(pagesFileName)

    } catch (ignored) {

        return false

    }

}



if (pagesAbs == null) {

    println "[extract][移行前] ${pagesFileName} をパス一覧から見つけられません。処理を中断します。"

    throw new IllegalStateException("移行前: ${pagesFileName} が見つかりません")

}



Path pagesPath = Paths.get(pagesAbs).normalize()

String relPages = projectRoot.relativize(pagesPath).toString().replace('\\', '/')

extractUiBridge.appendBeforeAdditionalRelative(relPages)

println "[extract][移行前] pages.xml を対象パスに追記（相対）: ${relPages}"



String pagesText = pagesPath.toFile().getText('UTF-8')

def viewIds = new LinkedHashSet()

def matcher = (pagesText =~ /view-id\s*=\s*"([^"]*)"/)

while (matcher.find()) {

    String v = matcher.group(1).trim()

    if (v) {

        viewIds.add(v)

    }

}



def xhtmlIds = viewIds.findAll { String vid -> vid.toLowerCase().endsWith('.xhtml') }

println "[extract][移行前] pages.xml から xhtml view-id ${xhtmlIds.size()} 件（重複除去後）"



def normSlashes = { String s -> s.replace('\\', '/').trim() }

def normKey = { String vid ->

    String v = normSlashes(vid)

    if (v.startsWith('/')) {

        v = v.substring(1)

    }

    return v

}



for (String vidRaw : xhtmlIds) {

    String key = normKey(vidRaw)

    if (!key) {

        continue

    }

    String hitLine = indexLines.find { line ->

        try {

            Path abs = Paths.get(line).normalize()

            String rel = normSlashes(projectRoot.relativize(abs).toString())

            return rel.equalsIgnoreCase(key) || rel.endsWith('/' + key)

        } catch (ignored) {

            return false

        }

    }

    if (hitLine != null) {

        Path hitPath = Paths.get(hitLine).normalize()

        String relOut = normSlashes(projectRoot.relativize(hitPath).toString())

        extractUiBridge.appendBeforeAdditionalRelative(relOut)

        println "[extract][移行前] xhtml を対象パスに追記（相対）: ${relOut}"

    } else {

        println "[extract][移行前] xhtml はパス一覧に未ヒット: ${vidRaw}"

    }

}

def actionNames = new LinkedHashSet()
def actionPattern = ~/(?:execute|from-action)\s*=\s*"\s*#\{\s*([A-Za-z_][A-Za-z0-9_]*)\s*\.\s*[A-Za-z_][A-Za-z0-9_]*\s*}"/
def actionMatcher = (pagesText =~ actionPattern)
while (actionMatcher.find()) {
    String action = actionMatcher.group(1)?.trim()
    if (action) {
        actionNames.add(action)
    }
}

println "[extract][移行前] pages.xml から action 名 ${actionNames.size()} 件（重複除去後）"

def capitalizeFirst = { String s ->
    if (!s) {
        return s
    }
    if (s.length() == 1) {
        return s.toUpperCase()
    }
    return s.substring(0, 1).toUpperCase() + s.substring(1)
}

for (String actionName : actionNames) {
    String head = capitalizeFirst(actionName)
    for (String actionJavaName : ["${head}.java", "${head}Base.java"]) {
        String actionAbs = indexLines.find { line ->
            try {
                String base = Paths.get(line).fileName.toString()
                return base.equalsIgnoreCase(actionJavaName)
            } catch (ignored) {
                return false
            }
        }
        if (actionAbs != null) {
            Path actionPath = Paths.get(actionAbs).normalize()
            String relAction = normSlashes(projectRoot.relativize(actionPath).toString())
            extractUiBridge.appendBeforeAdditionalRelative(relAction)
            println "[extract][移行前] action を対象パスに追記（相対）: ${relAction}"
        } else {
            println "[extract][移行前] action Java はパス一覧に未ヒット: ${actionJavaName}"
        }
    }
}



null

