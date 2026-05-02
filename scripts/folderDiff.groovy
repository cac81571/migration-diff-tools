/**
 * 「フォルダDIFF」ボタンから実行されます。
 * WinMerge でフォルダ同士を比較します（/r で再帰）。
 */

String wm = winMergePath?.trim()
if (!wm) {
    println '[folderDiff] WinMergeパスが空です。'
    return null
}

String filter = (diffFileNameForFolderDiff ?: '').trim()
String left = (afterDiffFolder ?: '').trim()
String right = (beforeDiffFolder ?: '').trim()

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

new ProcessBuilder(cmd).inheritIO().start()

null
