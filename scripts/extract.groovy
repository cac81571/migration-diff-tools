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



// 移行前: Esam<機能名>-pages.xml を特定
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



// 移行前: pages.xml 内の view-id から xhtml を抽出して追記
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

def addedBeforeRelatives = new LinkedHashSet()
def appendBeforeOnce = { String relPath, String label ->
    String normRel = normSlashes(relPath ?: '')
    if (!normRel) {
        return false
    }
    if (addedBeforeRelatives.add(normRel)) {
        extractUiBridge.appendBeforeAdditionalRelative(normRel)
        if (label) {
            println "[extract][移行前] ${label} を対象パスに追記（相対）: ${normRel}"
        }
        return true
    }
    if (label) {
        println "[extract][移行前] ${label} は重複のため追記スキップ: ${normRel}"
    }
    return false
}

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

        appendBeforeOnce(relOut, 'xhtml')

    } else {

        println "[extract][移行前] xhtml はパス一覧に未ヒット: ${vidRaw}"

    }

}

// 移行前: execute / from-action から action 名を抽出して Java を追記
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

// 指定ファイル名（拡張子込み）に一致する絶対パスをインデックスから取得します。
def resolveAbsByFileName = { List<String> lines, String fileName ->
    return lines.find { line ->
        try {
            String base = Paths.get(line).fileName.toString()
            return base.equalsIgnoreCase(fileName)
        } catch (ignored) {
            return false
        }
    }
}

// Java の単純クラス名（拡張子なし）から、インデックス上の絶対パスを解決します。
def resolveBySimpleJavaName = { List<String> lines, String simpleName ->
    String javaFileName = "${simpleName}.java"
    return resolveAbsByFileName(lines, javaFileName)
}

// 単純クラス名（拡張子なし）を移行前対象へ追加します。未ヒット時はファイル名で追記します。
def appendBeforeBySimpleJavaName = { String simpleName, String label ->
    String javaFileName = "${simpleName}.java"
    String abs = resolveBySimpleJavaName(indexLines, simpleName)
    if (abs != null) {
        Path p = Paths.get(abs).normalize()
        String rel = normSlashes(projectRoot.relativize(p).toString())
        appendBeforeOnce(rel, label)
    } else {
        // 実在チェック不要: インデックス未ヒットでもファイル名をそのまま対象に追加
        appendBeforeOnce(javaFileName, label)
        println "[extract][移行前] ${label} はインデックス未ヒットのためファイル名で追記: ${javaFileName}"
    }
}

// 任意ファイル名（拡張子込み）を移行前対象へ追加します。未ヒット時はファイル名で追記します。
def appendBeforeByFileName = { String fileName, String label ->
    String abs = resolveAbsByFileName(indexLines, fileName)
    if (abs != null) {
        Path p = Paths.get(abs).normalize()
        String rel = normSlashes(projectRoot.relativize(p).toString())
        appendBeforeOnce(rel, label)
    } else {
        // 実在チェック不要: インデックス未ヒットでもファイル名をそのまま対象に追加
        appendBeforeOnce(fileName, label)
        println "[extract][移行前] ${label} はインデックス未ヒットのためファイル名で追記: ${fileName}"
    }
}

// 指定 Java をインデックス解決できた場合のみ読み込み、後続解析クロージャを実行します。
def parseJavaIfResolvable = { String simpleName, String skipReason, Closure onResolved ->
    String abs = resolveBySimpleJavaName(indexLines, simpleName)
    if (abs != null) {
        onResolved(Paths.get(abs).normalize())
    } else {
        println "[extract][移行前] ${skipReason}: ${simpleName}.java"
    }
}

// Java テキストから、指定サフィックスに一致する型名を重複除去して抽出します。
def extractTypeNamesBySuffixes = { String javaText, List<String> targetSuffixes ->
    def names = new LinkedHashSet()
    if (!javaText) {
        return names
    }
    def suffixPattern = targetSuffixes.collect { java.util.regex.Pattern.quote(it) }.join('|')

    def normalizeToSimpleType = { String raw ->
        String n = raw?.trim()
        if (!n) {
            return null
        }
        int dot = n.lastIndexOf('.')
        if (dot >= 0) {
            n = n.substring(dot + 1)
        }
        if (!(n ==~ /[A-Za-z_][A-Za-z0-9_]*/)) {
            return null
        }
        if (!targetSuffixes.any { s -> n.endsWith(s) }) {
            return null
        }
        if (!(n[0] ==~ /[A-Z]/)) {
            n = n.substring(0, 1).toUpperCase() + n.substring(1)
        }
        return n
    }

    def importMatcher = (javaText =~ /import\s+([A-Za-z0-9_$.]+(?:${suffixPattern}))\s*;/)
    while (importMatcher.find()) {
        String n = normalizeToSimpleType(importMatcher.group(1))
        if (n) {
            names.add(n)
        }
    }

    def upperTypeMatcher = (javaText =~ /\b([A-Z][A-Za-z0-9_]*(?:${suffixPattern}))\b/)
    while (upperTypeMatcher.find()) {
        String n = normalizeToSimpleType(upperTypeMatcher.group(1))
        if (n) {
            names.add(n)
        }
    }

    def beanLikeMatcher = (javaText =~ /\b([a-z][A-Za-z0-9_]*(?:${suffixPattern}))\b/)
    while (beanLikeMatcher.find()) {
        String n = normalizeToSimpleType(beanLikeMatcher.group(1))
        if (n) {
            names.add(n)
        }
    }
    return names
}

// Action/ActionBase から抽出する Service 系型名を返します。
def extractServiceLikeNames = { String javaText ->
    return extractTypeNamesBySuffixes(javaText, ['WebDto', 'ServiceInDto', 'ServiceOutDto', 'Service'])
}

// ServiceImpl から抽出する Logic 系型名を返します。
def extractLogicLikeNames = { String javaText ->
    return extractTypeNamesBySuffixes(javaText, ['LogicInDto', 'LogicOutDto', 'Logic'])
}

// LogicImpl から抽出する Dao 系型名を返します。
def extractDaoLikeNames = { String javaText ->
    return extractTypeNamesBySuffixes(javaText, ['Dao'])
}

// DaoImpl から抽出する SqlClient 系型名を返します。
def extractSqlClientLikeNames = { String javaText ->
    return extractTypeNamesBySuffixes(javaText, ['SqlClient'])
}

// DaoImpl を解析して SqlClient と Mapper.xml を移行前対象へ追加します。
def appendSqlClientsFromDaoImplJava = { Path daoImplPath, String daoImplJavaName ->
    String daoImplText = daoImplPath.toFile().getText('UTF-8')
    def sqlClientNames = extractSqlClientLikeNames(daoImplText)
    println "[extract][移行前] ${daoImplJavaName} から SqlClient 名 ${sqlClientNames.size()} 件（重複除去後）"
    for (String sqlClientName : sqlClientNames) {
        appendBeforeBySimpleJavaName(sqlClientName, "${daoImplJavaName} 由来 SqlClient")
        if (sqlClientName.endsWith('SqlClient')) {
            String mapperXmlName = "${sqlClientName.substring(0, sqlClientName.length() - 'SqlClient'.length())}Mapper.xml"
            appendBeforeByFileName(mapperXmlName, "${daoImplJavaName} 由来 Mapper.xml")
        }
    }
}

// LogicImpl を解析して Dao/DaoImpl（および DaoImpl 由来の SqlClient 連鎖）を追加します。
def appendDaosFromLogicImplJava = { Path logicImplPath, String logicImplJavaName ->
    String logicImplText = logicImplPath.toFile().getText('UTF-8')
    def daoNames = extractDaoLikeNames(logicImplText)
    println "[extract][移行前] ${logicImplJavaName} から Dao 名 ${daoNames.size()} 件（重複除去後）"
    for (String daoName : daoNames) {
        appendBeforeBySimpleJavaName(daoName, "${logicImplJavaName} 由来 Dao")
        if (daoName.endsWith('Dao')) {
            String daoImplName = "${daoName}Impl"
            appendBeforeBySimpleJavaName(daoImplName, "${logicImplJavaName} 由来 DaoImpl")
            parseJavaIfResolvable(daoImplName, "${logicImplJavaName} 由来 DaoImpl は未ヒットのため、SqlClient 解析はスキップ") { Path daoImplPathResolved ->
                appendSqlClientsFromDaoImplJava(daoImplPathResolved, "${daoImplName}.java")
            }
        }
    }
}

// ServiceImpl を解析して Logic/LogicImpl（および LogicImpl 由来の Dao 連鎖）を追加します。
def appendLogicsFromServiceImplJava = { Path serviceImplPath, String serviceImplJavaName ->
    String serviceImplText = serviceImplPath.toFile().getText('UTF-8')
    def logicNames = extractLogicLikeNames(serviceImplText)
    println "[extract][移行前] ${serviceImplJavaName} から Logic/LogicInDto/LogicOutDto/Dao 名 ${logicNames.size()} 件（重複除去後）"
    for (String logicName : logicNames) {
        appendBeforeBySimpleJavaName(logicName, "${serviceImplJavaName} 由来 Logic")
        if (logicName.endsWith('Logic')) {
            String logicImplName = "${logicName}Impl"
            appendBeforeBySimpleJavaName(logicImplName, "${serviceImplJavaName} 由来 LogicImpl")
            parseJavaIfResolvable(logicImplName, "${serviceImplJavaName} 由来 LogicImpl は未ヒットのため、Dao 解析はスキップ") { Path logicImplPathResolved ->
                appendDaosFromLogicImplJava(logicImplPathResolved, "${logicImplName}.java")
            }
        }
    }
}

// Action/ActionBase を解析して Service/ServiceImpl（および ServiceImpl 由来の Logic 連鎖）を追加します。
def appendServicesFromActionJava = { Path actionPath, String actionJavaName ->
    String actionText = actionPath.toFile().getText('UTF-8')
    def serviceNames = extractServiceLikeNames(actionText)
    println "[extract][移行前] ${actionJavaName} から WebDto/ServiceInDto/ServiceOutDto/Service 名 ${serviceNames.size()} 件（重複除去後）"
    for (String serviceName : serviceNames) {
        appendBeforeBySimpleJavaName(serviceName, "${actionJavaName} 由来 Service")
        if (serviceName.endsWith('Service')) {
            String implName = "${serviceName}Impl"
            appendBeforeBySimpleJavaName(implName, "${actionJavaName} 由来 ServiceImpl")
            parseJavaIfResolvable(implName, "${actionJavaName} 由来 ServiceImpl は未ヒットのため、Logic 解析はスキップ") { Path serviceImplPathResolved ->
                appendLogicsFromServiceImplJava(serviceImplPathResolved, "${implName}.java")
            }
        }
    }
}

for (String actionName : actionNames) {
    String head = capitalizeFirst(actionName)
    for (String actionJavaName : ["${head}.java", "${head}Base.java"]) {
        String actionSimpleName = actionJavaName.endsWith('.java') ? actionJavaName.substring(0, actionJavaName.length() - 5) : actionJavaName
        String actionAbs = resolveBySimpleJavaName(indexLines, actionSimpleName)
        if (actionAbs != null) {
            Path actionPath = Paths.get(actionAbs).normalize()
            String relAction = normSlashes(projectRoot.relativize(actionPath).toString())
            appendBeforeOnce(relAction, 'action')
            appendServicesFromActionJava(actionPath, actionJavaName)
        } else {
            appendBeforeBySimpleJavaName(actionSimpleName, 'action')
            println "[extract][移行前] action Java はパス一覧に未ヒットのため、ソース解析はスキップ: ${actionJavaName}"
        }
    }
}

// 移行後: Esam<機能名>.faces-config.xml を特定
Path afterProjectRoot = Paths.get((afterProjectPath ?: '').trim()).normalize().toAbsolutePath()
if (!Files.isDirectory(afterProjectRoot)) {
    throw new IllegalStateException("移行後プロジェクトがフォルダではありません: ${afterProjectRoot}")
}

Path afterIndexPath = Paths.get((afterProjectPathIndexFile ?: '').trim())
if (!Files.isRegularFile(afterIndexPath)) {
    throw new IllegalStateException("移行後パス一覧がありません: ${afterIndexPath}")
}

List<String> afterIndexLines = Files.readAllLines(afterIndexPath, StandardCharsets.UTF_8).collect { it.trim() }.findAll { !it.isEmpty() }
def findAbsByFileName = { List<String> lines, String fileName ->
    lines.find { line ->
        try {
            String base = Paths.get(line).fileName.toString()
            return base.equalsIgnoreCase(fileName)
        } catch (ignored) {
            return false
        }
    }
}

String afterFacesFileName = "Esam${feature}.faces-config.xml"
String afterFacesAbs = findAbsByFileName(afterIndexLines, afterFacesFileName)
if (afterFacesAbs == null) {
    println "[extract][移行後] パス一覧に未ヒット: ${afterFacesFileName}"
} else {
    Path facesPath = Paths.get(afterFacesAbs).normalize()
    String relFaces = normSlashes(afterProjectRoot.relativize(facesPath).toString())
    extractUiBridge.appendAfterAdditionalRelative(relFaces)
    println "[extract][移行後] faces-config を対象パスに追記（相対）: ${relFaces}"

    // 移行後: faces-config の from/to-view-id から xhtml を抽出して追記
    String facesText = facesPath.toFile().getText('UTF-8')
    def afterViewIds = new LinkedHashSet()
    def viewIdMatcher = (facesText =~ /<(?:from-view-id|to-view-id)>\s*(.*?)\s*<\/(?:from-view-id|to-view-id)>/)
    while (viewIdMatcher.find()) {
        String viewRaw = viewIdMatcher.group(1)?.trim()
        if (viewRaw && viewRaw.toLowerCase().endsWith('.xhtml')) {
            String key = normKey(viewRaw)
            if (key) {
                afterViewIds.add(key)
            }
        }
    }
    println "[extract][移行後] faces-config から xhtml view-id ${afterViewIds.size()} 件（重複除去後）"
    for (String key : afterViewIds) {
        String xhtmlAbs = afterIndexLines.find { line ->
            try {
                Path abs = Paths.get(line).normalize()
                String rel = normSlashes(afterProjectRoot.relativize(abs).toString())
                return rel.equalsIgnoreCase(key) || rel.endsWith('/' + key)
            } catch (ignored) {
                return false
            }
        }
        if (xhtmlAbs != null) {
            Path xhtmlPath = Paths.get(xhtmlAbs).normalize()
            String relXhtml = normSlashes(afterProjectRoot.relativize(xhtmlPath).toString())
            extractUiBridge.appendAfterAdditionalRelative(relXhtml)
            println "[extract][移行後] xhtml を対象パスに追記（相対）: ${relXhtml}"
        } else {
            println "[extract][移行後] xhtml はパス一覧に未ヒット: ${key}"
        }
    }

    // 移行後: faces-config の from-action から Bean 名を抽出して Java を追記
    def beanNames = new LinkedHashSet()
    def fromActionMatcher = (facesText =~ /<from-action>\s*#\{\s*([A-Za-z_][A-Za-z0-9_]*)\s*\.\s*[A-Za-z_][A-Za-z0-9_]*\s*}\s*<\/from-action>/)
    while (fromActionMatcher.find()) {
        String bean = fromActionMatcher.group(1)?.trim()
        if (bean) {
            beanNames.add(bean)
        }
    }
    println "[extract][移行後] faces-config から Bean 名 ${beanNames.size()} 件（重複除去後）"

    for (String beanName : beanNames) {
        String beanJava = "${capitalizeFirst(beanName)}.java"
        String beanAbs = findAbsByFileName(afterIndexLines, beanJava)
        if (beanAbs != null) {
            Path beanPath = Paths.get(beanAbs).normalize()
            String relBean = normSlashes(afterProjectRoot.relativize(beanPath).toString())
            extractUiBridge.appendAfterAdditionalRelative(relBean)
            println "[extract][移行後] Bean を対象パスに追記（相対）: ${relBean}"
        } else {
            println "[extract][移行後] Bean Java はパス一覧に未ヒット: ${beanJava}"
        }
    }
}



null

