package jp.example.migrationdiff;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.Objects;

/** 抽出 Groovy から EDT 上の「移行前／移行後 対象パス」テキストへ追記する */
public final class ExtractUiBridge {

    private final JTextArea beforeAdditional;
    private final JTextArea afterAdditional;

    public ExtractUiBridge(JTextArea beforeAdditional, JTextArea afterAdditional) {
        this.beforeAdditional = Objects.requireNonNull(beforeAdditional, "beforeAdditional");
        this.afterAdditional = Objects.requireNonNull(afterAdditional, "afterAdditional");
    }

    /**
     * 相対パスを移行前対象パス欄に反映（同一パスの非空行が既にあれば追加しない）。
     * Groovy はバックグラウンドスレッドのため {@link SwingUtilities#invokeAndWait} で EDT に合流。
     */
    public void appendBeforeAdditionalRelative(String relativePath) {
        appendRelativeOnEdt(beforeAdditional, relativePath);
    }

    /** 相対パスを移行後対象パス欄に反映（同一パスの非空行が既にあれば追加しない）。 */
    public void appendAfterAdditionalRelative(String relativePath) {
        appendRelativeOnEdt(afterAdditional, relativePath);
    }

    private static void appendRelativeOnEdt(JTextArea area, String relativePath) {
        try {
            SwingUtilities.invokeAndWait(() -> appendLineIfAbsent(area, relativePath));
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

    private static void appendLineIfAbsent(JTextArea area, String relativePath) {
        String rel = Objects.requireNonNull(relativePath, "relativePath").trim().replace('\\', '/');
        if (rel.isEmpty()) {
            return;
        }
        String raw = area.getText();
        for (String part : raw.split("\\R", -1)) {
            String cell = part.trim().replace('\\', '/');
            if (!cell.isEmpty() && rel.equalsIgnoreCase(cell)) {
                return;
            }
        }
        String sep = System.lineSeparator();
        StringBuilder sb = new StringBuilder(raw.length() + rel.length() + sep.length() * 2);
        sb.append(raw);
        if (sb.length() > 0 && !(sb.toString().endsWith("\n") || sb.toString().endsWith("\r"))) {
            sb.append(sep);
        }
        sb.append(rel).append(sep);
        area.setText(sb.toString());
    }
}

