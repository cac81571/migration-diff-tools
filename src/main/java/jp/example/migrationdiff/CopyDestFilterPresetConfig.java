package jp.example.migrationdiff;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * コピー先一覧の下に並べる「フィルタ一括設定」ボタン群。
 * {@link UiStateStore#stateDirectory()} 直下の {@value #FILE_NAME} があれば優先し、無ければクラスパスの
 * {@code /copy-dest-filter-presets.csv} を読む。
 *
 * <p>形式（UTF-8）:
 * <ul>
 *   <li>{@code # stripLabel=...} … 行左ラベル（省略時は UI 側で「フィルタ」）</li>
 *   <li>先頭のデータ行が {@code buttonLabel,filterBefore,filterAfter} と一致すればヘッダーとしてスキップ</li>
 *   <li>以降の各行 … ボタン名・移行前フィルタ・移行後フィルタ（RFC 4180 風の二重引用符でカンマをエスケープ可）</li>
 * </ul>
 */
public final class CopyDestFilterPresetConfig {

    public static final String FILE_NAME = "copy-dest-filter-presets.csv";

    /** 1 ボタン分（表示名・移行前フィルタ欄・移行後フィルタ欄） */
    public record Preset(String buttonLabel, String filterBefore, String filterAfter) {}

    private final String stripLabel;
    private final List<Preset> presets;

    private CopyDestFilterPresetConfig(String stripLabel, List<Preset> presets) {
        this.stripLabel = stripLabel == null ? "" : stripLabel.trim();
        this.presets = presets;
    }

    /** 行左端のラベル（空のとき UI 側で「フィルタ」にフォールバック） */
    public String getStripLabel() {
        return stripLabel;
    }

    public List<Preset> getPresets() {
        return presets;
    }

    public static CopyDestFilterPresetConfig load(Path userConfigFile) {
        String stripLabel = "フィルタ";
        List<Preset> list = new ArrayList<>();
        boolean loadedUser = false;
        try {
            if (Files.isRegularFile(userConfigFile)) {
                try (Reader r = Files.newBufferedReader(userConfigFile, StandardCharsets.UTF_8)) {
                    stripLabel = parseCsv(r, list);
                }
                loadedUser = true;
            }
        } catch (IOException e) {
            System.err.println("コピー先フィルタプリセット設定の読込に失敗しました: " + userConfigFile + " — " + e.getMessage());
        }
        if (!loadedUser) {
            list.clear();
            stripLabel = "フィルタ";
            try (InputStream in = CopyDestFilterPresetConfig.class.getResourceAsStream("/copy-dest-filter-presets.csv")) {
                if (in != null) {
                    try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                        stripLabel = parseCsv(r, list);
                    }
                }
            } catch (IOException e) {
                System.err.println("既定のコピー先フィルタプリセット設定の読込に失敗しました: " + e.getMessage());
            }
        }
        return new CopyDestFilterPresetConfig(stripLabel, List.copyOf(list));
    }

    /** @return コメントで指定された stripLabel（無ければ {@code フィルタ}） */
    private static String parseCsv(Reader reader, List<Preset> out) throws IOException {
        String stripLabel = "フィルタ";
        BufferedReader br = reader instanceof BufferedReader ? (BufferedReader) reader : new BufferedReader(reader);
        String line;
        boolean first = true;
        while ((line = br.readLine()) != null) {
            if (first) {
                first = false;
                if (!line.isEmpty() && line.charAt(0) == '\uFEFF') {
                    line = line.substring(1);
                }
            }
            String t = line.strip();
            if (t.isEmpty()) {
                continue;
            }
            if (t.startsWith("#")) {
                String rest = t.substring(1).strip();
                int eq = rest.indexOf('=');
                if (eq > 0) {
                    String key = rest.substring(0, eq).strip();
                    String val = rest.substring(eq + 1).strip();
                    if (key.equalsIgnoreCase("stripLabel")) {
                        stripLabel = val;
                    }
                }
                continue;
            }
            List<String> cols = splitCsvLine(line);
            while (cols.size() < 3) {
                cols.add("");
            }
            if (cols.size() > 3) {
                cols = new ArrayList<>(cols.subList(0, 3));
            }
            String c0 = cols.get(0).strip();
            String c1 = cols.get(1).strip();
            String c2 = cols.get(2).strip();
            if (isHeaderRow(c0, c1, c2)) {
                continue;
            }
            if (c0.isEmpty() && c1.isEmpty() && c2.isEmpty()) {
                continue;
            }
            out.add(new Preset(c0, c1, c2));
        }
        return stripLabel;
    }

    private static boolean isHeaderRow(String c0, String c1, String c2) {
        return "buttonlabel".equals(c0.toLowerCase(Locale.ROOT))
                && "filterbefore".equals(c1.toLowerCase(Locale.ROOT))
                && "filterafter".equals(c2.toLowerCase(Locale.ROOT));
    }

    /** 1 行ぶんのカンマ区切り。二重引用符フィールド内の {@code ""} は {@code "} に、フィールド外の {@code "} はトグル */
    static List<String> splitCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    fields.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(c);
                }
            }
        }
        fields.add(cur.toString());
        return fields;
    }
}
