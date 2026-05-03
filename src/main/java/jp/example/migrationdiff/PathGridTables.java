package jp.example.migrationdiff;

import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.function.Supplier;

/** コピー元パス／コピー先パス用グリッド（#・ファイル名・パスの3列） */
public final class PathGridTables {

    public static final int COL_INDEX = 0;
    public static final int COL_FILE_NAME = 1;
    public static final int COL_PATH = 2;

    private PathGridTables() {}

    /** JScrollPane の初期縦サイズの目安（行数ベース）。リサイズ後はレイアウト weight で伸縮する */
    private static void hintViewportHeight(JTable table, int visibleRows) {
        int rh = table.getRowHeight();
        if (rh <= 0) {
            rh = 16;
        }
        table.setPreferredScrollableViewportSize(new Dimension(560, visibleRows * rh));
    }

    public static JTable newTable() {
        DefaultTableModel model = new DefaultTableModel(new Object[]{"#", "ファイル名", "パス"}, 0) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return String.class;
            }

            @Override
            public boolean isCellEditable(int row, int column) {
                return column == COL_PATH;
            }
        };
        JTable table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setRowSelectionAllowed(true);
        table.setColumnSelectionAllowed(false);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        table.setFillsViewportHeight(true);

        table.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && table.isShowing()) {
                scheduleFitColumnWidths(table);
            }
        });

        model.addTableModelListener(e -> {
            int col = e.getColumn();
            if (col >= 0 && col < COL_PATH) {
                return;
            }
            syncDerivedColumns(model);
            scheduleFitColumnWidths(table);
        });

        hintViewportHeight(table, 6);
        syncDerivedColumns(model);
        scheduleFitColumnWidths(table);
        return table;
    }

    /** モデル更新後に列幅を内容へ合わせて調整（パス列は伸縮のまま） */
    private static void scheduleFitColumnWidths(JTable table) {
        SwingUtilities.invokeLater(() -> fitColumnWidthsToContent(table));
    }

    private static void fitColumnWidthsToContent(JTable table) {
        if (table == null || !table.isDisplayable()) {
            return;
        }
        TableColumnModel cm = table.getColumnModel();
        int gap = table.getIntercellSpacing().width + 12;

        int maxIdx = headerPreferredWidth(table, COL_INDEX);
        int maxFn = headerPreferredWidth(table, COL_FILE_NAME);
        int rows = table.getRowCount();
        for (int r = 0; r < rows; r++) {
            maxIdx = Math.max(maxIdx, cellPreferredWidth(table, r, COL_INDEX));
            maxFn = Math.max(maxFn, cellPreferredWidth(table, r, COL_FILE_NAME));
        }

        int idxW = clamp(maxIdx + gap, 36, 88);
        int fnW = clamp(maxFn + gap, 100, 420);

        TableColumn c0 = cm.getColumn(COL_INDEX);
        TableColumn c1 = cm.getColumn(COL_FILE_NAME);
        c0.setMinWidth(32);
        c0.setPreferredWidth(idxW);
        c0.setMaxWidth(120);
        c1.setMinWidth(80);
        c1.setPreferredWidth(fnW);
        c1.setMaxWidth(560);

        table.revalidate();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int headerPreferredWidth(JTable table, int column) {
        if (table.getTableHeader() == null) {
            return 0;
        }
        TableColumn tc = table.getColumnModel().getColumn(column);
        TableCellRenderer hr = tc.getHeaderRenderer();
        if (hr == null) {
            hr = table.getTableHeader().getDefaultRenderer();
        }
        Object hv = tc.getHeaderValue();
        Component c = hr.getTableCellRendererComponent(table, hv, false, false, -1, column);
        return c.getPreferredSize().width;
    }

    private static int cellPreferredWidth(JTable table, int row, int column) {
        Object val = table.getValueAt(row, column);
        TableCellRenderer ren = table.getCellRenderer(row, column);
        Component c = ren.getTableCellRendererComponent(table, val, false, false, row, column);
        return c.getPreferredSize().width;
    }

    private static Object[] emptyRow() {
        return new Object[]{"", "", ""};
    }

    /** パス列からファイル名列・連番を更新（パス列の編集トリガ以外では呼ばない） */
    static void syncDerivedColumns(DefaultTableModel m) {
        for (int i = 0; i < m.getRowCount(); i++) {
            String num = String.valueOf(i + 1);
            if (!Objects.equals(num, Objects.toString(m.getValueAt(i, COL_INDEX), ""))) {
                m.setValueAt(num, i, COL_INDEX);
            }
            String path = Objects.toString(m.getValueAt(i, COL_PATH), "").trim();
            String fn = fileNameFromPath(path);
            if (!Objects.equals(fn, Objects.toString(m.getValueAt(i, COL_FILE_NAME), ""))) {
                m.setValueAt(fn, i, COL_FILE_NAME);
            }
        }
    }

    private static String fileNameFromPath(String path) {
        String p = path.replace('\\', '/').trim();
        if (p.isEmpty()) {
            return "";
        }
        int slash = p.lastIndexOf('/');
        return slash >= 0 ? p.substring(slash + 1) : p;
    }

    /**
     * 左ダブルクリックでパス列のファイルを OS の既定アプリ（エディタ等）で開く。
     * セルが相対パスのときは {@code rootDirectorySupplier} で渡したフォルダをルートとして結合する。
     */
    public static void attachOpenOnDoubleClick(JTable table, Supplier<Path> rootDirectorySupplier) {
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(rootDirectorySupplier, "rootDirectorySupplier");
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() != 2 || !SwingUtilities.isLeftMouseButton(e)) {
                    return;
                }
                int viewRow = table.rowAtPoint(e.getPoint());
                if (viewRow < 0) {
                    return;
                }
                int modelRow = table.convertRowIndexToModel(viewRow);
                DefaultTableModel m = model(table);
                Object v = m.getValueAt(modelRow, COL_PATH);
                String raw = v == null ? "" : v.toString().trim();
                if (raw.isEmpty()) {
                    return;
                }
                if (table.isEditing()) {
                    table.getCellEditor().stopCellEditing();
                }
                Path root = rootDirectorySupplier.get();
                Path resolved = resolveCellPath(raw, root);
                Window owner = SwingUtilities.getWindowAncestor(table);
                openResolvedPathInDesktop(owner, table, resolved, raw, root);
            }
        });
    }

    /** セル文字列とオプションのルートから実ファイルパスを求める（絶対パスセルはそのまま） */
    private static Path resolveCellPath(String cellText, Path rootDir) {
        try {
            Path p = Paths.get(cellText);
            if (p.isAbsolute()) {
                return p.normalize();
            }
            if (rootDir == null) {
                return null;
            }
            return rootDir.resolve(cellText).normalize();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static void openResolvedPathInDesktop(Component dialogParent, Component tableOrFallback,
            Path resolved, String rawCell, Path rootUsed) {
        if (resolved == null) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "パスが無効です。\n" + rawCell,
                    "ファイルを開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (rootUsed == null && !Paths.get(rawCell).isAbsolute()) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "相対パスを開くには、プロジェクト／コピー先フォルダを入力してください。\n" + rawCell,
                    "ファイルを開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!Files.isRegularFile(resolved)) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "ファイルが存在しないか、通常ファイルではありません。\n" + resolved,
                    "ファイルを開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!Desktop.isDesktopSupported()) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "この環境では Desktop API が利用できません。",
                    "ファイルを開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        Desktop desk = Desktop.getDesktop();
        if (!desk.isSupported(Desktop.Action.OPEN)) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "既定のアプリケーションでファイルを開けません（OPEN 未対応）。",
                    "ファイルを開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            desk.open(resolved.toFile());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "ファイルを開けませんでした。\n" + ex.getMessage(),
                    "ファイルを開けません",
                    JOptionPane.WARNING_MESSAGE);
        }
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
        m.insertRow(insertAt, emptyRow());
        syncDerivedColumns(m);
        scheduleFitColumnWidths(table);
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
        syncDerivedColumns(m);
        scheduleFitColumnWidths(table);
        table.clearSelection();
    }

    private static DefaultTableModel model(JTable table) {
        return (DefaultTableModel) table.getModel();
    }

    /** 保存用（パス列のみ。空行もそのまま保持） */
    public static String toStoredMultiline(JTable table) {
        DefaultTableModel m = model(table);
        StringJoiner sj = new StringJoiner("\n");
        for (int i = 0; i < m.getRowCount(); i++) {
            Object v = m.getValueAt(i, COL_PATH);
            sj.add(v == null ? "" : v.toString());
        }
        return sj.toString();
    }

    /** Groovy バインド用（パス列・前後空白のみの行は除く） */
    public static String toBindingMultiline(JTable table) {
        DefaultTableModel m = model(table);
        StringJoiner sj = new StringJoiner("\n");
        for (int i = 0; i < m.getRowCount(); i++) {
            Object v = m.getValueAt(i, COL_PATH);
            String s = v == null ? "" : v.toString().trim();
            if (!s.isEmpty()) {
                sj.add(s);
            }
        }
        return sj.toString();
    }

    /** 相対パスをパス列に追加（スラッシュ正規化）。既に同一パスがあれば何もしない */
    public static void appendRelativePathIfAbsent(JTable table, String relativePath) {
        String rel = Objects.requireNonNull(relativePath, "relativePath").trim().replace('\\', '/');
        if (rel.isEmpty()) {
            return;
        }
        DefaultTableModel m = model(table);
        for (int i = 0; i < m.getRowCount(); i++) {
            String cell = Objects.toString(m.getValueAt(i, COL_PATH), "").trim().replace('\\', '/');
            if (rel.equalsIgnoreCase(cell)) {
                return;
            }
        }
        m.addRow(new Object[]{"", "", rel});
        syncDerivedColumns(m);
        scheduleFitColumnWidths(table);
    }

    /** 全行を削除（パス・連番・ファイル名列を空にする） */
    public static void clearPathGrid(JTable table) {
        setPathRows(table, Collections.emptyList());
    }

    /** パス列の文字列で行を昇順ソート（表示用）。空パスの行は除外する */
    public static void sortRowsByPathAscending(JTable table) {
        DefaultTableModel m = model(table);
        int n = m.getRowCount();
        if (n == 0) {
            return;
        }
        List<String> paths = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            paths.add(Objects.toString(m.getValueAt(i, COL_PATH), ""));
        }
        paths.sort(Comparator.comparing(PathGridTables::normalizeSortKey, String.CASE_INSENSITIVE_ORDER));
        m.setRowCount(0);
        for (String path : paths) {
            String rel = normalizeSortKey(path);
            if (!rel.isEmpty()) {
                m.addRow(new Object[]{"", "", rel});
            }
        }
        syncDerivedColumns(m);
        scheduleFitColumnWidths(table);
    }

    private static String normalizeSortKey(String path) {
        return path == null ? "" : path.trim().replace('\\', '/');
    }

    /**
     * パス列を指定順でまるごと置換（コピー先一覧をコピー元と同じ並びにする用途）。
     * {@code relativePaths} の要素はスラッシュ正規化してから設定する。
     */
    public static void setPathRows(JTable table, List<String> relativePaths) {
        DefaultTableModel m = model(table);
        m.setRowCount(0);
        if (relativePaths != null) {
            for (String raw : relativePaths) {
                if (raw == null) {
                    continue;
                }
                String rel = raw.trim().replace('\\', '/');
                if (!rel.isEmpty()) {
                    m.addRow(new Object[]{"", "", rel});
                }
            }
        }
        syncDerivedColumns(m);
        scheduleFitColumnWidths(table);
    }

    public static void fillFromStoredMultiline(JTable table, String text) {
        DefaultTableModel m = model(table);
        m.setRowCount(0);
        if (text == null || text.isEmpty()) {
            syncDerivedColumns(m);
            scheduleFitColumnWidths(table);
            return;
        }
        for (String line : text.split("\\R", -1)) {
            if (line.trim().isEmpty()) {
                continue;
            }
            m.addRow(new Object[]{"", "", line});
        }
        syncDerivedColumns(m);
        scheduleFitColumnWidths(table);
    }
}
