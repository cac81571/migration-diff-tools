package jp.example.migrationdiff;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * 入力フィールドや {@link javax.swing.JSplitPane} の分割比率などを永続化する（UTF-8 XML Properties）。
 *
 * <p>保存先は {@link #stateFile()}（実行時ワークフォルダ {@code user.dir} 直下の {@code migration-diff-tools/ui-state.xml}）。
 * DIFF 対象パスまわりでは {@link #K_BEFORE_DIFF_PATH_SHAPE} と {@link #K_DIFF_PATH_SHAPE_MODE} が対になります。
 */
public final class UiStateStore {

    private static final String DIR_NAME = "migration-diff-tools";
    private static final String FILE_NAME = "ui-state.xml";

    public static final String K_BEFORE_PROJECT = "before.projectPath";
    public static final String K_BEFORE_COPY_DEST = "before.copyDestPath";
    public static final String K_BEFORE_ADDITIONAL = "before.additionalFiles";
    public static final String K_BEFORE_TARGETS = "before.targetFilePaths";
    public static final String K_BEFORE_COPY_LIST = "before.copyDestList";
    public static final String K_BEFORE_DIFF_FOLDER = "before.diffFolder";
    /**
     * ルールCSVに一致しないときの DIFF対象パス形状（移行前／移行後の両方で共通）。
     * {@code file}（ファイル名+フォルダ）／{@code folder}（フォルダ列のみ）
     */
    public static final String K_BEFORE_DIFF_PATH_SHAPE = "before.diffPathShape";
    /**
     * DIFF パス形状の優先: {@code buttons}=「ファイル」「フォルダ」ボタン / {@code csvBefore}=移行前選択行のルールCSV第1列を両DIFFに適用
     */
    public static final String K_DIFF_PATH_SHAPE_MODE = "diff.pathShapeMode";

    public static final String K_AFTER_PROJECT = "after.projectPath";
    public static final String K_AFTER_COPY_DEST = "after.copyDestPath";
    public static final String K_AFTER_FEATURE = "after.featureName";
    public static final String K_AFTER_ADDITIONAL = "after.additionalFiles";
    public static final String K_AFTER_TARGETS = "after.targetFilePaths";
    public static final String K_AFTER_COPY_LIST = "after.copyDestList";
    public static final String K_AFTER_DIFF_FOLDER = "after.diffFolder";

    public static final String K_WINMERGE_PATH = "winMerge.path";
    public static final String K_DIFF_OUTPUT_FOLDER = "diff.outputFolder";
    public static final String K_DIFF_FILE_NAME = "diff.fileName";
    /** DIFF ファイル名コンボの入力履歴（改行区切り） */
    public static final String K_DIFF_FILE_NAME_HISTORY = "diff.fileNameHistory";

    /** 抽出で実行する Groovy ファイル名（例: extract.groovy） */
    public static final String K_EXTRACT_SCRIPT = "extract.scriptFile";

    /** 対象パス（テキスト）エリアとコピー元／コピー先フォルダグリッドブロックの分割 */
    public static final String K_SPLIT_NAMES_TARGET_PATHS = "ui.split.namesTargetPathsProportion";
    /** {@link javax.swing.JSplitPane#setDividerLocation(double)} 用（0〜1、コピー元／コピー先フォルダの分割） */
    public static final String K_SPLIT_TARGETS_COPY = "ui.split.targetsCopyProportion";
    /** メインフォームとログペインの分割 */
    public static final String K_SPLIT_MAIN_LOG = "ui.split.mainLogProportion";

    private UiStateStore() {}

    /** 実行時ワークフォルダ（JVM の {@code user.dir}） */
    public static Path workDirectory() {
        return Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize();
    }

    public static Path stateDirectory() {
        return workDirectory().resolve(DIR_NAME);
    }

    public static Path stateFile() {
        return stateDirectory().resolve(FILE_NAME);
    }

    public static Properties load() throws IOException {
        Properties p = new Properties();
        Path f = stateFile();
        if (!Files.isRegularFile(f)) {
            return p;
        }
        try (InputStream in = Files.newInputStream(f)) {
            p.loadFromXML(in);
        }
        return p;
    }

    public static void save(Properties props) throws IOException {
        Path dir = stateDirectory();
        Files.createDirectories(dir);
        Path f = stateFile();
        try (OutputStream os = Files.newOutputStream(f)) {
            props.storeToXML(os, "migration-diff-tools UI state", "UTF-8");
        }
    }
}
