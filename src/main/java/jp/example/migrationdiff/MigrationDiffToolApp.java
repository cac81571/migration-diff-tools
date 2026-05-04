package jp.example.migrationdiff;

import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/** エントリポイント: FlatLaf を適用して {@link MigrationDiffToolFrame} を起動する。 */
public final class MigrationDiffToolApp {

    private MigrationDiffToolApp() {}

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            FlatLightLaf.setup();
            UIManager.put("Button.arc", 8);
            UIManager.put("Component.arc", 8);
            UIManager.put("TextComponent.arc", 8);
            var frame = new MigrationDiffToolFrame();
            frame.setVisible(true);
        });
    }
}
