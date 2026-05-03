package jp.example.migrationdiff;

import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Objects;

/** コピー Groovy から EDT 上の「移行前／移行後 コピー先パス」グリッドへ追記する */
public final class CopyUiBridge {

    private final JTable beforeCopyDestinations;
    private final JTable afterCopyDestinations;

    public CopyUiBridge(JTable beforeCopyDestinations, JTable afterCopyDestinations) {
        this.beforeCopyDestinations = Objects.requireNonNull(beforeCopyDestinations, "beforeCopyDestinations");
        this.afterCopyDestinations = Objects.requireNonNull(afterCopyDestinations, "afterCopyDestinations");
    }

    public void appendBeforeCopyDestRelative(String relativePath) {
        appendRelativeOnEdt(beforeCopyDestinations, relativePath);
    }

    public void appendAfterCopyDestRelative(String relativePath) {
        appendRelativeOnEdt(afterCopyDestinations, relativePath);
    }

    /** コピー先パス一覧をコピー成功順などでまるごと置換 */
    public void setBeforeCopyDestPaths(List<String> relativePaths) {
        runOnEdt(() -> PathGridTables.setPathRows(beforeCopyDestinations, relativePaths));
    }

    public void setAfterCopyDestPaths(List<String> relativePaths) {
        runOnEdt(() -> PathGridTables.setPathRows(afterCopyDestinations, relativePaths));
    }

    /** コピー開始時にコピー先パス一覧を空にする */
    public void clearCopyDestTables() {
        runOnEdt(() -> {
            PathGridTables.clearPathGrid(beforeCopyDestinations);
            PathGridTables.clearPathGrid(afterCopyDestinations);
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
