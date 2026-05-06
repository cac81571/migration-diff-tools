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
import groovy.xml.XmlSlurper
import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.type.ClassOrInterfaceType
/** パス表記を URL 風スラッシュに正規化します。 */
String normSlashes(String s) {
    return s.replace('\\', '/').trim()
}
/** pages.xml / faces-config の view-id をインデックス照合用キーに正規化します。 */
String normKey(String vid) {
    String v = normSlashes(vid)
    if (v.startsWith('/')) {
        v = v.substring(1)
    }
    return v
}
/** JSF の Bean 名などを Java の単純クラス名向けに先頭のみ大文字化します。 */
String capitalizeFirst(String s) {
    if (!s) {
        return s
    }
    if (s.length() == 1) {
        return s.toUpperCase()
    }
    return s.substring(0, 1).toUpperCase() + s.substring(1)
}
/** 指定ファイル名（拡張子込み）に一致する絶対パスをインデックスから取得します。 */
String resolveAbsByFileName(List<String> lines, String fileName) {
    return lines.find { line ->
        try {
            String base = Paths.get(line).fileName.toString()
            return base.equalsIgnoreCase(fileName)
        } catch (ignored) {
            return false
        }
    }
}
/** Java の単純クラス名からインデックス上の絶対パスを解決します。 */
String resolveBySimpleJavaName(List<String> lines, String simpleName) {
    return resolveAbsByFileName(lines, "${simpleName}.java")
}
/**
 * pages.xml の本文から {@code view-id="..."} をすべて収集し、
 * 拡張子が {@code .xhtml} のものだけを重複除去した順序で返します。
 */
List<String> collectXhtmlViewIdsFromPagesXml(String pagesXmlText) {
    def viewIds = new LinkedHashSet()
    try {
        def root = new XmlSlurper(false, false).parseText(pagesXmlText)
        root.'**'.each { node ->
            def attrs = node.attributes()
            String viewId = attrs['view-id']?.toString()?.trim()
            if (viewId && viewId.toLowerCase().endsWith('.xhtml')) {
                viewIds.add(viewId)
            }
        }
    } catch (Exception ex) {
        println "[extract][移行前] pages.xml の XmlSlurper 解析に失敗: ${ex.class.simpleName}"
    }
    return viewIds.findAll { String vid -> vid.toLowerCase().endsWith('.xhtml') } as List<String>
}

String extractBeanNameFromEl(String expression) {
    String exp = expression?.trim()
    if (!exp) {
        return null
    }
    def m = (exp =~ /#\{\s*([A-Za-z_][A-Za-z0-9_]*)\s*\.\s*[A-Za-z_][A-Za-z0-9_]*\s*}/)
    return m.find() ? m.group(1)?.trim() : null
}

List<String> collectActionNamesFromPagesXml(String pagesXmlText) {
    def actionNames = new LinkedHashSet()
    try {
        def root = new XmlSlurper(false, false).parseText(pagesXmlText)
        root.'**'.each { node ->
            def attrs = node.attributes()
            ['execute', 'from-action'].each { String attrName ->
                String exp = attrs[attrName]?.toString()?.trim()
                String bean = extractBeanNameFromEl(exp)
                if (bean) {
                    actionNames.add(bean)
                }
            }
        }
    } catch (Exception ex) {
        println "[extract][移行前] pages.xml の action 解析に失敗: ${ex.class.simpleName}"
    }
    return actionNames as List<String>
}

List<String> collectXhtmlViewIdsFromFacesConfigXml(String facesXmlText) {
    def viewIds = new LinkedHashSet()
    try {
        def root = new XmlSlurper(false, false).parseText(facesXmlText)
        root.'**'.findAll { node ->
            String name = node.name()?.toString()
            return name == 'from-view-id' || name == 'to-view-id'
        }.each { node ->
            String view = node.text()?.trim()
            if (view && view.toLowerCase().endsWith('.xhtml')) {
                String key = normKey(view)
                if (key) {
                    viewIds.add(key)
                }
            }
        }
    } catch (Exception ex) {
        println "[extract][移行後] faces-config の view-id 解析に失敗: ${ex.class.simpleName}"
    }
    return viewIds as List<String>
}

List<String> collectBeanNamesFromFacesConfigXml(String facesXmlText) {
    def beanNames = new LinkedHashSet()
    try {
        def root = new XmlSlurper(false, false).parseText(facesXmlText)
        root.'**'.findAll { it.name()?.toString() == 'from-action' }.each { node ->
            String bean = extractBeanNameFromEl(node.text())
            if (bean) {
                beanNames.add(bean)
            }
        }
    } catch (Exception ex) {
        println "[extract][移行後] faces-config の from-action 解析に失敗: ${ex.class.simpleName}"
    }
    return beanNames as List<String>
}
/**
 * 移行前抽出: Esam-pages.xml → xhtml / Action 連鎖（Service〜Mapper.xml）まで。
 */
void extractBeforeMigration(
        String feature,
        Object extractUiBridge,
        Path projectRoot,
        List<String> indexLines) {
    // pages.xml
    String pagesFileName = "Esam${feature}-pages.xml"
    String pagesAbs = resolveAbsByFileName(indexLines, pagesFileName)
    if (pagesAbs == null) {
        println "[extract][移行前] ${pagesFileName} をパス一覧から見つけられません。処理を中断します。"
        throw new IllegalStateException("移行前: ${pagesFileName} が見つかりません")
    }
    Path pagesPath = Paths.get(pagesAbs).normalize()
    String relPages = normSlashes(projectRoot.relativize(pagesPath).toString())
    // pages.xml を対象パスに追記
    extractUiBridge.appendBeforeAdditionalRelative(relPages)
    println "[extract][移行前] pages.xml を対象パスに追記（相対）: ${relPages}"
    String pagesText = pagesPath.toFile().getText('UTF-8')
    List<String> xhtmlIds = collectXhtmlViewIdsFromPagesXml(pagesText)
    println "[extract][移行前] pages.xml から xhtml view-id ${xhtmlIds.size()} 件（重複除去後）"
    def addedBeforeRelatives = new LinkedHashSet()
    // xhtml を対象パスに追記するための関数
    def appendBeforeOnce = { String relPath, String label ->
        String normRel = normSlashes(relPath ?: '')
        if (!normRel) {
            return false
        }
        if (addedBeforeRelatives.add(normRel)) {
            // xhtml を対象パスに追記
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
    // xhtml を対象パスに追記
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
            // xhtml を対象パスに追記
            appendBeforeOnce(relOut, 'xhtml')
        } else {
            println "[extract][移行前] xhtml はパス一覧に未ヒット: ${vidRaw}"
        }
    }
    // action 名を収集
    List<String> actionNames = collectActionNamesFromPagesXml(pagesText)
    println "[extract][移行前] pages.xml から action 名 ${actionNames.size()} 件（重複除去後）"
    // 単純クラス名を移行前対象へ追加（未ヒット時はファイル名のみ）。
    def appendBeforeBySimpleJavaName = { String simpleName, String label ->
        String javaFileName = "${simpleName}.java"
        String abs = resolveBySimpleJavaName(indexLines, simpleName)
        if (abs != null) {
            Path p = Paths.get(abs).normalize()
            String rel = normSlashes(projectRoot.relativize(p).toString())
            appendBeforeOnce(rel, label)
        } else {
            appendBeforeOnce(javaFileName, label)
            println "[extract][移行前] ${label} はインデックス未ヒットのためファイル名で追記: ${javaFileName}"
        }
    }
    // ファイル名を対象パスに追記
    def appendBeforeByFileName = { String fileName, String label ->
        String abs = resolveAbsByFileName(indexLines, fileName)
        if (abs != null) {
            Path p = Paths.get(abs).normalize()
            String rel = normSlashes(projectRoot.relativize(p).toString())
            appendBeforeOnce(rel, label)
        } else {
            appendBeforeOnce(fileName, label)
            println "[extract][移行前] ${label} はインデックス未ヒットのためファイル名で追記: ${fileName}"
        }
    }
    // Java ファイルを対象パスに追記
    def parseJavaIfResolvable = { String simpleName, String skipReason, Closure onResolved ->
        String abs = resolveBySimpleJavaName(indexLines, simpleName)
        if (abs != null) {
            onResolved(Paths.get(abs).normalize())
        } else {
            println "[extract][移行前] ${skipReason}: ${simpleName}.java"
        }
    }
    // JavaParser で Java ファイルから Type 名を収集
    def extractTypeNamesBySuffixes = { String javaText, List<String> targetSuffixes ->
        def names = new LinkedHashSet()
        if (!javaText) {
            return names
        }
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

        try {
            def unit = StaticJavaParser.parse(javaText)

            // import 文から型名を収集（例: import a.b.CccService;）
            unit.imports.each { imp ->
                String n = normalizeToSimpleType(imp.nameAsString)
                if (n) {
                    names.add(n)
                }
            }

            // AST 上の参照型から型名を収集（フィールド・引数・戻り値・new など）
            unit.findAll(ClassOrInterfaceType).each { ClassOrInterfaceType t ->
                String n = normalizeToSimpleType(t.nameAsString)
                if (n) {
                    names.add(n)
                }
            }
        } catch (Exception ex) {
            // パース不能なソースでは後続処理を継続し、空集合を返す
            println "[extract][移行前] JavaParser 解析失敗（型抽出をスキップ）: ${ex.class.simpleName}"
        }
        return names
    }
    // Service 名を収集
    def extractServiceLikeNames = { String javaText ->
        extractTypeNamesBySuffixes(javaText, ['WebDto', 'ServiceInDto', 'ServiceOutDto', 'Service'])
    }
    // Logic 名を収集
    def extractLogicLikeNames = { String javaText ->
        extractTypeNamesBySuffixes(javaText, ['LogicInDto', 'LogicOutDto', 'Logic'])
    }
    // Dao 名を収集
    def extractDaoLikeNames = { String javaText ->
        extractTypeNamesBySuffixes(javaText, ['Dao'])
    }
    // SqlClient 名を収集
    def extractSqlClientLikeNames = { String javaText ->
        extractTypeNamesBySuffixes(javaText, ['SqlClient'])
    }
    // DaoImpl から SqlClient 名を収集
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
    // LogicImpl から Dao 名を収集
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
    // ServiceImpl から Logic 名を収集
    def appendLogicsFromServiceImplJava = { Path serviceImplPath, String serviceImplJavaName ->
        String serviceImplText = serviceImplPath.toFile().getText('UTF-8')
        def logicNames = extractLogicLikeNames(serviceImplText)
        println "[extract][移行前] ${serviceImplJavaName} から Logic/LogicInDto/LogicOutDto 名 ${logicNames.size()} 件（重複除去後）"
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
    // Action から Service 名を収集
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
    // Action を対象パスに追記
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
}
/**
 * 移行後抽出: Esam.faces-config.xml → xhtml / Bean Java。
 */
void extractAfterMigration(String feature, Object extractUiBridge) {
    Path afterProjectRoot = Paths.get((afterProjectPath ?: '').trim()).normalize().toAbsolutePath()
    if (!Files.isDirectory(afterProjectRoot)) {
        throw new IllegalStateException("移行後プロジェクトがフォルダではありません: ${afterProjectRoot}")
    }
    Path afterIndexPath = Paths.get((afterProjectPathIndexFile ?: '').trim())
    if (!Files.isRegularFile(afterIndexPath)) {
        throw new IllegalStateException("移行後パス一覧がありません: ${afterIndexPath}")
    }
    List<String> afterIndexLines = Files.readAllLines(afterIndexPath, StandardCharsets.UTF_8)
            .collect { it.trim() }
            .findAll { !it.isEmpty() }
    String afterFacesFileName = "Esam${feature}.faces-config.xml"
    String afterFacesAbs = resolveAbsByFileName(afterIndexLines, afterFacesFileName)
    if (afterFacesAbs == null) {
        println "[extract][移行後] パス一覧に未ヒット: ${afterFacesFileName}"
        return
    }
    Path facesPath = Paths.get(afterFacesAbs).normalize()
    String relFaces = normSlashes(afterProjectRoot.relativize(facesPath).toString())
    extractUiBridge.appendAfterAdditionalRelative(relFaces)
    println "[extract][移行後] faces-config を対象パスに追記（相対）: ${relFaces}"
    String facesText = facesPath.toFile().getText('UTF-8')
    List<String> afterViewIds = collectXhtmlViewIdsFromFacesConfigXml(facesText)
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
    List<String> beanNames = collectBeanNamesFromFacesConfigXml(facesText)
    println "[extract][移行後] faces-config から Bean 名 ${beanNames.size()} 件（重複除去後）"
    def addedAfterRelatives = new LinkedHashSet()
    // 相対パスを移行後対象へ重複なしで追加
    def appendAfterOnce = { String relPath, String label ->
        String normRel = normSlashes(relPath ?: '')
        if (!normRel) {
            return false
        }
        if (addedAfterRelatives.add(normRel)) {
            extractUiBridge.appendAfterAdditionalRelative(normRel)
            if (label) {
                println "[extract][移行後] ${label} を対象パスに追記（相対）: ${normRel}"
            }
            return true
        }
        if (label) {
            println "[extract][移行後] ${label} は重複のため追記スキップ: ${normRel}"
        }
        return false
    }
    // 単純クラス名を移行後対象へ追加（未ヒット時はファイル名のみ）。
    def appendAfterBySimpleJavaName = { String simpleName, String label ->
        String javaFileName = "${simpleName}.java"
        String abs = resolveBySimpleJavaName(afterIndexLines, simpleName)
        if (abs != null) {
            Path p = Paths.get(abs).normalize()
            String rel = normSlashes(afterProjectRoot.relativize(p).toString())
            appendAfterOnce(rel, label)
        } else {
            appendAfterOnce(javaFileName, label)
            println "[extract][移行後] ${label} はインデックス未ヒットのためファイル名で追記: ${javaFileName}"
        }
    }
    // ファイル名を移行後対象へ追加（未ヒット時はファイル名のみ）。
    def appendAfterByFileName = { String fileName, String label ->
        String abs = resolveAbsByFileName(afterIndexLines, fileName)
        if (abs != null) {
            Path p = Paths.get(abs).normalize()
            String rel = normSlashes(afterProjectRoot.relativize(p).toString())
            appendAfterOnce(rel, label)
        } else {
            appendAfterOnce(fileName, label)
            println "[extract][移行後] ${label} はインデックス未ヒットのためファイル名で追記: ${fileName}"
        }
    }
    // Java が解決できる場合のみ解析処理を実行
    def parseAfterJavaIfResolvable = { String simpleName, String skipReason, Closure onResolved ->
        String abs = resolveBySimpleJavaName(afterIndexLines, simpleName)
        if (abs != null) {
            onResolved(Paths.get(abs).normalize())
        } else {
            println "[extract][移行後] ${skipReason}: ${simpleName}.java"
        }
    }
    // JavaParser で Java ファイルから Type 名を収集
    def extractTypeNamesBySuffixes = { String javaText, List<String> targetSuffixes ->
        def names = new LinkedHashSet()
        if (!javaText) {
            return names
        }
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
        try {
            def unit = StaticJavaParser.parse(javaText)
            unit.imports.each { imp ->
                String n = normalizeToSimpleType(imp.nameAsString)
                if (n) {
                    names.add(n)
                }
            }
            unit.findAll(ClassOrInterfaceType).each { ClassOrInterfaceType t ->
                String n = normalizeToSimpleType(t.nameAsString)
                if (n) {
                    names.add(n)
                }
            }
        } catch (Exception ex) {
            println "[extract][移行後] JavaParser 解析失敗（型抽出をスキップ）: ${ex.class.simpleName}"
        }
        return names
    }
    def extractServiceLikeNames = { String javaText ->
        extractTypeNamesBySuffixes(javaText, ['WebDto', 'ServiceInDto', 'ServiceOutDto', 'Service'])
    }
    def extractDaoLikeNames = { String javaText ->
        extractTypeNamesBySuffixes(javaText, ['Dao'])
    }
    def extractSqlClientLikeNames = { String javaText ->
        extractTypeNamesBySuffixes(javaText, ['SqlClient'])
    }
    // DaoImpl から SqlClient 名を収集（移行後 MapperXML は XxxSqlClient.xml）
    def appendAfterSqlClientsFromDaoImplJava = { Path daoImplPath, String daoImplJavaName ->
        String daoImplText = daoImplPath.toFile().getText('UTF-8')
        def sqlClientNames = extractSqlClientLikeNames(daoImplText)
        println "[extract][移行後] ${daoImplJavaName} から SqlClient 名 ${sqlClientNames.size()} 件（重複除去後）"
        for (String sqlClientName : sqlClientNames) {
            appendAfterBySimpleJavaName(sqlClientName, "${daoImplJavaName} 由来 SqlClient")
            if (sqlClientName.endsWith('SqlClient')) {
                appendAfterByFileName("${sqlClientName}.xml", "${daoImplJavaName} 由来 MapperXML")
            }
        }
    }
    // ServiceImpl から Dao 名を収集（移行後は Logic なし）
    def appendAfterDaosFromServiceImplJava = { Path serviceImplPath, String serviceImplJavaName ->
        String serviceImplText = serviceImplPath.toFile().getText('UTF-8')
        def daoNames = extractDaoLikeNames(serviceImplText)
        println "[extract][移行後] ${serviceImplJavaName} から Dao 名 ${daoNames.size()} 件（重複除去後）"
        for (String daoName : daoNames) {
            appendAfterBySimpleJavaName(daoName, "${serviceImplJavaName} 由来 Dao")
            if (daoName.endsWith('Dao')) {
                String daoImplName = "${daoName}Impl"
                appendAfterBySimpleJavaName(daoImplName, "${serviceImplJavaName} 由来 DaoImpl")
                parseAfterJavaIfResolvable(daoImplName, "${serviceImplJavaName} 由来 DaoImpl は未ヒットのため、SqlClient 解析はスキップ") { Path daoImplPathResolved ->
                    appendAfterSqlClientsFromDaoImplJava(daoImplPathResolved, "${daoImplName}.java")
                }
            }
        }
    }
    // Bean から Service 名を収集
    def appendAfterServicesFromBeanJava = { Path beanPath, String beanJavaName ->
        String beanText = beanPath.toFile().getText('UTF-8')
        def serviceNames = extractServiceLikeNames(beanText)
        println "[extract][移行後] ${beanJavaName} から WebDto/ServiceInDto/ServiceOutDto/Service 名 ${serviceNames.size()} 件（重複除去後）"
        for (String serviceName : serviceNames) {
            appendAfterBySimpleJavaName(serviceName, "${beanJavaName} 由来 Service")
            if (serviceName.endsWith('Service')) {
                String serviceImplName = "${serviceName}Impl"
                appendAfterBySimpleJavaName(serviceImplName, "${beanJavaName} 由来 ServiceImpl")
                parseAfterJavaIfResolvable(serviceImplName, "${beanJavaName} 由来 ServiceImpl は未ヒットのため、Dao 解析はスキップ") { Path serviceImplPathResolved ->
                    appendAfterDaosFromServiceImplJava(serviceImplPathResolved, "${serviceImplName}.java")
                }
            }
        }
    }
    for (String beanName : beanNames) {
        String beanJava = "${capitalizeFirst(beanName)}.java"
        String beanAbs = resolveAbsByFileName(afterIndexLines, beanJava)
        if (beanAbs != null) {
            Path beanPath = Paths.get(beanAbs).normalize()
            String relBean = normSlashes(afterProjectRoot.relativize(beanPath).toString())
            appendAfterOnce(relBean, 'Bean')
            appendAfterServicesFromBeanJava(beanPath, beanJava)
        } else {
            appendAfterBySimpleJavaName(capitalizeFirst(beanName), 'Bean')
            println "[extract][移行後] Bean Java はパス一覧に未ヒットのため、ソース解析はスキップ: ${beanJava}"
        }
    }
}
/**
 * 抽出処理の入口。移行前・移行後の抽出を順に実行します。
 */
void main() {
    println "[extract] 移行前プロジェクト=${beforeProjectPath ?: ''}"
    println "[extract] 移行前パス一覧ファイル=${beforeProjectPathIndexFile ?: ''}"
    println "[extract] 移行後プロジェクト=${afterProjectPath ?: ''}"
    println "[extract] 移行後パス一覧ファイル=${afterProjectPathIndexFile ?: ''}"
    println "[extract] 移行後 コピー元パス（現在の入力・抽出では未変更）:"
    println(afterTargetFilePaths ?: '(空)')
    // 機能名
    String feature = (afterFeatureName ?: '').trim()
    if (!feature) {
        throw new IllegalStateException('機能名が空です')
    }
    if (!binding.hasVariable('extractUi')) {
        throw new IllegalStateException('extractUi バインドがありません')
    }
    // extractUiBridge
    def extractUiBridge = binding.getVariable('extractUi')
    if (extractUiBridge == null) {
        throw new IllegalStateException('extractUi が null です')
    }
    // 移行前プロジェクト
    Path projectRoot = Paths.get((beforeProjectPath ?: '').trim()).normalize().toAbsolutePath()
    if (!Files.isDirectory(projectRoot)) {
        throw new IllegalStateException("移行前プロジェクトがフォルダではありません: ${projectRoot}")
    }
    Path indexPath = Paths.get((beforeProjectPathIndexFile ?: '').trim())
    if (!Files.isRegularFile(indexPath)) {
        throw new IllegalStateException("移行前パス一覧がありません: ${indexPath}")
    }
    // 移行前パス一覧ファイル
    List<String> indexLines = Files.readAllLines(indexPath, StandardCharsets.UTF_8)
            .collect { it.trim() }
            .findAll { !it.isEmpty() }
    // 移行前抽出
    extractBeforeMigration(feature, extractUiBridge, projectRoot, indexLines)
    // 移行後抽出
    extractAfterMigration(feature, extractUiBridge)
}

// 抽出メイン処理
main()

// 戻り値
null
