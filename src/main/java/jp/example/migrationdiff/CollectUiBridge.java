package jp.example.migrationdiff;

import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.Objects;

/** 収集 Groovy から EDT 上の「移行前／移行後 コピー元パス」グリッドへ追記する */
public final class CollectUiBridge {

    private final JTable beforeCopySources;
    private final JTable afterCopySources;

    public CollectUiBridge(JTable beforeCopySources, JTable afterCopySources) {
        this.beforeCopySources = Objects.requireNonNull(beforeCopySources, "beforeCopySources");
        this.afterCopySources = Objects.requireNonNull(afterCopySources, "afterCopySources");
    }

    public void appendBeforeCopySourceRelative(String relativePath) {
        appendRelativeOnEdt(beforeCopySources, relativePath);
    }

    public void appendAfterCopySourceRelative(String relativePath) {
        appendRelativeOnEdt(afterCopySources, relativePath);
    }

    /** 収集開始時にコピー元パス一覧を空にする */
    public void clearCopySourceTables() {
        runOnEdt(() -> {
            PathGridTables.clearPathGrid(beforeCopySources);
            PathGridTables.clearPathGrid(afterCopySources);
        });
    }

    /** コピー元パス一覧をパス文字列で昇順ソートして表示 */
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

    private static void appendRelativeOnEdt(JTable table, String relativePath) {
        runOnEdt(() -> PathGridTables.appendRelativePathIfAbsent(table, relativePath));
    }
}
