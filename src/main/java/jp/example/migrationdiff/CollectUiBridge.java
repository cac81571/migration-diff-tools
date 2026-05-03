package jp.example.migrationdiff;

import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.Objects;

/** EDT 上の「移行前／移行後 コピー元フォルダ」グリッドへ追記する */
public final class CollectUiBridge {

    private final JTable beforeCopySources;
    private final JTable afterCopySources;

    public CollectUiBridge(JTable beforeCopySources, JTable afterCopySources) {
        this.beforeCopySources = Objects.requireNonNull(beforeCopySources, "beforeCopySources");
        this.afterCopySources = Objects.requireNonNull(afterCopySources, "afterCopySources");
    }

    /**
     * 相対フォルダパスとファイル名を1行で追加（収集）。
     *
     * @return 新規行を追加したとき {@code true}
     */
    public boolean appendBeforeCopySourceRelative(String relativeFolderPath, String fileName) {
        return appendFolderFileOnEdt(beforeCopySources, relativeFolderPath, fileName);
    }

    /** @return 新規行を追加したとき {@code true} */
    public boolean appendAfterCopySourceRelative(String relativeFolderPath, String fileName) {
        return appendFolderFileOnEdt(afterCopySources, relativeFolderPath, fileName);
    }

    /** 収集開始時にコピー元フォルダ列を空にする */
    public void clearCopySourceTables() {
        runOnEdt(() -> {
            PathGridTables.clearPathGrid(beforeCopySources);
            PathGridTables.clearPathGrid(afterCopySources);
        });
    }

    /** コピー元フォルダ列をパス文字列で昇順ソートして表示 */
    public void sortCopySourceTablesByPath() {
        runOnEdt(() -> {
            PathGridTables.sortRowsByPathAscending(beforeCopySources);
            PathGridTables.sortRowsByPathAscending(afterCopySources);
        });
    }

    private static void runOnEdt(Runnable action) {
        try {
            SwingUtilities.invokeAndWait(action);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (InvocationTargetException e) {
            Throwable c = e.getCause();
            if (c instanceof RuntimeException) {
                throw (RuntimeException) c;
            }
            throw new RuntimeException(c);
        }
    }

    private static boolean appendFolderFileOnEdt(JTable table, String relativeFolderPath, String fileName) {
        boolean[] added = {false};
        runOnEdt(() -> added[0] =
                PathGridTables.appendSourceFolderAndFileNameIfAbsent(table, relativeFolderPath, fileName));
        return added[0];
    }
}
