/**
 * 「フォルダDIFF」ボタンから実行されます。
 * WinMerge でフォルダ同士を比較します（/r で再帰）。
 */

String wm = winMergePath?.trim()
if (!wm) {
    println '[folderDiff] WinMergeパスが空です。'
    return null
}

String filterTemplate = (diffFileNameForFolderDiff ?: '').trim()
String left = (afterDiffFolder ?: '').trim()
String right = (beforeDiffFolder ?: '').trim()

String beforeFileBase = ''
if (right) {
    String name = new File(right).getName()
    int dot = name.lastIndexOf('.')
    beforeFileBase = (dot > 0) ? name.substring(0, dot) : name
}
String filter = filterTemplate.replace('${beforeFileBase}', beforeFileBase)

List<String> cmd = [wm]
// WinMerge: /r recursive folder compare
cmd << '/r'
if (filter) {
    cmd << '/f'
    cmd << filter
}
cmd << left
cmd << right

println "[folderDiff] コマンド: ${cmd.join(' ')}"
if (filterTemplate) {
    println "[folderDiff] template: ${filterTemplate} -> ${filter}"
}

new ProcessBuilder(cmd).inheritIO().start()

null
