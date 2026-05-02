package jp.example.migrationdiff;

import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.Dimension;
import java.util.Arrays;
import java.util.Objects;
import java.util.StringJoiner;

/** コピー元パス／コピー先パス用の単列パスグリッド */
public final class PathGridTables {

    private PathGridTables() {}

    /** JScrollPane の初期縦サイズの目安（行数ベース）。リサイズ後はレイアウト weight で伸縮する */
    private static void hintViewportHeight(JTable table, int visibleRows) {
        int rh = table.getRowHeight();
        if (rh <= 0) {
            rh = 16;
        }
        table.setPreferredScrollableViewportSize(new Dimension(320, visibleRows * rh));
    }

    public static JTable newTable() {
        DefaultTableModel model = new DefaultTableModel(new Object[]{"パス"}, 0) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return String.class;
            }
        };
        JTable table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setRowSelectionAllowed(true);
        table.setColumnSelectionAllowed(false);
        table.setTableHeader(null);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        table.setFillsViewportHeight(true);
        hintViewportHeight(table, 6);
        return table;
    }

    public static void attachRowPopup(JTable table) {
        JPopupMenu pm = new JPopupMenu();
        JMenuItem addBelow = new JMenuItem("行を追加（下へ）");
        addBelow.addActionListener(e -> insertRowBelow(table));
        JMenuItem removeSel = new JMenuItem("選択行を削除");
        removeSel.addActionListener(e -> removeSelectedRows(table));
        pm.add(addBelow);
        pm.add(removeSel);
        table.setComponentPopupMenu(pm);
    }

    private static void insertRowBelow(JTable table) {
        DefaultTableModel m = model(table);
        int sel = table.getSelectedRow();
        int insertAt = sel >= 0 ? sel + 1 : m.getRowCount();
        m.insertRow(insertAt, new Object[]{""});
        table.setRowSelectionInterval(insertAt, insertAt);
    }

    private static void removeSelectedRows(JTable table) {
        DefaultTableModel m = model(table);
        int[] rows = table.getSelectedRows();
        if (rows.length == 0) {
            return;
        }
        Arrays.sort(rows);
        for (int i = rows.length - 1; i >= 0; i--) {
            int r = rows[i];
            if (r >= 0 && r < m.getRowCount()) {
                m.removeRow(r);
            }
        }
        if (m.getRowCount() == 0) {
            m.addRow(new Object[]{""});
        }
        table.clearSelection();
    }

    private static DefaultTableModel model(JTable table) {
        return (DefaultTableModel) table.getModel();
    }

    /** 保存用（空行もそのまま保持） */
    public static String toStoredMultiline(JTable table) {
        DefaultTableModel m = model(table);
        StringJoiner sj = new StringJoiner("\n");
        for (int i = 0; i < m.getRowCount(); i++) {
            Object v = m.getValueAt(i, 0);
            sj.add(v == null ? "" : v.toString());
        }
        return sj.toString();
    }

    /** Groovy バインド用（前後空白のみの行は除く） */
    public static String toBindingMultiline(JTable table) {
        DefaultTableModel m = model(table);
        StringJoiner sj = new StringJoiner("\n");
        for (int i = 0; i < m.getRowCount(); i++) {
            Object v = m.getValueAt(i, 0);
            String s = v == null ? "" : v.toString().trim();
            if (!s.isEmpty()) {
                sj.add(s);
            }
        }
        return sj.toString();
    }

    /** 相対パスを 1 行追加（スラッシュ正規化）。既に同一パスがあれば何もしない。末尾の空行があればそこを再利用 */
    public static void appendRelativePathIfAbsent(JTable table, String relativePath) {
        String rel = Objects.requireNonNull(relativePath, "relativePath").trim().replace('\\', '/');
        if (rel.isEmpty()) {
            return;
        }
        DefaultTableModel m = model(table);
        for (int i = 0; i < m.getRowCount(); i++) {
            String cell = Objects.toString(m.getValueAt(i, 0), "").trim().replace('\\', '/');
            if (rel.equalsIgnoreCase(cell)) {
                return;
            }
        }
        int n = m.getRowCount();
        if (n > 0 && Objects.toString(m.getValueAt(n - 1, 0), "").trim().isEmpty()) {
            m.setValueAt(rel, n - 1, 0);
            m.addRow(new Object[]{""});
            return;
        }
        m.addRow(new Object[]{rel});
        m.addRow(new Object[]{""});
    }

    public static void fillFromStoredMultiline(JTable table, String text) {
        DefaultTableModel m = model(table);
        m.setRowCount(0);
        if (text == null || text.isEmpty()) {
            m.addRow(new Object[]{""});
            return;
        }
        for (String line : text.split("\\R", -1)) {
            m.addRow(new Object[]{line});
        }
        if (m.getRowCount() == 0) {
            m.addRow(new Object[]{""});
        }
    }
}
