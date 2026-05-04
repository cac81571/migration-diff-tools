package jp.example.migrationdiff;

import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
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
import java.util.regex.Pattern;

/**
 * コピー元／コピー先用グリッド（#・ファイル名・フォルダの3列）。
 * 収集ではファイル名＋相対フォルダを設定し、コピーは {@link #toBindingMultiline} で相対ファイルパスに組み立てる。
 * フォルダのみの行（コピー先一覧など）も可。ルート直下はフォルダ列が {@code .}。
 */
public final class PathGridTables {

    public static final int COL_INDEX = 0;
    public static final int COL_FILE_NAME = 1;
    public static final int COL_PATH = 2;

    /** ファイル名列・フォルダ列の1行（コピー先グリッドの再表示など） */
    public record GridFileRow(String fileName, String folderColumn) {}

    private static final String CLIENT_SYNC_PENDING = PathGridTables.class.getName() + ".syncPending";

    private PathGridTables() {}

    /**
     * {@link TableRowSorter} 利用時、モデル変更のイベント処理中に {@link #syncDerivedColumns} すると
     * {@code DefaultRowSorter.rowsUpdated} が例外になるため、EDT の後続で1回にまとめて実行する。
     */
    private static void scheduleGridSync(JTable table) {
        if (table == null) {
            return;
        }
        if (Boolean.TRUE.equals(table.getClientProperty(CLIENT_SYNC_PENDING))) {
            return;
        }
        table.putClientProperty(CLIENT_SYNC_PENDING, Boolean.TRUE);
        SwingUtilities.invokeLater(() -> {
            table.putClientProperty(CLIENT_SYNC_PENDING, null);
            syncDerivedColumns(model(table));
            scheduleFitColumnWidths(table);
        });
    }

    /** JScrollPane の初期縦サイズの目安（行数ベース）。リサイズ後はレイアウト weight で伸縮する */
    private static void hintViewportHeight(JTable table, int visibleRows) {
        int rh = table.getRowHeight();
        if (rh <= 0) {
            rh = 16;
        }
        int rows = Math.max(1, visibleRows);
        table.setPreferredScrollableViewportSize(new Dimension(560, rows * rh));
    }

    /** {@link #newTable(int)} の既定見える行数 */
    public static final int DEFAULT_PATH_GRID_VISIBLE_ROWS = 6;

    /** 既定の見える行数で {@link #newTable(int)} を返す */
    public static JTable newTable() {
        return newTable(DEFAULT_PATH_GRID_VISIBLE_ROWS);
    }

    /**
     * スクロール時の推奨ビュー高さを {@code visibleRows} 行相当にする（レイアウトの縦バランス用）。
     */
    public static JTable newTable(int visibleRows) {
        DefaultTableModel model = new DefaultTableModel(new Object[]{"#", "ファイル名", "フォルダ"}, 0) {
            @Override
            public Class<?> getColumnClass(int columnIndex) {
                return String.class;
            }

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        JTable table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setRowSelectionAllowed(true);
        table.setColumnSelectionAllowed(false);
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
            scheduleGridSync(table);
        });

        hintViewportHeight(table, visibleRows);
        scheduleGridSync(table);
        return table;
    }

    /** モデル更新後に列幅を内容へ合わせて調整（フォルダ列は伸縮のまま） */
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

    /**
     * 連番を更新し、ファイル名列が空のときだけフォルダ列から拡張子付きファイル名らしき末尾セグメントを推測して埋める
     * （収集で設定したファイル名は上書きしない）。
     */
    static void syncDerivedColumns(DefaultTableModel m) {
        for (int i = 0; i < m.getRowCount(); i++) {
            String num = String.valueOf(i + 1);
            if (!Objects.equals(num, Objects.toString(m.getValueAt(i, COL_INDEX), ""))) {
                m.setValueAt(num, i, COL_INDEX);
            }
            String existingFn = Objects.toString(m.getValueAt(i, COL_FILE_NAME), "").trim();
            if (!existingFn.isEmpty()) {
                continue;
            }
            String path = Objects.toString(m.getValueAt(i, COL_PATH), "").trim();
            if (path.isEmpty()) {
                continue;
            }
            String lastSeg = fileNameFromPath(path);
            if (segmentLooksLikeFileWithExtension(lastSeg)) {
                m.setValueAt(lastSeg, i, COL_FILE_NAME);
            }
        }
    }

    /** 末尾が {@code .} 拡張子付きのファイル名らしいとき true（フォルダ列のみの行では推測しない） */
    private static boolean segmentLooksLikeFileWithExtension(String lastSegment) {
        if (lastSegment == null || lastSegment.isEmpty()) {
            return false;
        }
        int dot = lastSegment.lastIndexOf('.');
        return dot > 0 && dot < lastSegment.length() - 1;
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
     * ファイル名列・フォルダ列から相対パスを組み立てる（コピー・ソート用）。
     * ファイル名が空ならフォルダ列のみ（ディレクトリ行）。ルート直下ファイルはフォルダが {@code .} または空。
     */
    public static String bindingRelativeFilePath(String fileName, String folderPath) {
        String fn = fileName == null ? "" : fileName.trim().replace('\\', '/');
        String fd = folderPath == null ? "" : folderPath.trim().replace('\\', '/');
        if (fn.isEmpty()) {
            return fd;
        }
        if (fd.isEmpty() || ".".equals(fd)) {
            return fn;
        }
        return fd + "/" + fn;
    }

    private static String normalizeFolderCell(String folder) {
        String t = (folder == null ? "" : folder.trim()).replace('\\', '/');
        return t.isEmpty() ? "." : t;
    }

    /**
     * 左ダブルクリックでフォルダ列のパスを解決し、通常ファイルは既定アプリで開き、ディレクトリはエクスプローラ等で開く。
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
                String folder = Objects.toString(m.getValueAt(modelRow, COL_PATH), "").trim();
                String fn = Objects.toString(m.getValueAt(modelRow, COL_FILE_NAME), "").trim();
                String raw = bindingRelativeFilePath(fn, folder).trim();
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
                    "開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (rootUsed == null && !Paths.get(rawCell).isAbsolute()) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "相対パスを開くには、プロジェクト／コピー先フォルダを入力してください。\n" + rawCell,
                    "開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!Files.exists(resolved)) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "パスが存在しません。\n" + resolved,
                    "開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!Desktop.isDesktopSupported()) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "この環境では Desktop API が利用できません。",
                    "開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        Desktop desk = Desktop.getDesktop();
        if (!desk.isSupported(Desktop.Action.OPEN)) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "既定のアプリケーションで開けません（OPEN 未対応）。",
                    "開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!Files.isRegularFile(resolved) && !Files.isDirectory(resolved)) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "通常ファイルでもディレクトリでもありません。\n" + resolved,
                    "開けません",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            desk.open(resolved.toFile());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(dialogParent != null ? dialogParent : tableOrFallback,
                    "開けませんでした。\n" + ex.getMessage(),
                    "開けません",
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
        int insertModelAt;
        if (sel < 0) {
            insertModelAt = m.getRowCount();
        } else {
            insertModelAt = table.convertRowIndexToModel(sel) + 1;
            if (insertModelAt < 0 || insertModelAt > m.getRowCount()) {
                insertModelAt = m.getRowCount();
            }
        }
        m.insertRow(insertModelAt, emptyRow());
        final int selectModelRow = insertModelAt;
        scheduleGridSync(table);
        SwingUtilities.invokeLater(() -> {
            int viewInsert = table.convertRowIndexToView(selectModelRow);
            if (viewInsert >= 0) {
                table.setRowSelectionInterval(viewInsert, viewInsert);
            }
        });
    }

    private static void removeSelectedRows(JTable table) {
        DefaultTableModel m = model(table);
        int[] rows = table.getSelectedRows();
        if (rows.length == 0) {
            return;
        }
        Arrays.sort(rows);
        for (int i = rows.length - 1; i >= 0; i--) {
            int viewR = rows[i];
            if (viewR < 0 || viewR >= table.getRowCount()) {
                continue;
            }
            int modelR = table.convertRowIndexToModel(viewR);
            if (modelR >= 0 && modelR < m.getRowCount()) {
                m.removeRow(modelR);
            }
        }
        scheduleGridSync(table);
        table.clearSelection();
    }

    /**
     * ファイル名列（{@link #COL_FILE_NAME}）に部分一致する {@link RowFilter} を、テキストフィールドの入力に連動させる。
     * 大文字小文字は区別しない。空入力でフィルタ解除。{@link TableRowSorter} を設定する。
     * 入力を {@value #FILE_NAME_FILTER_OR_DELIMITER} で分割した各語は<strong>OR</strong>（いずれかに一致すれば行を表示）。
     */
    public static final String FILE_NAME_FILTER_OR_DELIMITER = "|";

    public static void installFileNameRowFilter(JTable table, JTextField filterField) {
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(filterField, "filterField");
        DefaultTableModel tm = model(table);
        TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(tm);
        table.setRowSorter(sorter);
        Runnable apply = () -> {
            String t = filterField.getText().trim();
            if (t.isEmpty()) {
                sorter.setRowFilter(null);
            } else {
                List<String> tokens = fileNameFilterOrTokens(t);
                if (tokens.isEmpty()) {
                    sorter.setRowFilter(null);
                } else if (tokens.size() == 1) {
                    sorter.setRowFilter(fileNameSubstringRegexFilter(tokens.get(0)));
                } else {
                    List<RowFilter<DefaultTableModel, Integer>> parts = new ArrayList<>(tokens.size());
                    for (String tok : tokens) {
                        parts.add(fileNameSubstringRegexFilter(tok));
                    }
                    sorter.setRowFilter(RowFilter.orFilter(parts));
                }
            }
        };
        filterField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                apply.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                apply.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                apply.run();
            }
        });
    }

    /** {@link #FILE_NAME_FILTER_OR_DELIMITER} 区切り。前後空白のみの語は捨てる。 */
    static List<String> fileNameFilterOrTokens(String trimmedInput) {
        if (trimmedInput == null || trimmedInput.isEmpty()) {
            return List.of();
        }
        String[] split = trimmedInput.split("\\" + FILE_NAME_FILTER_OR_DELIMITER, -1);
        List<String> out = new ArrayList<>(split.length);
        for (String part : split) {
            String p = part.trim();
            if (!p.isEmpty()) {
                out.add(p);
            }
        }
        return out;
    }

    private static RowFilter<DefaultTableModel, Integer> fileNameSubstringRegexFilter(String token) {
        return RowFilter.regexFilter("(?i).*" + Pattern.quote(token) + ".*", COL_FILE_NAME);
    }

    private static DefaultTableModel model(JTable table) {
        return (DefaultTableModel) table.getModel();
    }

    /**
     * 保存用。ファイル名があれば {@code ファイル名<TAB>フォルダ}、フォルダのみの行は従来どおりフォルダ文字列のみ。
     * 空行もそのまま保持。
     */
    public static String toStoredMultiline(JTable table) {
        DefaultTableModel m = model(table);
        StringJoiner sj = new StringJoiner("\n");
        for (int i = 0; i < m.getRowCount(); i++) {
            String fn = Objects.toString(m.getValueAt(i, COL_FILE_NAME), "").trim();
            String folder = Objects.toString(m.getValueAt(i, COL_PATH), "").trim();
            if (fn.isEmpty() && folder.isEmpty()) {
                sj.add("");
            } else if (fn.isEmpty()) {
                sj.add(folder);
            } else {
                sj.add(fn + "\t" + normalizeFolderCell(folder));
            }
        }
        return sj.toString();
    }

    /** バインド用（相対ファイルパス／フォルダのみ行。前後空白のみの行は除く） */
    public static String toBindingMultiline(JTable table) {
        DefaultTableModel m = model(table);
        StringJoiner sj = new StringJoiner("\n");
        for (int i = 0; i < m.getRowCount(); i++) {
            String fn = Objects.toString(m.getValueAt(i, COL_FILE_NAME), "").trim();
            String folder = Objects.toString(m.getValueAt(i, COL_PATH), "").trim();
            String rel = bindingRelativeFilePath(fn, folder).trim();
            if (!rel.isEmpty()) {
                sj.add(normalizeSortKey(rel));
            }
        }
        return sj.toString();
    }

    /**
     * 相対パスをフォルダ列に追加（スラッシュ正規化）。既に同一パスがあれば何もしない。
     *
     * @return 新規行を追加したとき {@code true}
     */
    public static boolean appendRelativePathIfAbsent(JTable table, String relativePath) {
        String rel = Objects.requireNonNull(relativePath, "relativePath").trim().replace('\\', '/');
        if (rel.isEmpty()) {
            return false;
        }
        DefaultTableModel m = model(table);
        for (int i = 0; i < m.getRowCount(); i++) {
            String cell = Objects.toString(m.getValueAt(i, COL_PATH), "").trim().replace('\\', '/');
            if (rel.equalsIgnoreCase(cell)) {
                return false;
            }
        }
        m.addRow(new Object[]{"", "", rel});
        scheduleGridSync(table);
        return true;
    }

    /**
     * 収集用: 相対フォルダパスとファイル名を1行で追加。同一の相対ファイルパス（フォルダ＋ファイル名）があれば何もしない。
     *
     * @return 新規行を追加したとき {@code true}
     */
    public static boolean appendSourceFolderAndFileNameIfAbsent(JTable table, String relativeFolder, String fileName) {
        String fn = Objects.requireNonNull(fileName, "fileName").trim();
        if (fn.isEmpty()) {
            return false;
        }
        String folder = normalizeFolderCell(relativeFolder);
        String key = normalizeSortKey(bindingRelativeFilePath(fn, folder));
        DefaultTableModel m = model(table);
        for (int i = 0; i < m.getRowCount(); i++) {
            String k = normalizeSortKey(bindingRelativeFilePath(
                    Objects.toString(m.getValueAt(i, COL_FILE_NAME), ""),
                    Objects.toString(m.getValueAt(i, COL_PATH), "")));
            if (key.equalsIgnoreCase(k)) {
                return false;
            }
        }
        m.addRow(new Object[]{"", fn, folder});
        scheduleGridSync(table);
        return true;
    }

    /** 全行を削除（フォルダ・連番・ファイル名列を空にする） */
    public static void clearPathGrid(JTable table) {
        setPathRows(table, Collections.emptyList());
    }

    /** 相対パス（ファイル名＋フォルダの組）で行を昇順ソート（表示用）。両列とも空の行は除外する */
    public static void sortRowsByPathAscending(JTable table) {
        DefaultTableModel m = model(table);
        int n = m.getRowCount();
        if (n == 0) {
            return;
        }
        List<String[]> rows = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String fn = Objects.toString(m.getValueAt(i, COL_FILE_NAME), "").trim();
            String folder = Objects.toString(m.getValueAt(i, COL_PATH), "").trim();
            if (fn.isEmpty() && folder.isEmpty()) {
                continue;
            }
            rows.add(new String[] {fn, folder});
        }
        rows.sort(Comparator.comparing(
                pair -> normalizeSortKey(bindingRelativeFilePath(pair[0], pair[1])),
                String.CASE_INSENSITIVE_ORDER));
        m.setRowCount(0);
        for (String[] pair : rows) {
            m.addRow(new Object[] {"", pair[0], pair[1]});
        }
        scheduleGridSync(table);
    }

    private static String normalizeSortKey(String path) {
        return path == null ? "" : path.trim().replace('\\', '/');
    }

    /**
     * フォルダ列を指定順でまるごと置換（コピー先一覧をコピー元と同じ並びにする用途）。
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
        scheduleGridSync(table);
    }

    /**
     * ファイル名・フォルダ列の組で行をまるごと置換（コピー先一覧の再表示）。
     * 相対ファイルパス順にソートしてから設定する。
     */
    public static void setFolderFileRows(JTable table, List<GridFileRow> rows) {
        DefaultTableModel m = model(table);
        m.setRowCount(0);
        if (rows == null || rows.isEmpty()) {
            scheduleGridSync(table);
            return;
        }
        List<GridFileRow> sorted = new ArrayList<>(rows);
        sorted.sort(Comparator.comparing(
                r -> normalizeSortKey(bindingRelativeFilePath(r.fileName(), r.folderColumn())),
                String.CASE_INSENSITIVE_ORDER));
        for (GridFileRow r : sorted) {
            if (r == null) {
                continue;
            }
            String fn = r.fileName() == null ? "" : r.fileName().trim();
            String folder = normalizeFolderCell(r.folderColumn());
            if (normalizeSortKey(bindingRelativeFilePath(fn, folder)).isEmpty()) {
                continue;
            }
            m.addRow(new Object[] {"", fn, folder});
        }
        scheduleGridSync(table);
    }

    public static void fillFromStoredMultiline(JTable table, String text) {
        DefaultTableModel m = model(table);
        m.setRowCount(0);
        if (text == null || text.isEmpty()) {
            scheduleGridSync(table);
            return;
        }
        for (String line : text.split("\\R", -1)) {
            if (line.trim().isEmpty()) {
                continue;
            }
            int tab = line.indexOf('\t');
            if (tab >= 0) {
                String fn = line.substring(0, tab).trim();
                String folder = normalizeFolderCell(line.substring(tab + 1));
                m.addRow(new Object[] {"", fn, folder});
            } else {
                String full = line.trim().replace('\\', '/');
                int slash = full.lastIndexOf('/');
                if (slash < 0) {
                    if (segmentLooksLikeFileWithExtension(full)) {
                        m.addRow(new Object[] {"", full, "."});
                    } else {
                        m.addRow(new Object[] {"", "", full});
                    }
                } else {
                    String last = full.substring(slash + 1);
                    if (segmentLooksLikeFileWithExtension(last)) {
                        String dir = full.substring(0, slash);
                        m.addRow(new Object[] {"", last, normalizeFolderCell(dir)});
                    } else {
                        m.addRow(new Object[] {"", "", full});
                    }
                }
            }
        }
        scheduleGridSync(table);
    }
}
