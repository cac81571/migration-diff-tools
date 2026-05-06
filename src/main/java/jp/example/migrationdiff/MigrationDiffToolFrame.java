package jp.example.migrationdiff;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.icons.FlatSearchIcon;

import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.ListSelectionModel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JSplitPane;
import javax.swing.Popup;
import javax.swing.PopupFactory;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.event.ListSelectionEvent;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.GraphicsConfiguration;
import java.awt.geom.Path2D;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.Callable;
import java.util.function.Predicate;

/**
 * 移行作業用メインフレーム（コピー元／コピー先パス、DIFF 取得、抽出・収集・コピーなど）。
 *
 * <p><strong>DIFF 対象パス</strong>は {@link #resolvedDiffPathShapeForBothSides()} で決める共通の「ファイル／フォルダ」形状を、
 * 移行前・移行後のテーブル各行に適用する。形状の優先順位（ボタン優先 vs 移前行のルール CSV）は {@link #diffPathShapeUseButtonsOnly}。
 *
 * <p><strong>ルール CSV</strong>（{@link BeforeCopyDestDiffFileNameRulesConfig}）は DIFF ファイル名・移行後行の同期（第4列）にも使う。
 */
public class MigrationDiffToolFrame extends JFrame {

    /** 線だけのミニマルなフォルダ形（OS アイコンに依存しない） */
    private static final class SimpleFolderOutlineIcon implements Icon {
        private final int w;
        private final int h;

        SimpleFolderOutlineIcon(int w, int h) {
            this.w = w;
            this.h = h;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fg = null;
                if (c != null) {
                    fg = c.isEnabled() ? UIManager.getColor("Button.foreground") : UIManager.getColor("Button.disabledForeground");
                }
                if (fg == null) {
                    fg = UIManager.getColor("Label.foreground");
                }
                if (fg == null) {
                    fg = new Color(0x40, 0x40, 0x40);
                }
                g2.setColor(fg);
                float sw = Math.max(1f, (w + h) / 32f);
                g2.setStroke(new BasicStroke(sw, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

                float s = Math.min(w, h) / 16f;
                Path2D.Float p = new Path2D.Float();
                p.moveTo(2 * s, 13 * s);
                p.lineTo(14 * s, 13 * s);
                p.lineTo(14 * s, 8 * s);
                p.lineTo(8 * s, 8 * s);
                p.lineTo(7 * s, 6 * s);
                p.lineTo(3 * s, 6 * s);
                p.lineTo(2 * s, 8 * s);
                p.closePath();

                g2.translate(x, y);
                g2.draw(p);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return w;
        }

        @Override
        public int getIconHeight() {
            return h;
        }
    }

    private static Icon cachedFolderIcon;

    /** コピー元／コピー先フォルダグリッドの縮小下限（ウィンドウリサイズ時） */
    private static final Dimension PATH_GRID_SCROLL_MIN = new Dimension(80, 96);
    /** 移行前／移行後ブロックの間隔（{@link GridLayout} の hgap） */
    private static final int TWIN_GRID_COLUMN_GAP_PX = 8;
    /** コピー元／コピー先フォルダ {@link JSplitPane} の行：前後セルとの縦すき */
    private static final Insets PATH_TABLES_SPLIT_ROW_INSETS = new Insets(6, 3, 6, 3);
    /** 分割のすぐ上（コピー元フォルダグリッド下）・下（コピーボタン上）の余白 */
    private static final int PATH_TABLES_SPLIT_PAD_ABOVE_DIVIDER = 6;
    private static final int PATH_TABLES_SPLIT_PAD_COPY_STRIP_TOP = 6;

    /** コピー元フォルダ表の見える行数（従来6行相当から約3行分縮小） */
    private static final int COPY_SOURCE_GRID_VISIBLE_ROWS = 3;
    /** コピー先フォルダ表の見える行数（{@link PathGridTables#DEFAULT_PATH_GRID_VISIBLE_ROWS} 程度でウィンドウ縦を抑える） */
    private static final int COPY_DEST_GRID_VISIBLE_ROWS = 6;
    /** ログ {@link JTextArea#setRows(int)}（縦を抑えコピー先ブロックを相対的に広げる） */
    private static final int LOG_TEXT_AREA_ROWS = 8;

    /** 入力セル・ボタン（やや狭め） */
    private static final Insets INSETS = new Insets(2, 3, 2, 3);
    /** ラベルは縦方向を最小に */
    private static final Insets LABEL_INSETS = new Insets(0, 3, 1, 3);

    private static final int EXTRACT_COPY_BTN_WIDTH_PX = 100;
    private static final int DIFF_FILE_NAME_HISTORY_LIMIT = 20;

    private static final String DEFAULT_BEFORE_COPY_DEST = "C:\\tmp\\移行前";
    private static final String DEFAULT_AFTER_COPY_DEST = "C:\\tmp\\移行後";
    private static final String DEFAULT_DIFF_OUTPUT_FOLDER = "C:\\tmp\\diff";

    /**
     * テキストボックス左の {@link #alignedLabelCell(String)} 用ラベル幅の最大＋余白。
     * サンプルは alignedLabelCell に渡す文字列のみ（テーブル見出しや DIFF 見出し等は含めない）。
     */
    private static final class LabelColumnMetrics {
        static final int WIDTH_PX = computeWidth();

        private static int computeWidth() {
            JLabel probe = new JLabel();
            Font f = UIManager.getFont("Label.font");
            if (f != null) {
                probe.setFont(f);
            }
            int max = 0;
            String[] samples = {
                    "移行前 プロジェクト",
                    "移行後 プロジェクト",
                    "移行前 コピー先",
                    "移行後 コピー先",
                    "WinMergeパス",
                    "機能名",
                    "DIFF出力フォルダ",
                    "DIFFファイル名",
            };
            for (String s : samples) {
                probe.setText(s);
                max = Math.max(max, probe.getPreferredSize().width);
            }
            return max + 12;
        }

        private LabelColumnMetrics() {}
    }

    private final JTextField tfBeforeProject = new JTextField();
    private final JTextField tfBeforeCopyDest = new JTextField();
    private final JTextField tfWinMerge = new JTextField();
    private final JTextArea taBeforeAdditional = new JTextArea(6, 28);
    private final JTable tableBeforeTargets = PathGridTables.newTable(COPY_SOURCE_GRID_VISIBLE_ROWS);
    private final JTable tableBeforeCopyList = PathGridTables.newTable(COPY_DEST_GRID_VISIBLE_ROWS);
    private final JTextField tfBeforeDiffFolder = new JTextField();
    // --- DIFF 対象パス（形状モード・ボタン・{@link #resolvedDiffPathShapeForBothSides()}） ---
    private final JButton btnBeforeDiffPathFile = new JButton("ファイル");
    private final JButton btnBeforeDiffPathFolder = new JButton("フォルダ");
    /**
     * ルールCSVで当該行に一致がないときのフォールバック（{@code false}=ファイル名+フォルダ、{@code true}=フォルダ列のみ）。
     * 「ファイル」「フォルダ」ボタンで設定。
     */
    private boolean beforeDiffPathFolderOnly;
    /**
     * {@code true} … 両DIFFの形状はボタンのみ参照（CSV第1列は無視）。
     * {@code false} … 移行前の現在選択行で {@link BeforeCopyDestDiffFileNameRulesConfig#findFirstMatch} した第1列を両DIFFに共通適用（不一致時はボタンにフォールバック）。
     */
    private boolean diffPathShapeUseButtonsOnly = true;

    private final JTextField tfAfterProject = new JTextField();
    private final JTextField tfAfterCopyDest = new JTextField();
    private final JTextField tfFeatureName = new JTextField();
    private final JTextArea taAfterAdditional = new JTextArea(6, 28);
    private final JTable tableAfterTargets = PathGridTables.newTable(COPY_SOURCE_GRID_VISIBLE_ROWS);
    private final JTable tableAfterCopyList = PathGridTables.newTable(COPY_DEST_GRID_VISIBLE_ROWS);
    /** コピー先グリッドのファイル名列フィルタ（移行前／移行後） */
    private final PlaceholderTextField tfCopyDestFilterBefore =
            new PlaceholderTextField(0, "ファイル名で絞り込み");
    private final PlaceholderTextField tfCopyDestFilterAfter =
            new PlaceholderTextField(0, "ファイル名で絞り込み");
    private final JTextField tfAfterDiffFolder = new JTextField();
    /** ファイルDIFF／フォルダDIFF で共通利用（候補は {@link DiffFileNameConfig}） */
    private final DiffFileNameConfig diffFileNameConfig;
    private final JComboBox<String> comboDiffFileName;
    /** DIFF 結果などの出力先（フォルダ） */
    private final JTextField tfDiffOutputFolder = new JTextField();

    /** 「抽出」で実行するスクリプト候補（{@link ExtractScriptConfig}） */
    private final ExtractScriptConfig extractScriptConfig;
    /** コピー先一覧下のフィルタプリセットボタン（{@link CopyDestFilterPresetConfig}） */
    private final CopyDestFilterPresetConfig copyDestFilterPresetConfig;
    /** 移行前コピー先テーブル選択に応じた DIFF ファイル名（{@link BeforeCopyDestDiffFileNameRulesConfig}） */
    private final BeforeCopyDestDiffFileNameRulesConfig beforeCopyDestDiffFileNameRulesConfig;
    private final JComboBox<String> comboExtractScript;

    private final JButton btnExtract = new JButton("抽出");
    /** 移行後 コピー元フォルダ行の右側（収集スクリプト） */
    private final JButton btnCollect = new JButton("収集");
    /** 移行後 コピー先フォルダ行の右側（コピーの左＝コピー先ルートを空にする） */
    private final JButton btnClearCopyDest = new JButton("クリア");
    private final JButton btnCopy = new JButton("コピー");
    private final JButton btnDiffAcquire = new JButton("DIFF取得");
    /** DIFF取得ボタンを載せるパネル */
    private final JPanel diffActionsPanel = new JPanel(new BorderLayout());
    /** ToolTip 風の「DIFF 取得しました」ポップアップ */
    private Popup diffAcquireCompletionPopup;
    private Timer diffAcquireCompletionPopupHideTimer;

    /** 対象パス（テキスト）とコピー元／コピー先フォルダグリッドブロックの縦分割 */
    private JSplitPane namesTargetPathsSplit;
    /** コピー元／コピー先フォルダグリッドの縦分割 */
    private JSplitPane pathTablesSplit;
    /** メインフォーム／ログの縦分割 */
    private JSplitPane mainLogSplit;
    private final JTextArea taLog = new JTextArea();

    /** {@link #applySavedUiState()} で読み込み、{@link #restoreSplitDividerLocations()} で適用 */
    private double savedSplitNamesTargetPaths = Double.NaN;
    private double savedSplitTargetsCopy = Double.NaN;
    private double savedSplitMainLog = Double.NaN;

    private final GroovyScriptRunner groovyRunner;

    public MigrationDiffToolFrame() {
        super("マイグレーションDIFFツール");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1300, 680));

        groovyRunner = new GroovyScriptRunner(GroovyScriptRunner.resolveScriptsDirectory());

        diffFileNameConfig = DiffFileNameConfig.load(
                UiStateStore.stateDirectory().resolve(DiffFileNameConfig.FILE_NAME));
        DefaultComboBoxModel<String> diffNameModel = new DefaultComboBoxModel<>();
        for (String choice : diffFileNameConfig.getChoices()) {
            diffNameModel.addElement(choice);
        }
        comboDiffFileName = new JComboBox<>(diffNameModel);
        comboDiffFileName.setEditable(true);

        extractScriptConfig = ExtractScriptConfig.load(
                UiStateStore.stateDirectory().resolve(ExtractScriptConfig.FILE_NAME));
        copyDestFilterPresetConfig = CopyDestFilterPresetConfig.load(
                UiStateStore.stateDirectory().resolve(CopyDestFilterPresetConfig.FILE_NAME));
        beforeCopyDestDiffFileNameRulesConfig = BeforeCopyDestDiffFileNameRulesConfig.load(
                UiStateStore.stateDirectory().resolve(BeforeCopyDestDiffFileNameRulesConfig.FILE_NAME));
        DefaultComboBoxModel<String> extractScriptModel = new DefaultComboBoxModel<>();
        for (String name : extractScriptConfig.getChoices()) {
            extractScriptModel.addElement(name);
        }
        comboExtractScript = new JComboBox<>(extractScriptModel);
        comboExtractScript.setEditable(true);
        comboExtractScript.setPrototypeDisplayValue("C:\\work\\migration-diff-tools\\scripts\\your-extract-script.groovy");
        comboExtractScript.setToolTipText(
                "実行する抽出スクリプト（絶対パスで保存・実行）");

        taBeforeAdditional.setLineWrap(true);
        taAfterAdditional.setLineWrap(true);

        PathGridTables.attachRowPopup(tableBeforeTargets);
        PathGridTables.attachRowPopup(tableBeforeCopyList);
        PathGridTables.attachRowPopup(tableAfterTargets);
        PathGridTables.attachRowPopup(tableAfterCopyList);
        PathGridTables.attachOpenOnDoubleClick(tableBeforeTargets, () -> absoluteRootOrNull(tfBeforeProject));
        PathGridTables.attachOpenOnDoubleClick(tableBeforeCopyList, () -> absoluteRootOrNull(tfBeforeCopyDest));
        PathGridTables.attachOpenOnDoubleClick(tableAfterTargets, () -> absoluteRootOrNull(tfAfterProject));
        PathGridTables.attachOpenOnDoubleClick(tableAfterCopyList, () -> absoluteRootOrNull(tfAfterCopyDest));
        String copyDestFilterTip =
                "ファイル名列に部分一致（大文字小文字区別なし）。複数条件は |（垂直バー）で区切ると OR。空欄ですべて表示。";
        tfCopyDestFilterBefore.setToolTipText(copyDestFilterTip);
        tfCopyDestFilterAfter.setToolTipText(copyDestFilterTip);
        FlatSearchIcon copyDestFilterSearchIcon = new FlatSearchIcon();
        tfCopyDestFilterBefore.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, copyDestFilterSearchIcon);
        tfCopyDestFilterAfter.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON, copyDestFilterSearchIcon);
        PathGridTables.installFileNameRowFilter(tableBeforeCopyList, tfCopyDestFilterBefore);
        PathGridTables.installFileNameRowFilter(tableAfterCopyList, tfCopyDestFilterAfter);
        installCopyDestSelectionSync();

        btnExtract.addActionListener(e -> runExtractScriptAsync());
        btnCollect.addActionListener(e -> runCollectAsync());
        btnClearCopyDest.addActionListener(e -> runClearCopyDestAsync());
        btnCopy.addActionListener(e -> runCopyAsync());
        btnDiffAcquire.addActionListener(e -> runDiffAcquireAsync());
        diffActionsPanel.setOpaque(false);
        diffActionsPanel.add(btnDiffAcquire, BorderLayout.WEST);

        pinButtonWidth(btnExtract, EXTRACT_COPY_BTN_WIDTH_PX);
        pinButtonWidth(btnCollect, EXTRACT_COPY_BTN_WIDTH_PX);
        pinButtonWidth(btnClearCopyDest, EXTRACT_COPY_BTN_WIDTH_PX);
        pinButtonWidth(btnCopy, EXTRACT_COPY_BTN_WIDTH_PX);
        pinButtonWidth(btnDiffAcquire, EXTRACT_COPY_BTN_WIDTH_PX);

        Font textAreaFont = UIManager.getFont("TextArea.font");
        if (textAreaFont != null) {
            taLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, textAreaFont.getSize()));
        } else {
            taLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        }
        taLog.setEditable(false);
        taLog.setLineWrap(false);
        taLog.setRows(LOG_TEXT_AREA_ROWS);

        JPanel root = new JPanel(new BorderLayout());
        root.setBorder(BorderFactory.createEmptyBorder(8, 10, 10, 10));

        JPanel mainGrid = buildMainGrid();
        mainGrid.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));

        JScrollPane logScroll = new JScrollPane(taLog);
        int logLineH = Math.max(12, taLog.getFontMetrics(taLog.getFont()).getHeight());
        logScroll.setMinimumSize(new Dimension(80, Math.max(40, 72 - 3 * logLineH)));
        logScroll.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("ログ"),
                logScroll.getBorder()));

        mainLogSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, mainGrid, logScroll);
        mainLogSplit.setResizeWeight(0.82);
        mainLogSplit.setContinuousLayout(true);
        mainLogSplit.setOneTouchExpandable(true);
        mainLogSplit.setBorder(null);

        root.add(mainLogSplit, BorderLayout.CENTER);

        setContentPane(root);
        applySavedUiState();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                persistUiStateQuietly();
            }
        });
        pack();
        SwingUtilities.invokeLater(this::restoreSplitDividerLocations);
        setLocationRelativeTo(null);
    }

    private void restoreSplitDividerLocations() {
        if (namesTargetPathsSplit != null && !Double.isNaN(savedSplitNamesTargetPaths)) {
            namesTargetPathsSplit.setDividerLocation(savedSplitNamesTargetPaths);
        }
        if (pathTablesSplit != null && !Double.isNaN(savedSplitTargetsCopy)) {
            pathTablesSplit.setDividerLocation(savedSplitTargetsCopy);
        }
        if (mainLogSplit != null && !Double.isNaN(savedSplitMainLog)) {
            mainLogSplit.setDividerLocation(savedSplitMainLog);
        }
    }

    private static double dividerProportion(JSplitPane sp) {
        if (sp == null) {
            return Double.NaN;
        }
        int total = sp.getOrientation() == JSplitPane.VERTICAL_SPLIT ? sp.getHeight() : sp.getWidth();
        int ds = sp.getDividerSize();
        if (total <= ds + 40) {
            return Double.NaN;
        }
        double p = sp.getDividerLocation() / (double) total;
        if (p < 0.05 || p > 0.95) {
            return Double.NaN;
        }
        return p;
    }

    private static double parseSplitProp(Properties p, String key) {
        String s = p.getProperty(key);
        if (s == null || s.isBlank()) {
            return Double.NaN;
        }
        try {
            double v = Double.parseDouble(s.trim());
            return (v > 0.05 && v < 0.95) ? v : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private void applySavedUiState() {
        try {
            Properties p = UiStateStore.load();
            savedSplitNamesTargetPaths = parseSplitProp(p, UiStateStore.K_SPLIT_NAMES_TARGET_PATHS);
            savedSplitTargetsCopy = parseSplitProp(p, UiStateStore.K_SPLIT_TARGETS_COPY);
            savedSplitMainLog = parseSplitProp(p, UiStateStore.K_SPLIT_MAIN_LOG);
            tfBeforeProject.setText(propOrEmpty(p, UiStateStore.K_BEFORE_PROJECT));
            tfBeforeCopyDest.setText(nonBlankOr(propOrEmpty(p, UiStateStore.K_BEFORE_COPY_DEST), DEFAULT_BEFORE_COPY_DEST));
            taBeforeAdditional.setText(propOrEmpty(p, UiStateStore.K_BEFORE_ADDITIONAL));
            PathGridTables.fillFromStoredMultiline(tableBeforeTargets, propOrEmpty(p, UiStateStore.K_BEFORE_TARGETS));
            PathGridTables.fillFromStoredMultiline(tableBeforeCopyList, propOrEmpty(p, UiStateStore.K_BEFORE_COPY_LIST));
            tfBeforeDiffFolder.setText(propOrEmpty(p, UiStateStore.K_BEFORE_DIFF_FOLDER));
            beforeDiffPathFolderOnly =
                    "folder".equalsIgnoreCase(propOrEmpty(p, UiStateStore.K_BEFORE_DIFF_PATH_SHAPE).trim());
            // diff.pathShapeMode 未設定の旧 ui-state は「ボタン優先」としてよみ、before.diffPathShape と整合させる
            String shapeMode = propOrEmpty(p, UiStateStore.K_DIFF_PATH_SHAPE_MODE).trim();
            diffPathShapeUseButtonsOnly = shapeMode.isEmpty() || "buttons".equalsIgnoreCase(shapeMode);

            tfAfterProject.setText(propOrEmpty(p, UiStateStore.K_AFTER_PROJECT));
            tfAfterCopyDest.setText(nonBlankOr(propOrEmpty(p, UiStateStore.K_AFTER_COPY_DEST), DEFAULT_AFTER_COPY_DEST));
            tfFeatureName.setText(propOrEmpty(p, UiStateStore.K_AFTER_FEATURE));
            taAfterAdditional.setText(propOrEmpty(p, UiStateStore.K_AFTER_ADDITIONAL));
            PathGridTables.fillFromStoredMultiline(tableAfterTargets, propOrEmpty(p, UiStateStore.K_AFTER_TARGETS));
            PathGridTables.fillFromStoredMultiline(tableAfterCopyList, propOrEmpty(p, UiStateStore.K_AFTER_COPY_LIST));
            tfAfterDiffFolder.setText(propOrEmpty(p, UiStateStore.K_AFTER_DIFF_FOLDER));

            tfWinMerge.setText(propOrEmpty(p, UiStateStore.K_WINMERGE_PATH));
            tfDiffOutputFolder.setText(nonBlankOr(propOrEmpty(p, UiStateStore.K_DIFF_OUTPUT_FOLDER), DEFAULT_DIFF_OUTPUT_FOLDER));
            applyDiffFileNameHistory(propOrEmpty(p, UiStateStore.K_DIFF_FILE_NAME_HISTORY));
            applyDiffFileNameSelection(propOrEmpty(p, UiStateStore.K_DIFF_FILE_NAME));
            applyExtractScriptSelection(propOrEmpty(p, UiStateStore.K_EXTRACT_SCRIPT));
        } catch (IOException ignored) {
            tfBeforeCopyDest.setText(DEFAULT_BEFORE_COPY_DEST);
            tfAfterCopyDest.setText(DEFAULT_AFTER_COPY_DEST);
            tfDiffOutputFolder.setText(DEFAULT_DIFF_OUTPUT_FOLDER);
            applyDiffFileNameSelection("");
            applyExtractScriptSelection("");
        }
    }

    private static String nonBlankOr(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String t = value.trim();
        return t.isEmpty() ? fallback : t;
    }

    private void applyExtractScriptSelection(String savedFromUiState) {
        String use = savedFromUiState == null ? "" : savedFromUiState.trim();
        if (use.isEmpty()) {
            use = extractScriptConfig.getDefaultValue();
        }
        use = absolutizeExtractScriptPath(use);
        DefaultComboBoxModel<String> model = (DefaultComboBoxModel<String>) comboExtractScript.getModel();
        int found = -1;
        for (int i = 0; i < model.getSize(); i++) {
            String candidate = absolutizeExtractScriptPath(model.getElementAt(i));
            if (use.equals(candidate)) {
                found = i;
                break;
            }
        }
        if (found >= 0) {
            comboExtractScript.setSelectedIndex(found);
        } else if (!use.isEmpty()) {
            model.insertElementAt(use, 0);
            comboExtractScript.setSelectedIndex(0);
        } else if (model.getSize() > 0) {
            comboExtractScript.setSelectedIndex(0);
        }
        Component ec = comboExtractScript.getEditor().getEditorComponent();
        if (ec instanceof JTextField tf) {
            tf.setText(use);
        }
    }

    private String selectedExtractScriptFile() {
        Component ec = comboExtractScript.getEditor().getEditorComponent();
        String raw;
        if (ec instanceof JTextField tf) {
            raw = tf.getText().trim();
        } else {
            Object o = comboExtractScript.getSelectedItem();
            raw = o == null ? "" : o.toString().trim();
        }
        String abs = absolutizeExtractScriptPath(raw);
        if (ec instanceof JTextField tf) {
            tf.setText(abs);
        }
        comboExtractScript.setSelectedItem(abs);
        return abs;
    }

    /** 抽出スクリプト指定を常に絶対パス化（空は空文字のまま）。 */
    private String absolutizeExtractScriptPath(String scriptText) {
        String raw = scriptText == null ? "" : scriptText.trim();
        if (raw.isEmpty()) {
            return "";
        }
        try {
            Path p = Paths.get(raw);
            if (!p.isAbsolute()) {
                p = GroovyScriptRunner.resolveScriptsDirectory().resolve(p);
            }
            return p.normalize().toAbsolutePath().toString();
        } catch (Exception ignored) {
            return raw;
        }
    }

    private void applyDiffFileNameSelection(String savedFromUiState) {
        String use = savedFromUiState == null ? "" : savedFromUiState.trim();
        DefaultComboBoxModel<String> model = (DefaultComboBoxModel<String>) comboDiffFileName.getModel();
        int found = -1;
        for (int i = 0; i < model.getSize(); i++) {
            if (use.equals(model.getElementAt(i))) {
                found = i;
                break;
            }
        }
        if (found >= 0) {
            comboDiffFileName.setSelectedIndex(found);
        } else if (!use.isEmpty()) {
            model.insertElementAt(use, 0);
            comboDiffFileName.setSelectedIndex(0);
        } else {
            comboDiffFileName.setSelectedItem(null);
        }
        Component ec = comboDiffFileName.getEditor().getEditorComponent();
        if (ec instanceof JTextField tf) {
            tf.setText(use);
        }
    }

    /** 保存済み履歴（改行区切り）を DIFF ファイル名コンボ候補へ反映する。 */
    private void applyDiffFileNameHistory(String savedHistory) {
        DefaultComboBoxModel<String> model = (DefaultComboBoxModel<String>) comboDiffFileName.getModel();
        String raw = savedHistory == null ? "" : savedHistory;
        if (raw.isBlank()) {
            return;
        }
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        for (int i = 0; i < model.getSize(); i++) {
            String s = model.getElementAt(i);
            if (s != null && !s.trim().isEmpty()) {
                merged.add(s.trim());
            }
        }
        for (String line : raw.split("\\R")) {
            String s = line == null ? "" : line.trim();
            if (!s.isEmpty()) {
                merged.add(s);
            }
        }
        model.removeAllElements();
        int count = 0;
        for (String s : merged) {
            model.addElement(s);
            count++;
            if (count >= DIFF_FILE_NAME_HISTORY_LIMIT) {
                break;
            }
        }
    }

    /** 現在の DIFF ファイル名コンボ状態を履歴（改行区切り）として保存用に直列化。 */
    private String serializeDiffFileNameHistory() {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        String current = currentDiffFileNameText();
        if (!current.isEmpty()) {
            values.add(current);
        }
        DefaultComboBoxModel<String> model = (DefaultComboBoxModel<String>) comboDiffFileName.getModel();
        for (int i = 0; i < model.getSize(); i++) {
            String s = model.getElementAt(i);
            if (s != null && !s.trim().isEmpty()) {
                values.add(s.trim());
            }
            if (values.size() >= DIFF_FILE_NAME_HISTORY_LIMIT) {
                break;
            }
        }
        return String.join(System.lineSeparator(), values);
    }

    private String currentDiffFileNameText() {
        Component ec = comboDiffFileName.getEditor().getEditorComponent();
        if (ec instanceof JTextField tf) {
            return tf.getText().trim();
        }
        Object o = comboDiffFileName.getSelectedItem();
        return o == null ? "" : o.toString().trim();
    }

    private static String propOrEmpty(Properties p, String key) {
        String v = p.getProperty(key);
        return v != null ? v : "";
    }

    private Properties collectUiState() {
        Properties p = new Properties();
        p.setProperty(UiStateStore.K_BEFORE_PROJECT, tfBeforeProject.getText());
        p.setProperty(UiStateStore.K_BEFORE_COPY_DEST, tfBeforeCopyDest.getText());
        p.setProperty(UiStateStore.K_BEFORE_ADDITIONAL, taBeforeAdditional.getText());
        p.setProperty(UiStateStore.K_BEFORE_TARGETS, PathGridTables.toStoredMultiline(tableBeforeTargets));
        p.setProperty(UiStateStore.K_BEFORE_COPY_LIST, PathGridTables.toStoredMultiline(tableBeforeCopyList));
        p.setProperty(UiStateStore.K_BEFORE_DIFF_FOLDER, tfBeforeDiffFolder.getText());
        p.setProperty(UiStateStore.K_BEFORE_DIFF_PATH_SHAPE, beforeDiffPathFolderOnly ? "folder" : "file");
        p.setProperty(UiStateStore.K_DIFF_PATH_SHAPE_MODE, diffPathShapeUseButtonsOnly ? "buttons" : "csvBefore");

        p.setProperty(UiStateStore.K_AFTER_PROJECT, tfAfterProject.getText());
        p.setProperty(UiStateStore.K_AFTER_COPY_DEST, tfAfterCopyDest.getText());
        p.setProperty(UiStateStore.K_AFTER_FEATURE, tfFeatureName.getText());
        p.setProperty(UiStateStore.K_AFTER_ADDITIONAL, taAfterAdditional.getText());
        p.setProperty(UiStateStore.K_AFTER_TARGETS, PathGridTables.toStoredMultiline(tableAfterTargets));
        p.setProperty(UiStateStore.K_AFTER_COPY_LIST, PathGridTables.toStoredMultiline(tableAfterCopyList));
        p.setProperty(UiStateStore.K_AFTER_DIFF_FOLDER, tfAfterDiffFolder.getText());

        p.setProperty(UiStateStore.K_WINMERGE_PATH, tfWinMerge.getText());
        p.setProperty(UiStateStore.K_DIFF_OUTPUT_FOLDER, tfDiffOutputFolder.getText());
        p.setProperty(UiStateStore.K_DIFF_FILE_NAME, currentDiffFileNameText());
        p.setProperty(UiStateStore.K_DIFF_FILE_NAME_HISTORY, serializeDiffFileNameHistory());
        p.setProperty(UiStateStore.K_EXTRACT_SCRIPT, selectedExtractScriptFile());

        double ntp = dividerProportion(namesTargetPathsSplit);
        if (!Double.isNaN(ntp)) {
            p.setProperty(UiStateStore.K_SPLIT_NAMES_TARGET_PATHS, String.valueOf(ntp));
        }
        double tcp = dividerProportion(pathTablesSplit);
        if (!Double.isNaN(tcp)) {
            p.setProperty(UiStateStore.K_SPLIT_TARGETS_COPY, String.valueOf(tcp));
        }
        double ml = dividerProportion(mainLogSplit);
        if (!Double.isNaN(ml)) {
            p.setProperty(UiStateStore.K_SPLIT_MAIN_LOG, String.valueOf(ml));
        }
        return p;
    }

    private void persistUiStateQuietly() {
        try {
            UiStateStore.save(collectUiState());
        } catch (IOException ex) {
            System.err.println("UI状態の保存に失敗しました: " + UiStateStore.stateFile() + " — " + ex.getMessage());
        }
    }

    /**
     * 移行前／移行後ともに「プロジェクト | コピー先」を同一行に配置。
     * その下に機能名・抽出スクリプト・対象パス群を並べる。
     */
    private JPanel buildMainGrid() {
        JPanel p = new JPanel(new GridBagLayout());
        int y = 0;

        y = addProjectAndCopyDestRow(p, y, "移行前 プロジェクト", tfBeforeProject, "移行前 コピー先", tfBeforeCopyDest);
        y = addProjectAndCopyDestRow(p, y, "移行後 プロジェクト", tfAfterProject, "移行後 コピー先", tfAfterCopyDest);
        y = addFeatureNameRow(p, y);
        y = addNamesAndPathsSplitRow(p, y);
        y = addTwinDiffFolderColumns(p, y);
        y = addFullWidthPlainFieldRow(p, y, "WinMergeパス", tfWinMerge);
        y = addDiffOutputAndAcquireRow(p, y);
        return p;
    }

    /**
     * 「プロジェクト」「コピー先」を同一行に配置（各入力右端にフォルダボタン）。
     * 左右は {@link GridLayout} で等幅にし、移行前／移行後でテキストボックス幅がずれないようにする。
     */
    private int addProjectAndCopyDestRow(JPanel p, int y,
            String leftLabel, JTextField leftField,
            String rightLabel, JTextField rightField) {
        JPanel row = new JPanel(new GridLayout(1, 2, TWIN_GRID_COLUMN_GAP_PX, 0));
        row.setOpaque(false);
        row.add(buildLabeledPathFieldHalf(leftLabel, leftField));
        row.add(buildLabeledPathFieldHalf(rightLabel, rightField));
        return placeFullWidthInner(p, y, row);
    }

    /** ラベル（固定幅列）＋伸縮するパス入力＋エクスプローラボタンの 1 ブロック */
    private JPanel buildLabeledPathFieldHalf(String labelText, JTextField field) {
        JPanel strip = new JPanel(new GridBagLayout());
        strip.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.gridx = 0;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = LABEL_INSETS;
        strip.add(alignedLabelCell(labelText), c);
        c.gridx = 1;
        c.weightx = 1.0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = INSETS;
        strip.add(field, c);
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.insets = INSETS;
        strip.add(explorerIconButton(field), c);
        return strip;
    }

    /** 対象パス（テキスト）と、その下のコピー元／コピー先フォルダ {@link JSplitPane} を縦分割 */
    private int addNamesAndPathsSplitRow(JPanel p, int y) {
        JPanel namesPanel = buildTwinTargetFileNamePanel();
        namesPanel.setMinimumSize(new Dimension(0, 88));

        JSplitPane pathsInner = buildPathTablesSplitPane();

        namesTargetPathsSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, namesPanel, pathsInner);
        namesTargetPathsSplit.setResizeWeight(0.26);
        namesTargetPathsSplit.setContinuousLayout(true);
        namesTargetPathsSplit.setOneTouchExpandable(true);
        namesTargetPathsSplit.setBorder(null);

        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = y;
        gc.gridwidth = 6;
        gc.weightx = 1.0;
        gc.weighty = 1.0;
        gc.fill = GridBagConstraints.BOTH;
        gc.anchor = GridBagConstraints.PAGE_START;
        gc.insets = PATH_TABLES_SPLIT_ROW_INSETS;
        p.add(namesTargetPathsSplit, gc);
        return y + 1;
    }

    private JPanel buildTwinTargetFileNamePanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        JScrollPane sL = new JScrollPane(taBeforeAdditional);
        JScrollPane sR = new JScrollPane(taAfterAdditional);

        GridBagConstraints gc = new GridBagConstraints();
        gc.gridy = 0;
        gc.gridx = 0;
        gc.gridwidth = 3;
        gc.anchor = GridBagConstraints.LINE_START;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.weightx = 1.0;
        gc.weighty = 0;
        gc.insets = LABEL_INSETS;
        panel.add(new JLabel("移行前 対象ファイル（パス または ファイル名）"), gc);
        gc.gridx = 3;
        gc.gridwidth = 3;
        panel.add(new JLabel("移行後 対象ファイル（パス または ファイル名）"), gc);

        gc.gridy = 1;
        gc.gridx = 0;
        gc.gridwidth = 3;
        gc.weightx = 1.0;
        gc.weighty = 1.0;
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = INSETS;
        panel.add(sL, gc);
        gc.gridx = 3;
        gc.gridwidth = 3;
        panel.add(sR, gc);
        return panel;
    }

    /** コピー元〜コピー先フォルダを縦 {@link JSplitPane} で分割（{@link #pathTablesSplit} を設定） */
    private JSplitPane buildPathTablesSplitPane() {
        JPanel upper = new JPanel(new BorderLayout());
        JPanel targetsPanel = createTwinPathGridPanel(
                "移行前 コピー元フォルダ", tableBeforeTargets,
                "移行後 コピー元フォルダ", tableAfterTargets,
                btnCollect,
                null,
                null);
        targetsPanel.setBorder(BorderFactory.createEmptyBorder(0, 0, PATH_TABLES_SPLIT_PAD_ABOVE_DIVIDER, 0));
        upper.add(targetsPanel, BorderLayout.CENTER);

        JPanel lower = new JPanel(new BorderLayout());
        JPanel copyActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        copyActions.setOpaque(false);
        copyActions.add(btnClearCopyDest);
        copyActions.add(btnCopy);
        JPanel copyPanel = createTwinPathGridPanel(
                "移行前 コピー先フォルダ", tableBeforeCopyList,
                "移行後 コピー先フォルダ", tableAfterCopyList,
                copyActions,
                tfCopyDestFilterBefore,
                tfCopyDestFilterAfter);
        copyPanel.setBorder(BorderFactory.createEmptyBorder(PATH_TABLES_SPLIT_PAD_COPY_STRIP_TOP, 0, 0, 0));
        JPanel copyBlock = new JPanel(new BorderLayout());
        copyBlock.setOpaque(false);
        copyBlock.add(copyPanel, BorderLayout.CENTER);
        JPanel presetStrip = buildCopyDestFilterPresetStrip();
        if (presetStrip != null) {
            copyBlock.add(presetStrip, BorderLayout.SOUTH);
        }
        lower.add(copyBlock, BorderLayout.CENTER);

        upper.setMinimumSize(new Dimension(0, 96));
        lower.setMinimumSize(new Dimension(0, 96));

        pathTablesSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, upper, lower);
        pathTablesSplit.setResizeWeight(0.40);
        pathTablesSplit.setContinuousLayout(true);
        pathTablesSplit.setOneTouchExpandable(true);
        pathTablesSplit.setBorder(null);
        return pathTablesSplit;
    }

    /**
     * コピー先テーブル直下のフル幅 1 行（{@link CopyDestFilterPresetConfig}）。プリセットが無ければ {@code null}。
     */
    private JPanel buildCopyDestFilterPresetStrip() {
        if (copyDestFilterPresetConfig.getPresets().isEmpty()) {
            return null;
        }
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        String labelText = copyDestFilterPresetConfig.getStripLabel();
        if (labelText.isEmpty()) {
            labelText = "フィルタ";
        }
        row.add(new JLabel(labelText), BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.setOpaque(false);
        for (CopyDestFilterPresetConfig.Preset p : copyDestFilterPresetConfig.getPresets()) {
            CopyDestFilterPresetConfig.Preset preset = p;
            JButton b = new JButton(preset.buttonLabel());
            String fbTip = preset.filterBefore().isEmpty() ? "(空)" : preset.filterBefore();
            String faTip = preset.filterAfter().isEmpty() ? "(空)" : preset.filterAfter();
            b.setToolTipText("移行前: " + fbTip + " ／ 移行後: " + faTip);
            b.addActionListener(e -> applyCopyDestFilterPreset(preset.filterBefore(), preset.filterAfter()));
            buttons.add(b);
        }
        row.add(buttons, BorderLayout.CENTER);
        row.setBorder(BorderFactory.createEmptyBorder(
                8, LABEL_INSETS.left, INSETS.bottom, LABEL_INSETS.right));
        return row;
    }

    private void applyCopyDestFilterPreset(String filterBefore, String filterAfter) {
        tfCopyDestFilterBefore.setText(filterBefore != null ? filterBefore : "");
        tfCopyDestFilterAfter.setText(filterAfter != null ? filterAfter : "");
        SwingUtilities.invokeLater(this::selectFirstVisibleRowInCopyDestTables);
    }

    /** フィルタ後の表示順で、移行前／移行後コピー先テーブルそれぞれの先頭行を選択する */
    private void selectFirstVisibleRowInCopyDestTables() {
        selectFirstVisibleRowIfAny(tableBeforeCopyList);
        selectFirstVisibleRowIfAny(tableAfterCopyList);
    }

    private static void selectFirstVisibleRowIfAny(JTable table) {
        int n = table.getRowCount();
        if (n > 0) {
            table.setRowSelectionInterval(0, 0);
            table.scrollRectToVisible(table.getCellRect(0, PathGridTables.COL_FILE_NAME, true));
        } else {
            table.clearSelection();
        }
    }

    /**
     * {@code trailingRightHeader} があれば「移行後」側ラベル行の右端に配置（抽出コンボ＋ボタン／コピーボタン等）。
     * {@code filterLeft} / {@code filterRight} が両方非 null のとき、下段テーブルと同じ左右 2 列に分け、各列先頭にラベル＋フィルタを置く（移行後ラベルが右列の上端と揃う）。
     */
    private JPanel createTwinPathGridPanel(String lblL, JTable tblL, String lblR, JTable tblR,
            JComponent trailingRightHeader, JTextField filterLeft, JTextField filterRight) {
        JScrollPane sL = new JScrollPane(tblL);
        JScrollPane sR = new JScrollPane(tblR);
        sL.setMinimumSize(PATH_GRID_SCROLL_MIN);
        sR.setMinimumSize(PATH_GRID_SCROLL_MIN);

        int g = TWIN_GRID_COLUMN_GAP_PX;
        final JPanel headerRow;
        if (filterLeft != null && filterRight != null) {
            /* 下のテーブル行と同じ 1 行 2 列（同一 hgap）。各列内はラベル固定・フィルタが CENTER で横に伸縮 */
            headerRow = new JPanel(new GridLayout(1, 2, g, 0));
            headerRow.setOpaque(false);
            JPanel leftHead = new JPanel(new BorderLayout(8, 0));
            leftHead.setOpaque(false);
            leftHead.add(new JLabel(lblL), BorderLayout.WEST);
            leftHead.add(filterLeft, BorderLayout.CENTER);
            headerRow.add(leftHead);
            JPanel rightHead = new JPanel(new BorderLayout(8, 0));
            rightHead.setOpaque(false);
            JPanel rightInner = new JPanel(new BorderLayout(8, 0));
            rightInner.setOpaque(false);
            rightInner.add(new JLabel(lblR), BorderLayout.WEST);
            rightInner.add(filterRight, BorderLayout.CENTER);
            rightHead.add(rightInner, BorderLayout.CENTER);
            if (trailingRightHeader != null) {
                rightHead.add(trailingRightHeader, BorderLayout.EAST);
            }
            headerRow.add(rightHead);
        } else {
            headerRow = new JPanel(new GridLayout(1, 2, g, 0));
            headerRow.setOpaque(false);
            JPanel leftHead = new JPanel(new BorderLayout());
            leftHead.setOpaque(false);
            leftHead.add(new JLabel(lblL), BorderLayout.WEST);
            headerRow.add(leftHead);
            JPanel rightHeadCell = new JPanel(new BorderLayout());
            rightHeadCell.setOpaque(false);
            if (trailingRightHeader != null) {
                JPanel rh = new JPanel(new BorderLayout(10, 0));
                rh.setOpaque(false);
                rh.add(new JLabel(lblR), BorderLayout.WEST);
                rh.add(trailingRightHeader, BorderLayout.EAST);
                rightHeadCell.add(rh, BorderLayout.CENTER);
            } else {
                rightHeadCell.add(new JLabel(lblR), BorderLayout.WEST);
            }
            headerRow.add(rightHeadCell);
        }

        JPanel dataRow = new JPanel(new GridLayout(1, 2, g, 0));
        dataRow.setOpaque(false);
        dataRow.add(sL);
        dataRow.add(sR);

        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        headerRow.setBorder(BorderFactory.createEmptyBorder(
                LABEL_INSETS.top, LABEL_INSETS.left, LABEL_INSETS.bottom, LABEL_INSETS.right));
        dataRow.setBorder(BorderFactory.createEmptyBorder(
                INSETS.top, INSETS.left, INSETS.bottom, INSETS.right));
        panel.add(headerRow, BorderLayout.NORTH);
        panel.add(dataRow, BorderLayout.CENTER);
        return panel;
    }

    /** メイン 6 列グリッドの 1 行ぶんに、内側パネル（ラベル直後にテキストが続く）を載せる */
    private int placeFullWidthInner(JPanel parent, int y, JPanel innerRow) {
        innerRow.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = y;
        gc.gridwidth = 6;
        gc.weightx = 1.0;
        gc.weighty = 0;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.PAGE_START;
        gc.insets = INSETS;
        parent.add(innerRow, gc);
        return y + 1;
    }

    private static JPanel alignedLabelCell(String text) {
        JLabel lb = new JLabel(text);
        lb.setHorizontalAlignment(SwingConstants.RIGHT);
        JPanel cell = new JPanel(new BorderLayout());
        cell.setOpaque(false);
        cell.add(lb, BorderLayout.CENTER);
        int w = LabelColumnMetrics.WIDTH_PX;
        int h = lb.getPreferredSize().height;
        Dimension d = new Dimension(w, h);
        cell.setPreferredSize(d);
        cell.setMinimumSize(d);
        cell.setMaximumSize(d);
        return cell;
    }

    /** ラベル | パス入力 | エクスプローラ（フォルダアイコン）— テキストはラベルに続けて左寄せ */
    private int addFullWidthPathRow(JPanel p, int y, String labelText, JTextField tf) {
        JButton openBtn = explorerIconButton(tf);
        JPanel row = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.gridx = 0;
        c.anchor = GridBagConstraints.LINE_START;
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        c.insets = LABEL_INSETS;
        row.add(alignedLabelCell(labelText), c);
        c.gridx = 1;
        c.weightx = 1.0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = INSETS;
        row.add(tf, c);
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.insets = INSETS;
        row.add(openBtn, c);
        return placeFullWidthInner(p, y, row);
    }

    /** 移行前／移行後 DIFF対象パス。{@link GridLayout} で左右を厳密に半々に分割する */
    private int addTwinDiffFolderColumns(JPanel p, int y) {
        int g = TWIN_GRID_COLUMN_GAP_PX;

        JPanel labelsRow = new JPanel(new GridLayout(1, 2, g, 0));
        labelsRow.setOpaque(false);
        JPanel cellLbL = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        cellLbL.setOpaque(false);
        cellLbL.setBorder(BorderFactory.createEmptyBorder(
                LABEL_INSETS.top, LABEL_INSETS.left, LABEL_INSETS.bottom, LABEL_INSETS.right));
        cellLbL.add(new JLabel("移行前 DIFF対象パス"));
        btnBeforeDiffPathFile.setToolTipText(
                "移行前・移行後とも「ファイル名+フォルダ」で DIFF パスを組み立てます（ボタン優先モード）");
        btnBeforeDiffPathFolder.setToolTipText(
                "移行前・移行後とも「フォルダ列のみ」で DIFF パスを組み立てます（ボタン優先モード）");
        pinButtonWidth(btnBeforeDiffPathFile, 76);
        pinButtonWidth(btnBeforeDiffPathFolder, 76);
        cellLbL.add(btnBeforeDiffPathFile);
        cellLbL.add(btnBeforeDiffPathFolder);
        btnBeforeDiffPathFile.addActionListener(e -> {
            diffPathShapeUseButtonsOnly = true;
            beforeDiffPathFolderOnly = false;
            applyBothDiffTargetsFromCurrentSelections();
        });
        btnBeforeDiffPathFolder.addActionListener(e -> {
            diffPathShapeUseButtonsOnly = true;
            beforeDiffPathFolderOnly = true;
            applyBothDiffTargetsFromCurrentSelections();
        });
        JPanel cellLbR = new JPanel(new BorderLayout());
        cellLbR.setOpaque(false);
        cellLbR.setBorder(BorderFactory.createEmptyBorder(
                LABEL_INSETS.top, LABEL_INSETS.left, LABEL_INSETS.bottom, LABEL_INSETS.right));
        cellLbR.add(new JLabel("移行後 DIFF対象パス"), BorderLayout.WEST);
        labelsRow.add(cellLbL);
        labelsRow.add(cellLbR);

        JPanel fieldsRow = new JPanel(new GridLayout(1, 2, g, 0));
        fieldsRow.setOpaque(false);
        fieldsRow.setBorder(BorderFactory.createEmptyBorder(
                INSETS.top, INSETS.left, INSETS.bottom, INSETS.right));
        fieldsRow.add(tfBeforeDiffFolder);
        fieldsRow.add(tfAfterDiffFolder);

        JPanel twin = new JPanel(new BorderLayout(0, 4));
        twin.setOpaque(false);
        twin.add(labelsRow, BorderLayout.NORTH);
        twin.add(fieldsRow, BorderLayout.CENTER);

        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = y;
        gc.gridwidth = 6;
        gc.weightx = 1.0;
        gc.weighty = 0;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.anchor = GridBagConstraints.PAGE_START;
        gc.insets = INSETS;
        p.add(twin, gc);
        return y + 1;
    }

    /** ラベル | 入力のみ（WinMerge・機能名など） */
    private int addFullWidthPlainFieldRow(JPanel p, int y, String labelText, JTextField tf) {
        JPanel row = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.gridx = 0;
        c.anchor = GridBagConstraints.LINE_START;
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        c.insets = LABEL_INSETS;
        row.add(alignedLabelCell(labelText), c);
        c.gridx = 1;
        c.weightx = 1.0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = INSETS;
        row.add(tf, c);
        return placeFullWidthInner(p, y, row);
    }

    private JButton explorerIconButton(JTextField pathField) {
        JButton btn = new JButton(folderIcon());
        btn.setToolTipText("入力パスをエクスプローラで開く");
        btn.setFocusPainted(false);
        Icon ic = btn.getIcon();
        if (ic != null && ic.getIconWidth() > 0) {
            int pad = 4;
            btn.setPreferredSize(new Dimension(ic.getIconWidth() + pad * 2, ic.getIconHeight() + pad * 2));
        }
        btn.addActionListener(e -> openEnteredPathInExplorer(pathField));
        return btn;
    }

    private static Icon folderIcon() {
        if (cachedFolderIcon == null) {
            cachedFolderIcon = new SimpleFolderOutlineIcon(16, 16);
        }
        return cachedFolderIcon;
    }

    private void openEnteredPathInExplorer(JTextField pathField) {
        String raw = pathField.getText().trim();
        if (raw.isEmpty()) {
            JOptionPane.showMessageDialog(this, optionPaneCopyablePlain("パスが入力されていません。"), "エクスプローラで開く",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        Path path = Paths.get(raw).normalize();
        File file = path.toFile();
        if (!file.exists()) {
            JOptionPane.showMessageDialog(this, optionPaneCopyablePlain("パスが見つかりません:\n" + raw), "エクスプローラで開く",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        File folder = file.isDirectory() ? file : file.getParentFile();
        if (folder == null || !folder.exists()) {
            JOptionPane.showMessageDialog(this, optionPaneCopyablePlain("フォルダを開けません:\n" + raw), "エクスプローラで開く",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(folder);
            } else {
                openFolderOsFallback(folder);
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    optionPaneCopyablePlain("エクスプローラで開けませんでした:\n" + ex.getMessage()),
                    "エクスプローラで開く",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private static void openFolderOsFallback(File folder) throws IOException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            new ProcessBuilder("explorer.exe", folder.getAbsolutePath()).start();
        } else if (os.contains("mac")) {
            new ProcessBuilder("open", folder.getAbsolutePath()).start();
        } else {
            new ProcessBuilder("xdg-open", folder.getAbsolutePath()).start();
        }
    }

    /** 機能名の右側に「抽出処理用 Groovy」コンボと抽出ボタンを配置 */
    private int addFeatureNameRow(JPanel p, int y) {
        JPanel extractLeft = new JPanel(new GridBagLayout());
        extractLeft.setOpaque(false);
        GridBagConstraints ec = new GridBagConstraints();
        ec.gridy = 0;
        ec.gridx = 0;
        ec.weightx = 0;
        ec.fill = GridBagConstraints.NONE;
        ec.anchor = GridBagConstraints.LINE_START;
        ec.insets = new Insets(0, 0, 0, 8);
        extractLeft.add(new JLabel("抽出処理用 Groovy"), ec);
        ec.gridx = 1;
        ec.weightx = 1.0;
        ec.fill = GridBagConstraints.HORIZONTAL;
        ec.insets = new Insets(0, 0, 0, 0);
        extractLeft.add(comboExtractScript, ec);
        JPanel extractTrailing = new JPanel(new BorderLayout());
        extractTrailing.setOpaque(false);
        extractTrailing.add(extractLeft, BorderLayout.CENTER);
        JPanel extractBtnWrap = new JPanel(new BorderLayout());
        extractBtnWrap.setOpaque(false);
        extractBtnWrap.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
        extractBtnWrap.add(btnExtract, BorderLayout.CENTER);
        extractTrailing.add(extractBtnWrap, BorderLayout.EAST);

        JPanel row = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.gridx = 0;
        c.anchor = GridBagConstraints.LINE_START;
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        c.insets = LABEL_INSETS;
        row.add(alignedLabelCell("機能名"), c);
        c.gridx = 1;
        c.weightx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = INSETS;
        tfFeatureName.setPreferredSize(new Dimension(220, tfFeatureName.getPreferredSize().height));
        tfFeatureName.setMinimumSize(new Dimension(180, tfFeatureName.getPreferredSize().height));
        row.add(tfFeatureName, c);
        c.gridx = 2;
        c.weightx = 1.0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = INSETS;
        row.add(extractTrailing, c);
        return placeFullWidthInner(p, y, row);
    }

    private static void pinButtonWidth(JButton btn, int widthPx) {
        int h = btn.getPreferredSize().height;
        Dimension d = new Dimension(widthPx, h);
        btn.setPreferredSize(d);
        btn.setMinimumSize(d);
        btn.setMaximumSize(d);
    }

    /**
     * {@code folderOnly} が真ならフォルダ列のみの相対パス、偽ならファイル名＋フォルダ相当の {@link BeforeCopyDestDiffFileNameRulesConfig.RowKind}。
     */
    private static BeforeCopyDestDiffFileNameRulesConfig.RowKind rowKindFromFolderOnlyButton(boolean folderOnly) {
        return folderOnly
                ? BeforeCopyDestDiffFileNameRulesConfig.RowKind.FOLDER
                : BeforeCopyDestDiffFileNameRulesConfig.RowKind.FILE;
    }

    /**
     * コピー先テーブルの選択変更・クリックに連動して DIFF 関連フィールドを更新する。
     * <ul>
     *   <li><strong>移行前</strong>: {@link #diffPathShapeUseButtonsOnly} を {@code false}（CSV 優先モード）にし、
     *       DIFF ファイル名コンボ・移行後行同期（ルール第4列）・両方の DIFF パスを更新</li>
     *   <li><strong>移行後</strong>: モードは変えず、移行後 DIFF パスのみ更新（形状は {@link #resolvedDiffPathShapeForBothSides()}）</li>
     * </ul>
     */
    private void installCopyDestSelectionSync() {
        MouseAdapter copyDestMouseSync = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (!(e.getSource() instanceof JTable src)) {
                    return;
                }
                int viewRow = src.rowAtPoint(e.getPoint());
                if (viewRow < 0) {
                    return;
                }
                if (src == tableBeforeCopyList) {
                    if (src.isRowSelected(viewRow)) {
                        final int row = viewRow;
                        SwingUtilities.invokeLater(() -> onBeforeCopyDestCellPressed(row));
                    }
                } else if (src == tableAfterCopyList) {
                    if (src.isRowSelected(viewRow)) {
                        final int row = viewRow;
                        SwingUtilities.invokeLater(() -> applyAfterDiffFromViewRow(row));
                    }
                }
            }
        };
        tableBeforeCopyList.addMouseListener(copyDestMouseSync);
        tableAfterCopyList.addMouseListener(copyDestMouseSync);
        tableBeforeCopyList.getSelectionModel().addListSelectionListener(this::onBeforeCopyDestSelectionChanged);
        tableAfterCopyList.getSelectionModel().addListSelectionListener(this::onAfterCopyDestSelectionChanged);
    }

    /**
     * 移行前コピー先の同一行上でセルをクリックしたあとに実行する（{@link ListSelectionListener} が動かない場合の補完）。
     */
    private void onBeforeCopyDestCellPressed(int viewRow) {
        diffPathShapeUseButtonsOnly = false;
        applyBeforeDiffFromViewRow(viewRow);
        BeforeCopyDestDiffFileNameRulesConfig.Rule matched = applyBeforeCopyDestDiffFileNameFromSelection(viewRow);
        syncAfterCopyDestSelectionFromBefore(viewRow, matched);
        applyAfterDiffFromSelectedRow();
    }

    private void onBeforeCopyDestSelectionChanged(ListSelectionEvent e) {
        if (e.getValueIsAdjusting()) {
            return;
        }
        diffPathShapeUseButtonsOnly = false;
        applySelectedCopyDestToDiffPath(tableBeforeCopyList, tfBeforeCopyDest, tfBeforeDiffFolder);
        int sr = tableBeforeCopyList.getSelectedRow();
        if (sr >= 0) {
            BeforeCopyDestDiffFileNameRulesConfig.Rule matched = applyBeforeCopyDestDiffFileNameFromSelection(sr);
            syncAfterCopyDestSelectionFromBefore(sr, matched);
        }
        applyAfterDiffFromSelectedRow();
    }

    /**
     * 移行後「コピー先」を選択する。マッチしたルールの<strong>第4列</strong>のみを使う（
     * {@link BeforeCopyDestDiffFileNameRulesConfig#expandDollarExpressions} 済み）。
     * 移行後グリッド各行ではファイル名列・フォルダ列の両方を {@link BeforeCopyDestDiffFileNameRulesConfig#matchesAfterCopyDestSearch} する。
     * ルールに当たらない・第4列が空・ヒット 0 件のときは移行後の選択は変更しない。
     * <p>ヒット後は選択リスナーのタイミングでパスがずれることがあるため、{@code invokeLater} で移行後 DIFF を組み直す
     * （形状は {@link #resolvedDiffPathShapeForBothSides()}）。
     */
    private void syncAfterCopyDestSelectionFromBefore(
            int viewRow, BeforeCopyDestDiffFileNameRulesConfig.Rule matchedRule) {
        if (viewRow < 0 || matchedRule == null) {
            return;
        }
        String fn = Objects.toString(tableBeforeCopyList.getValueAt(viewRow, PathGridTables.COL_FILE_NAME), "");
        String folder = Objects.toString(tableBeforeCopyList.getValueAt(viewRow, PathGridTables.COL_PATH), "");

        String raw4 = matchedRule.afterCopyDestSearchNeedle();
        String needle4 = BeforeCopyDestDiffFileNameRulesConfig.expandDollarExpressions(
                raw4 == null ? "" : raw4, fn, folder).trim();
        if (needle4.isEmpty()) {
            if (debugBeforeCopyDiffRules()) {
                logBeforeCopyDiffRulesLine("sync after: CSV column 4 empty after expand — skip selection");
            }
            return;
        }
        int h4 = selectAfterCopyDestRowsBySearchNeedle(needle4);
        if (debugBeforeCopyDiffRules()) {
            logBeforeCopyDiffRulesLine(String.format(Locale.ROOT,
                    "sync after: CSV column 4 -> \"%s\" -> %d hit(s) (file+folder columns)",
                    dbgOneLine(needle4), h4));
        }
        if (h4 <= 0) {
            return;
        }
        SwingUtilities.invokeLater(this::applyAfterDiffFromSelectedRow);
    }

    /**
     * 移行前コピー先の表示行に対し、ルール CSV の<strong>先頭一致</strong>で DIFF ファイル名コンボを設定する（一致なしなら変更なし）。
     * <p>デバッグ: ログに {@code [beforeCopyDiffRules]} を出す（{@code -Dmigration-diff-tools.debugBeforeCopyDiffRules=false} で無効）。
     *
     * @return 採用したルール（なければ {@code null}。第4列同期のために返す）
     */
    private BeforeCopyDestDiffFileNameRulesConfig.Rule applyBeforeCopyDestDiffFileNameFromSelection(int viewRow) {
        boolean dbg = debugBeforeCopyDiffRules();
        if (beforeCopyDestDiffFileNameRulesConfig.getRules().isEmpty()) {
            if (dbg) {
                logBeforeCopyDiffRulesLine("skip: rule list empty (" + BeforeCopyDestDiffFileNameRulesConfig.FILE_NAME + ")");
            }
            return null;
        }
        if (viewRow < 0) {
            return null;
        }
        String fn = Objects.toString(tableBeforeCopyList.getValueAt(viewRow, PathGridTables.COL_FILE_NAME), "");
        String folder = Objects.toString(tableBeforeCopyList.getValueAt(viewRow, PathGridTables.COL_PATH), "");
        if (dbg) {
            logBeforeCopyDiffRulesLine(String.format(Locale.ROOT,
                    "evaluate viewRow=%d file=\"%s\" folder=\"%s\"",
                    viewRow, dbgOneLine(fn), dbgOneLine(folder)));
        }
        int nRule = 0;
        for (BeforeCopyDestDiffFileNameRulesConfig.Rule r : beforeCopyDestDiffFileNameRulesConfig.getRules()) {
            nRule++;
            boolean hit = BeforeCopyDestDiffFileNameRulesConfig.matches(r, fn, folder);
            if (dbg) {
                logBeforeCopyDiffRulesLine(String.format(Locale.ROOT,
                        "rule #%d %s pattern=\"%s\" -> %s",
                        nRule, r.kind(), dbgOneLine(r.matchRaw()), hit ? "MATCH (use this rule)" : "no"));
            }
            if (hit) {
                String text = BeforeCopyDestDiffFileNameRulesConfig.expandTemplate(r, fn, folder);
                if (dbg) {
                    logBeforeCopyDiffRulesLine("expandTemplate -> \"" + dbgOneLine(text) + "\"");
                }
                applyDiffFileNameSelection(text);
                return r;
            }
        }
        if (dbg) {
            logBeforeCopyDiffRulesLine("no rule matched (DIFF combo unchanged)");
        }
        return null;
    }

    private static boolean debugBeforeCopyDiffRules() {
        return Boolean.parseBoolean(System.getProperty(
                "migration-diff-tools.debugBeforeCopyDiffRules", "true"));
    }

    private void logBeforeCopyDiffRulesLine(String msg) {
        taLog.append("[beforeCopyDiffRules] ");
        taLog.append(msg);
        taLog.append("\n");
        taLog.setCaretPosition(taLog.getDocument().getLength());
    }

    private static String dbgOneLine(String s) {
        if (s == null) {
            return "";
        }
        return s.replace('\r', ' ').replace('\n', ' ').replace('"', '\'');
    }

    /**
     * 移行後コピー先テーブルで、{@code needle} がファイル名列またはフォルダ列のどちらかに一致する表示行をすべて選択する。
     * 照合は {@link BeforeCopyDestDiffFileNameRulesConfig#matchesAfterCopyDestSearch}。
     * {@code needle} が空なら {@code 0}（選択は変更しない）。ヒット件数を返す。
     */
    private int selectAfterCopyDestRowsBySearchNeedle(String needle) {
        if (needle == null || needle.isBlank()) {
            return 0;
        }
        List<Integer> hits = new ArrayList<>();
        int n = tableAfterCopyList.getRowCount();
        for (int vr = 0; vr < n; vr++) {
            String afn = Objects.toString(tableAfterCopyList.getValueAt(vr, PathGridTables.COL_FILE_NAME), "");
            String afolder = Objects.toString(tableAfterCopyList.getValueAt(vr, PathGridTables.COL_PATH), "");
            if (BeforeCopyDestDiffFileNameRulesConfig.matchesAfterCopyDestSearch(needle, afn, afolder)) {
                hits.add(vr);
            }
        }
        if (hits.isEmpty()) {
            return 0;
        }
        ListSelectionModel sm = tableAfterCopyList.getSelectionModel();
        sm.setValueIsAdjusting(true);
        try {
            sm.clearSelection();
            for (int r : hits) {
                sm.addSelectionInterval(r, r);
            }
        } finally {
            sm.setValueIsAdjusting(false);
        }
        int lead = hits.get(0);
        tableAfterCopyList.scrollRectToVisible(tableAfterCopyList.getCellRect(lead, 0, true));
        return hits.size();
    }

    private void onAfterCopyDestSelectionChanged(ListSelectionEvent e) {
        if (e.getValueIsAdjusting()) {
            return;
        }
        applySelectedCopyDestToDiffPath(tableAfterCopyList, tfAfterCopyDest, tfAfterDiffFolder);
    }

    private void applySelectedCopyDestToDiffPath(
            JTable table,
            JTextField copyDestRootField,
            JTextField diffTargetField) {
        int sr = table.getSelectedRow();
        if (sr < 0) {
            return;
        }
        if (table == tableBeforeCopyList) {
            applyBeforeDiffFromViewRow(sr);
        } else {
            applyAfterDiffFromViewRow(sr);
        }
    }

    /**
     * 移行前・移行後の DIFF 対象で共通に使うパス形状。
     * ボタン優先モードなら {@link #beforeDiffPathFolderOnly} のみ。
     * それ以外は<strong>移行前の現在選択行</strong>だけでルールCSVを評価し第1列を採用（不一致ならボタンにフォールバック）。
     */
    private BeforeCopyDestDiffFileNameRulesConfig.RowKind resolvedDiffPathShapeForBothSides() {
        if (diffPathShapeUseButtonsOnly) {
            return rowKindFromFolderOnlyButton(beforeDiffPathFolderOnly);
        }
        int br = tableBeforeCopyList.getSelectedRow();
        if (br < 0) {
            return rowKindFromFolderOnlyButton(beforeDiffPathFolderOnly);
        }
        String fn = Objects.toString(tableBeforeCopyList.getValueAt(br, PathGridTables.COL_FILE_NAME), "");
        String folder = Objects.toString(tableBeforeCopyList.getValueAt(br, PathGridTables.COL_PATH), "");
        BeforeCopyDestDiffFileNameRulesConfig.Rule matched =
                beforeCopyDestDiffFileNameRulesConfig.findFirstMatch(fn, folder);
        if (matched != null) {
            return matched.kind();
        }
        return rowKindFromFolderOnlyButton(beforeDiffPathFolderOnly);
    }

    /** 移行前「ファイル」「フォルダ」ボタンと同じ基準で、移行前・移行後の DIFF対象パスをまとめて更新する */
    private void applyBothDiffTargetsFromCurrentSelections() {
        applyBeforeDiffFromSelectedRow();
        applyAfterDiffFromSelectedRow();
    }

    private void applyBeforeDiffFromSelectedRow() {
        applyBeforeDiffFromViewRow(tableBeforeCopyList.getSelectedRow());
    }

    private void applyAfterDiffFromSelectedRow() {
        applyAfterDiffFromViewRow(tableAfterCopyList.getSelectedRow());
    }

    /** 移行前 DIFF パスのみ更新（形状は {@link #resolvedDiffPathShapeForBothSides()} で両テーブル共通）。 */
    private void applyBeforeDiffFromViewRow(int viewRow) {
        if (viewRow < 0) {
            return;
        }
        BeforeCopyDestDiffFileNameRulesConfig.RowKind shape = resolvedDiffPathShapeForBothSides();
        applyCopyDestViewRowToDiffPath(tableBeforeCopyList, tfBeforeCopyDest, tfBeforeDiffFolder, viewRow, shape);
    }

    /** 移行後 DIFF パスのみ更新（形状は移行前と同じ {@link #resolvedDiffPathShapeForBothSides()}）。 */
    private void applyAfterDiffFromViewRow(int viewRow) {
        if (viewRow < 0) {
            return;
        }
        BeforeCopyDestDiffFileNameRulesConfig.RowKind shape = resolvedDiffPathShapeForBothSides();
        applyCopyDestViewRowToDiffPath(tableAfterCopyList, tfAfterCopyDest, tfAfterDiffFolder, viewRow, shape);
    }

    /**
     * 表示行 {@code viewRow} を基準に DIFF 対象パスを更新する。
     * {@code diffPathKind} は {@link #resolvedDiffPathShapeForBothSides()} で決めた共通形状。
     * 同一行が既に選ばれているときに列だけ変えた場合は {@link ListSelectionListener} が動かないため、
     * {@code mousePressed} からも呼ぶ。
     */
    private static void applyCopyDestViewRowToDiffPath(
            JTable table,
            JTextField copyDestRootField,
            JTextField diffTargetField,
            int viewRow,
            BeforeCopyDestDiffFileNameRulesConfig.RowKind diffPathKind) {
        if (viewRow < 0) {
            return;
        }
        Objects.requireNonNull(diffPathKind, "diffPathKind");
        Object vf = table.getValueAt(viewRow, PathGridTables.COL_FILE_NAME);
        Object vd = table.getValueAt(viewRow, PathGridTables.COL_PATH);
        String fn = vf == null ? "" : vf.toString();
        String folder = vd == null ? "" : vd.toString();
        boolean folderOnlyRel = diffPathKind == BeforeCopyDestDiffFileNameRulesConfig.RowKind.FOLDER;
        String rel;
        if (folderOnlyRel) {
            rel = PathGridTables.bindingRelativeFilePath("", folder).trim();
            if (rel.isEmpty()) {
                rel = ".";
            }
        } else {
            rel = PathGridTables.bindingRelativeFilePath(fn, folder).trim();
        }
        if (rel.isEmpty()) {
            return;
        }
        String rootRaw = copyDestRootField.getText().trim();
        if (rootRaw.isEmpty()) {
            return;
        }
        try {
            Path root = Paths.get(rootRaw).normalize().toAbsolutePath();
            Path selected = root.resolve(rel).normalize().toAbsolutePath();
            diffTargetField.setText(selected.toString());
        } catch (Exception ignored) {
            // 入力途中の不正パスなどは無視
        }
    }

    /** パステーブルのダブルクリック解決用（空・不正入力時は null） */
    private Path absoluteRootOrNull(JTextField tf) {
        String s = tf.getText();
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        try {
            return Paths.get(s.trim()).normalize().toAbsolutePath();
        } catch (Exception ignored) {
            return null;
        }
    }

    /** ラベル | DIFF出力フォルダ | DIFFファイル名 | DIFF取得（同一行） */
    private int addDiffOutputAndAcquireRow(JPanel p, int y) {
        JPanel row = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.gridx = 0;
        c.anchor = GridBagConstraints.LINE_START;
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        c.insets = LABEL_INSETS;
        row.add(alignedLabelCell("DIFF出力フォルダ"), c);
        c.gridx = 1;
        c.weightx = 1.0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = INSETS;
        row.add(tfDiffOutputFolder, c);
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = INSETS;
        row.add(explorerIconButton(tfDiffOutputFolder), c);
        c.gridx = 3;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = LABEL_INSETS;
        row.add(alignedLabelCell("DIFFファイル名"), c);
        c.gridx = 4;
        c.weightx = 1.0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = INSETS;
        row.add(comboDiffFileName, c);
        c.gridx = 5;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = INSETS;
        row.add(diffActionsPanel, c);
        return placeFullWidthInner(p, y, row);
    }

    private Map<String, Object> buildBinding() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("winMergePath", tfWinMerge.getText());

        m.put("beforeProjectPath", tfBeforeProject.getText());
        m.put("beforeCopyDestPath", tfBeforeCopyDest.getText());
        m.put("beforeAdditionalFiles", taBeforeAdditional.getText());
        m.put("beforeTargetFilePaths", PathGridTables.toBindingMultiline(tableBeforeTargets));
        m.put("beforeCopyDestList", PathGridTables.toBindingMultiline(tableBeforeCopyList));
        m.put("beforeDiffFolder", tfBeforeDiffFolder.getText());

        m.put("afterProjectPath", tfAfterProject.getText());
        m.put("afterCopyDestPath", tfAfterCopyDest.getText());
        m.put("afterFeatureName", tfFeatureName.getText());
        m.put("afterAdditionalFiles", taAfterAdditional.getText());
        m.put("afterTargetFilePaths", PathGridTables.toBindingMultiline(tableAfterTargets));
        m.put("afterCopyDestList", PathGridTables.toBindingMultiline(tableAfterCopyList));
        m.put("afterDiffFolder", tfAfterDiffFolder.getText());
        String diffName = currentDiffFileNameText();
        m.put("diffFileName", diffName);
        m.put("diffFileNameForFileDiff", diffName);
        m.put("diffFileNameForFolderDiff", diffName);
        m.put("diffOutputFolder", tfDiffOutputFolder.getText());
        return m;
    }

    private void runExtractScriptAsync() {
        if (!validateExtractRequiredInputs()) {
            return;
        }
        String script = selectedExtractScriptFile();
        if (script.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    optionPaneCopyablePlain("抽出スクリプトを選択してください。"),
                    "抽出",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        final Map<String, Object> binding = buildBinding();
        scheduleScriptUiFinish(script, () -> {
            String bp = Objects.toString(binding.get("beforeProjectPath"), "").trim();
            String ap = Objects.toString(binding.get("afterProjectPath"), "").trim();
            Path beforeRoot = Paths.get(bp).normalize().toAbsolutePath();
            Path afterRoot = Paths.get(ap).normalize().toAbsolutePath();
            Path beforeIdx = ProjectPathIndex.writeRecursiveFilePaths(beforeRoot);
            Path afterIdx = ProjectPathIndex.writeRecursiveFilePaths(afterRoot);
            binding.put("beforeProjectPathIndexFile", beforeIdx.toString());
            binding.put("afterProjectPathIndexFile", afterIdx.toString());
            binding.put("extractUi", new ExtractUiBridge(taBeforeAdditional, taAfterAdditional));
            return groovyRunner.runScriptCapturingStdout(script, binding);
        });
    }

    /** 移行前／移行後プロジェクト・機能名が埋まっていること */
    private boolean validateExtractRequiredInputs() {
        List<String> missing = new ArrayList<>(3);
        if (tfBeforeProject.getText().trim().isEmpty()) {
            missing.add("移行前 プロジェクト");
        }
        if (tfAfterProject.getText().trim().isEmpty()) {
            missing.add("移行後 プロジェクト");
        }
        if (tfFeatureName.getText().trim().isEmpty()) {
            missing.add("機能名");
        }
        if (missing.isEmpty()) {
            return true;
        }
        JOptionPane.showMessageDialog(this,
                optionPaneCopyablePlain("抽出には次の入力が必要です。\n\n• " + String.join("\n• ", missing)),
                "抽出",
                JOptionPane.WARNING_MESSAGE);
        return false;
    }

    private void runCollectAsync() {
        if (!validateCollectRequiredInputs()) {
            return;
        }
        final String beforeProject = tfBeforeProject.getText();
        final String afterProject = tfAfterProject.getText();
        final String beforeAdditional = taBeforeAdditional.getText();
        final String afterAdditional = taAfterAdditional.getText();
        final CollectUiBridge collectUi = new CollectUiBridge(tableBeforeTargets, tableAfterTargets);
        scheduleJavaTask("収集", () -> CollectCopyClearService.collect(
                collectUi, beforeProject, afterProject, beforeAdditional, afterAdditional));
    }

    private void runCopyAsync() {
        if (!validateCopyDestPathsFilled("コピー")) {
            return;
        }
        final String beforeProject = tfBeforeProject.getText();
        final String afterProject = tfAfterProject.getText();
        final String beforeCopyDest = tfBeforeCopyDest.getText();
        final String afterCopyDest = tfAfterCopyDest.getText();
        final String beforeTargets = PathGridTables.toBindingMultiline(tableBeforeTargets);
        final String afterTargets = PathGridTables.toBindingMultiline(tableAfterTargets);
        final CollectUiBridge collectUi = new CollectUiBridge(tableBeforeTargets, tableAfterTargets);
        final CopyUiBridge copyUi = new CopyUiBridge(tableBeforeCopyList, tableAfterCopyList);
        scheduleJavaTask("コピー", () -> CollectCopyClearService.copy(
                collectUi,
                copyUi,
                beforeProject,
                afterProject,
                beforeCopyDest,
                afterCopyDest,
                beforeTargets,
                afterTargets));
    }

    private void runClearCopyDestAsync() {
        if (!validateCopyDestPathsFilled("クリア")) {
            return;
        }
        final String beforeCopyDest = tfBeforeCopyDest.getText();
        final String afterCopyDest = tfAfterCopyDest.getText();
        final CopyUiBridge copyUi = new CopyUiBridge(tableBeforeCopyList, tableAfterCopyList);
        scheduleJavaTask("クリア", () -> CollectCopyClearService.clearCopyDest(copyUi, beforeCopyDest, afterCopyDest));
    }

    /** 移行前／移行後プロジェクトが埋まっていること（収集用） */
    private boolean validateCollectRequiredInputs() {
        List<String> missing = new ArrayList<>(2);
        if (tfBeforeProject.getText().trim().isEmpty()) {
            missing.add("移行前 プロジェクト");
        }
        if (tfAfterProject.getText().trim().isEmpty()) {
            missing.add("移行後 プロジェクト");
        }
        if (missing.isEmpty()) {
            return true;
        }
        JOptionPane.showMessageDialog(this,
                optionPaneCopyablePlain("収集には次の入力が必要です。\n\n• " + String.join("\n• ", missing)),
                "収集",
                JOptionPane.WARNING_MESSAGE);
        return false;
    }

    /** 移行前／移行後コピー先が埋まっていること（コピー／クリアで共通） */
    private boolean validateCopyDestPathsFilled(String dialogTitle) {
        List<String> missing = new ArrayList<>(2);
        if (tfBeforeCopyDest.getText().trim().isEmpty()) {
            missing.add("移行前 コピー先");
        }
        if (tfAfterCopyDest.getText().trim().isEmpty()) {
            missing.add("移行後 コピー先");
        }
        if (missing.isEmpty()) {
            return true;
        }
        String lead = "コピー".equals(dialogTitle) ? "コピーには" : "クリアには";
        JOptionPane.showMessageDialog(this,
                optionPaneCopyablePlain(lead + "次の入力が必要です。\n\n• " + String.join("\n• ", missing)),
                dialogTitle,
                JOptionPane.WARNING_MESSAGE);
        return false;
    }

    private void runScriptAsync(String scriptFileName) {
        final Map<String, Object> binding = buildBinding();
        binding.put("collectUi", new CollectUiBridge(tableBeforeTargets, tableAfterTargets));
        binding.put("copyUi", new CopyUiBridge(tableBeforeCopyList, tableAfterCopyList));
        scheduleScriptUiFinish(scriptFileName,
                () -> groovyRunner.runScriptCapturingStdout(scriptFileName, binding));
    }

    /** DIFF取得: ファイルDIFF／フォルダDIFFを連続実行 */
    private void runDiffAcquireAsync() {
        final String winMerge = tfWinMerge.getText();
        final String beforeDiff = tfBeforeDiffFolder.getText();
        final String afterDiff = tfAfterDiffFolder.getText();
        final String diffName = currentDiffFileNameText();
        final String diffOut = tfDiffOutputFolder.getText();
        scheduleJavaTask("DIFF取得", () -> DiffAcquireService.runDiffAcquire(
                        winMerge, beforeDiff, afterDiff, diffName, diffOut),
                this::showDiffAcquireCompletedOnMainWindow,
                log -> log != null && log.contains("[diffAcquire] コマンド:"));
    }

    /** 収集／コピー／クリアなど Java 実装タスクをバックグラウンドで実行しログへ追記する */
    private void scheduleJavaTask(String logTitle, Callable<String> task) {
        scheduleJavaTask(logTitle, task, null, null);
    }

    /**
     * Java タスクをバックグラウンドで実行しログへ追記する。
     *
     * @param onSuccess    例外なく終わり、かつ {@code notifyIfLog} が null または true を返したとき EDT で実行
     * @param notifyIfLog  ログ本文に対する条件（DIFF 起動成功時のみ通知するなど）
     */
    private void scheduleJavaTask(
            String logTitle,
            Callable<String> task,
            Runnable onSuccess,
            Predicate<String> notifyIfLog) {
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                try {
                    String captured = get();
                    taLog.append("--- ");
                    taLog.append(logTitle);
                    taLog.append(" ---\n");
                    if (captured != null && !captured.isEmpty()) {
                        taLog.append(captured);
                        if (!captured.endsWith("\n")) {
                            taLog.append("\n");
                        }
                    }
                    taLog.setCaretPosition(taLog.getDocument().getLength());
                    if (onSuccess != null && (notifyIfLog == null || notifyIfLog.test(captured))) {
                        onSuccess.run();
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MigrationDiffToolFrame.this,
                            optionPaneCopyableMonospaceScroll(stackTrace(ex)),
                            logTitle + " — エラー",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    /** DIFF 成功時のバルーン：薄緑背景・緑文字 */
    private static final Color DIFF_SUCCESS_POPUP_BG = new Color(0xE8F5E9);
    private static final Color DIFF_SUCCESS_POPUP_FG = new Color(0x1B5E20);
    private static final Color DIFF_SUCCESS_POPUP_BORDER = new Color(0xA5D6A7);

    /**
     * DIFF 取得が WinMerge 起動まで進んだあと、DIFF取得ボタン付近に ToolTip 風のポップアップを
     * {@link PopupFactory} で表示する（成功色は薄緑地＋緑字）。
     */
    private void showDiffAcquireCompletedOnMainWindow() {
        if (diffAcquireCompletionPopupHideTimer != null) {
            diffAcquireCompletionPopupHideTimer.stop();
            diffAcquireCompletionPopupHideTimer = null;
        }
        if (diffAcquireCompletionPopup != null) {
            diffAcquireCompletionPopup.hide();
            diffAcquireCompletionPopup = null;
        }

        JButton anchor = btnDiffAcquire;
        String message = "DIFF 取得しました";
        JPanel bubble = new JPanel(new BorderLayout());
        bubble.setOpaque(true);
        bubble.setBackground(DIFF_SUCCESS_POPUP_BG);
        JLabel lab = new JLabel(message);
        lab.setForeground(DIFF_SUCCESS_POPUP_FG);
        Font tipFont = UIManager.getFont("ToolTip.font");
        if (tipFont != null) {
            lab.setFont(tipFont);
        } else {
            lab.setFont(anchor.getFont());
        }
        bubble.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(DIFF_SUCCESS_POPUP_BORDER, 1, true),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        bubble.add(lab, BorderLayout.CENTER);
        bubble.validate();
        bubble.setSize(bubble.getPreferredSize());

        Point scr = anchor.getLocationOnScreen();
        Dimension dim = bubble.getSize();
        GraphicsConfiguration gconf = anchor.getGraphicsConfiguration();
        Rectangle screen = gconf != null ? gconf.getBounds() : new Rectangle(scr.x, scr.y, dim.width, dim.height);

        int gap = 6;
        int x = scr.x + (anchor.getWidth() - dim.width) / 2;
        int y = scr.y - dim.height - gap;
        if (y < screen.y + 2 && scr.y + anchor.getHeight() + dim.height + gap <= screen.y + screen.height - 2) {
            y = scr.y + anchor.getHeight() + gap;
        }
        x = Math.max(screen.x + 2, Math.min(x, screen.x + screen.width - dim.width - 2));
        y = Math.max(screen.y + 2, Math.min(y, screen.y + screen.height - dim.height - 2));

        Popup popup = PopupFactory.getSharedInstance().getPopup(anchor, bubble, x, y);
        diffAcquireCompletionPopup = popup;
        popup.show();

        diffAcquireCompletionPopupHideTimer = new Timer(4000, e -> {
            popup.hide();
            if (diffAcquireCompletionPopup == popup) {
                diffAcquireCompletionPopup = null;
            }
            ((Timer) e.getSource()).stop();
            diffAcquireCompletionPopupHideTimer = null;
        });
        diffAcquireCompletionPopupHideTimer.setRepeats(false);
        diffAcquireCompletionPopupHideTimer.start();
    }

    private void scheduleScriptUiFinish(String scriptFileName,
            Callable<GroovyScriptRunner.RunOutcome> task) {
        new SwingWorker<GroovyScriptRunner.RunOutcome, Void>() {
            @Override
            protected GroovyScriptRunner.RunOutcome doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                try {
                    GroovyScriptRunner.RunOutcome out = get();
                    String captured = out.getStdout();
                    taLog.append("--- ");
                    taLog.append(scriptFileName);
                    taLog.append(" ---\n");
                    if (!captured.isEmpty()) {
                        taLog.append(captured);
                        if (!captured.endsWith("\n")) {
                            taLog.append("\n");
                        }
                    }
                    taLog.setCaretPosition(taLog.getDocument().getLength());

                    Object result = out.getReturnValue();
                    if (result != null && !(result instanceof Void)) {
                        JOptionPane.showMessageDialog(MigrationDiffToolFrame.this,
                                optionPaneCopyablePlain(String.valueOf(result)),
                                scriptFileName,
                                JOptionPane.INFORMATION_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MigrationDiffToolFrame.this,
                            optionPaneCopyableMonospaceScroll(stackTrace(ex)),
                            scriptFileName + " — エラー",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private static String stackTrace(Throwable t) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    /** 文字列を選択してコピーできる（折り返し）。長いときはスクロール付き */
    private static JComponent optionPaneCopyablePlain(String message) {
        JTextArea ta = new JTextArea(message);
        ta.setEditable(false);
        ta.setOpaque(false);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setColumns(56);
        int lines = message.split("\n", -1).length;
        if (lines > 14 || message.length() > 900) {
            ta.setRows(14);
            JScrollPane sp = new JScrollPane(ta);
            sp.setPreferredSize(new Dimension(520, 280));
            sp.setBorder(null);
            return sp;
        }
        return ta;
    }

    /** スタックトレース等：等幅・横スクロール可で選択コピーしやすく */
    private static JScrollPane optionPaneCopyableMonospaceScroll(String message) {
        JTextArea ta = new JTextArea(message);
        ta.setEditable(false);
        ta.setOpaque(false);
        ta.setLineWrap(false);
        Font mf = UIManager.getFont("monospaced.font");
        if (mf != null) {
            ta.setFont(mf);
        }
        JScrollPane sp = new JScrollPane(ta);
        sp.setPreferredSize(new Dimension(720, 380));
        sp.setBorder(null);
        return sp;
    }
}
