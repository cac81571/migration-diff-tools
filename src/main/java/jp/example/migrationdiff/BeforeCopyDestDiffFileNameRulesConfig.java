package jp.example.migrationdiff;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 「移行前 コピー先」テーブルの行に応じて DIFF ファイル名コンボへ入れる文字列のルール。
 * {@link UiStateStore#stateDirectory()} 直下の {@value #FILE_NAME} があれば優先し、無ければクラスパスの
 * {@code /before-copy-dest-diff-filename-rules.csv} を読む。
 *
 * <p>DIFF <strong>対象パス</strong>の組み立て（ボタンとルール CSV 第1列のどちらを優先するか、移行前・移行後への共通適用）は
 * {@link MigrationDiffToolFrame} が担当する。
 *
 * <p>CSV（UTF-8、3列以上）各行:
 * <ul>
 *   <li>第1列 … {@code ファイル} または {@code フォルダ}（英語 {@code FILE} / {@code FOLDER} 可）。
 *       UI が CSV 優先モードのとき、移行前選択行で先頭一致したルールのこの列が<strong>移行前・移行後の両 DIFF 対象パス</strong>に共通適用される
 *       （{@code フォルダ}=フォルダ列のみの相対パス、{@code ファイル}=ファイル名＋フォルダ）。
 *       ボタン優先モードや不一致時のフォールバックはフレーム側</li>
 *   <li>第2列 … 照合パターン。{@code *}・{@code ?}・{@code [}・波括弧を含む場合は {@link PathMatcher} の {@code glob:}、
 *       含まない場合は完全一致（大文字小文字は区別しない）。
 *       どのルール種別でも<strong>ファイル名列</strong>（非空ならそのまま）と<strong>フォルダ列</strong>
 *       （非空なら {@link #normalizePathKey} 後）の<strong>両方</strong>を試し、どちらかが {@link #matchesNeedle} で真なら一致</li>
 *   <li>第3列 … DIFF ファイル名テンプレート。{@code ${beforeFileBase}} および
 *       {@code ${replace(beforeFileBase,"old","new")}}（全置換。CSV フィールド内では {@code "} を {@code ""} でエスケープ）を
 *       {@link #expandDollarExpressions} で展開</li>
 *   <li>第4列（任意）… 移行後「コピー先」の行選択用検索語のみ（{@link #expandDollarExpressions}）。
 *       移行後グリッドの各行でファイル名列・フォルダ列の<strong>両方</strong>を {@link #matchesAfterCopyDestSearch} する。
 *       空・ヒットなしのときは移行後の選択は変えない（セル値や第2列へのフォールバックなし）</li>
 * </ul>
 * 先頭行が {@code kind,match,diffFileName} または 4 列ヘッダー（第4列 {@code afterMatch} 等）と一致すればスキップ。先頭に {@code #} の行はコメント。
 */
public final class BeforeCopyDestDiffFileNameRulesConfig {

    public static final String FILE_NAME = "before-copy-dest-diff-filename-rules.csv";

    public enum RowKind {
        FILE,
        FOLDER;

        static RowKind parse(String cell) {
            if (cell == null) {
                return null;
            }
            String t = cell.strip();
            if (t.isEmpty()) {
                return null;
            }
            String u = t.toUpperCase(Locale.ROOT);
            if ("ファイル".equals(t) || "FILE".equals(u)) {
                return FILE;
            }
            if ("フォルダ".equals(t) || "FOLDER".equals(u)) {
                return FOLDER;
            }
            return null;
        }
    }

    public record Rule(RowKind kind, String matchRaw, String diffFileNameTemplate, String afterCopyDestSearchNeedle) {}

    private final List<Rule> rules;

    private BeforeCopyDestDiffFileNameRulesConfig(List<Rule> rules) {
        this.rules = rules;
    }

    public List<Rule> getRules() {
        return rules;
    }

    public static BeforeCopyDestDiffFileNameRulesConfig load(Path userConfigFile) {
        List<Rule> list = new ArrayList<>();
        boolean loadedUser = false;
        try {
            if (Files.isRegularFile(userConfigFile)) {
                try (Reader r = Files.newBufferedReader(userConfigFile, StandardCharsets.UTF_8)) {
                    parseCsv(r, list);
                }
                loadedUser = true;
            }
        } catch (IOException e) {
            System.err.println("移行前コピー先 DIFFファイル名ルールの読込に失敗しました: " + userConfigFile + " — " + e.getMessage());
        }
        if (!loadedUser) {
            list.clear();
            try (InputStream in = BeforeCopyDestDiffFileNameRulesConfig.class.getResourceAsStream(
                    "/before-copy-dest-diff-filename-rules.csv")) {
                if (in != null) {
                    try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                        parseCsv(r, list);
                    }
                }
            } catch (IOException e) {
                System.err.println("既定の移行前コピー先 DIFFファイル名ルールの読込に失敗しました: " + e.getMessage());
            }
        }
        return new BeforeCopyDestDiffFileNameRulesConfig(List.copyOf(list));
    }

    private static void parseCsv(Reader reader, List<Rule> out) throws IOException {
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
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            List<String> cols = CopyDestFilterPresetConfig.splitCsvLine(line);
            while (cols.size() < 4) {
                cols.add("");
            }
            if (cols.size() > 4) {
                cols = new ArrayList<>(cols.subList(0, 4));
            }
            String c0 = cols.get(0).strip();
            String c1 = cols.get(1).strip();
            String c2 = cols.get(2).strip();
            String c3 = cols.get(3).strip();
            if (isHeaderRow(c0, c1, c2, c3)) {
                continue;
            }
            RowKind kind = RowKind.parse(c0);
            if (kind == null || c1.isEmpty() || c2.isEmpty()) {
                continue;
            }
            out.add(new Rule(kind, c1, c2, c3));
        }
    }

    private static boolean isHeaderRow(String c0, String c1, String c2, String c3) {
        boolean col0 = "kind".equalsIgnoreCase(c0) || "種別".equals(c0);
        boolean col1 = "match".equalsIgnoreCase(c1) || "一致".equals(c1);
        if (!col0 || !col1) {
            return false;
        }
        String c2t = c2.trim();
        boolean col2 = "diffFileName".equalsIgnoreCase(c2t)
                || "diff_file_name".equalsIgnoreCase(c2t)
                || "diffファイル名".equals(c2t);
        if (!col2) {
            return false;
        }
        String c3t = c3 == null ? "" : c3.trim();
        if (c3t.isEmpty()) {
            return true;
        }
        return "afterMatch".equalsIgnoreCase(c3t)
                || "after_copy_match".equalsIgnoreCase(c3t)
                || "afterCopySearch".equalsIgnoreCase(c3t)
                || "移行後検索".equals(c3t)
                || "移行後一致".equals(c3t);
    }

    /**
     * ルール一覧を先頭から評価し、最初に一致したルール（なければ {@code null}）。
     * DIFF ファイル名コンボへ適用するときと同じ評価順。
     */
    public Rule findFirstMatch(String fileNameCell, String folderCell) {
        for (Rule r : rules) {
            if (matches(r, fileNameCell, folderCell)) {
                return r;
            }
        }
        return null;
    }

    /**
     * ルールが行に一致するか（先頭から評価し最初の一致を UI で使う）。
     * ファイル名列（非空）とフォルダ列（{@link #normalizePathKey} 後、非空）のどちらかが {@link #matchesNeedle} で真なら一致。
     */
    public static boolean matches(Rule rule, String fileNameCell, String folderCell) {
        Objects.requireNonNull(rule, "rule");
        String fn = fileNameCell == null ? "" : fileNameCell.trim();
        String fd = folderCell == null ? "" : folderCell.trim();
        String needle = rule.matchRaw() == null ? "" : rule.matchRaw().trim();
        if (needle.isEmpty()) {
            return false;
        }
        boolean hitFile = !fn.isEmpty() && matchesNeedle(fn, needle);
        boolean hitFolder = !fd.isEmpty()
                && matchesNeedle(normalizePathKey(fd), normalizePathKey(needle));
        return hitFile || hitFolder;
    }

    /**
     * 第2列・第4列共通の照合。{@code pattern} に glob メタ文字（{@code *}・{@code ?}・{@code [}・波括弧）が含まれる場合は
     * {@link PathMatcher}（{@code glob:}。比較前に {@link Locale#ROOT} で小文字化）、含まない場合は大文字小文字区別なしの完全一致。
     * {@code value} または {@code pattern} が空なら {@code false}。
     */
    public static boolean matchesNeedle(String value, String pattern) {
        if (value == null || pattern == null) {
            return false;
        }
        String v = value.trim();
        String p = pattern.trim();
        if (v.isEmpty() || p.isEmpty()) {
            return false;
        }
        if (looksLikeGlobPattern(p)) {
            return globMatchesAsPath(v, p);
        }
        return v.toLowerCase(Locale.ROOT).equals(p.toLowerCase(Locale.ROOT));
    }

    private static boolean looksLikeGlobPattern(String pattern) {
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '*' || c == '?' || c == '[' || c == '{') {
                return true;
            }
        }
        return false;
    }

    private static boolean globMatchesAsPath(String pathString, String globPattern) {
        String v = pathString.replace('\\', '/').toLowerCase(Locale.ROOT);
        String g = globPattern.replace('\\', '/').toLowerCase(Locale.ROOT);
        try {
            Path path = Path.of(v);
            PathMatcher pm = FileSystems.getDefault().getPathMatcher("glob:" + g);
            return pm.matches(path);
        } catch (IllegalArgumentException | UnsupportedOperationException e) {
            return false;
        }
    }

    /**
     * 移行後コピー先グリッドの1行が、第4列の検索語に合致するか。
     * ファイル名列（非空）とフォルダ列（{@link #normalizePathKey} 後、非空）のどちらかが
     * {@link #matchesNeedle} で真なら真。{@code needle} が空なら {@code false}。
     */
    public static boolean matchesAfterCopyDestSearch(String needle, String fileNameCell, String folderCell) {
        if (needle == null) {
            return false;
        }
        String n = needle.trim();
        if (n.isEmpty()) {
            return false;
        }
        String fn = fileNameCell == null ? "" : fileNameCell.trim();
        String fd = folderCell == null ? "" : folderCell.trim();
        boolean hitFile = !fn.isEmpty() && matchesNeedle(fn, n);
        boolean hitFolder = !fd.isEmpty() && matchesNeedle(normalizePathKey(fd), normalizePathKey(n));
        return hitFile || hitFolder;
    }

    public static String normalizePathKey(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        String p = path.trim().replace('\\', '/');
        while (p.endsWith("/") && p.length() > 1) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    /**
     * 第3列・第4列で使う {@code ${...}} 展開。{@code ${beforeFileBase}} と
     * {@code ${replace(beforeFileBase,"old","new")}}（第1引数は {@code beforeFileBase} のみ。{@link String#replace} と同様に全置換）を繰り返し適用する。
     */
    public static String expandDollarExpressions(String template, String fileNameCell, String folderCell) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        String base = beforeFileBase(fileNameCell, folderCell);
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < template.length()) {
            int d = template.indexOf("${", i);
            if (d < 0) {
                out.append(template.substring(i));
                break;
            }
            out.append(template, i, d);
            int close = findClosingBrace(template, d + 2);
            if (close < 0) {
                out.append(template.substring(d));
                break;
            }
            String inner = template.substring(d + 2, close).trim();
            out.append(evalBraceExpression(inner, base));
            i = close + 1;
        }
        return out.toString();
    }

    /** {@link #expandDollarExpressions} をルール第3列に適用した DIFF ファイル名 */
    public static String expandTemplate(Rule rule, String fileNameCell, String folderCell) {
        return expandDollarExpressions(Objects.requireNonNull(rule.diffFileNameTemplate(), ""), fileNameCell, folderCell);
    }

    private static int findClosingBrace(String s, int from) {
        boolean inString = false;
        for (int j = from; j < s.length(); j++) {
            char c = s.charAt(j);
            if (inString) {
                if (c == '\\' && j + 1 < s.length()) {
                    j++;
                    continue;
                }
                if (c == '"') {
                    if (j + 1 < s.length() && s.charAt(j + 1) == '"') {
                        j++;
                        continue;
                    }
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '}') {
                return j;
            }
        }
        return -1;
    }

    private static String evalBraceExpression(String inner, String base) {
        String t = inner.trim();
        if ("beforeFileBase".equals(t)) {
            return base;
        }
        String replaced = tryReplaceCall(t, base);
        if (replaced != null) {
            return replaced;
        }
        return "${" + inner + "}";
    }

    /** {@code replace(beforeFileBase,"a","b")} を評価。解釈できなければ {@code null} */
    private static String tryReplaceCall(String inner, String base) {
        String u = inner.trim();
        if (u.length() < 10 || !u.regionMatches(true, 0, "replace(", 0, 8) || u.charAt(u.length() - 1) != ')') {
            return null;
        }
        String body = u.substring(8, u.length() - 1).trim();
        int p = skipWs(body, 0);
        int idEnd = identifierEnd(body, p);
        if (idEnd <= p || !"beforeFileBase".equals(body.substring(p, idEnd))) {
            return null;
        }
        p = skipWs(body, idEnd);
        if (p >= body.length() || body.charAt(p) != ',') {
            return null;
        }
        p = skipWs(body, p + 1);
        QuotedParse q1 = readDoubleQuotedSegment(body, p);
        if (q1 == null) {
            return null;
        }
        p = skipWs(body, q1.nextIndex());
        if (p >= body.length() || body.charAt(p) != ',') {
            return null;
        }
        p = skipWs(body, p + 1);
        QuotedParse q2 = readDoubleQuotedSegment(body, p);
        if (q2 == null) {
            return null;
        }
        p = skipWs(body, q2.nextIndex());
        if (p != body.length()) {
            return null;
        }
        return base.replace(q1.text(), q2.text());
    }

    private static int skipWs(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i;
    }

    private static int identifierEnd(String s, int i) {
        int j = i;
        while (j < s.length()) {
            char c = s.charAt(j);
            if (Character.isLetterOrDigit(c) || c == '_') {
                j++;
            } else {
                break;
            }
        }
        return j;
    }

    private record QuotedParse(String text, int nextIndex) {}

    /** {@code "..."} を読み、閉じ {@code "} の直後インデックスを返す。{@code ""} は {@code "} */
    private static QuotedParse readDoubleQuotedSegment(String s, int i) {
        if (i >= s.length() || s.charAt(i) != '"') {
            return null;
        }
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '"') {
                if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                    sb.append('"');
                    i += 2;
                } else {
                    return new QuotedParse(sb.toString(), i + 1);
                }
            } else if (c == '\\' && i + 1 < s.length()) {
                sb.append(s.charAt(i + 1));
                i += 2;
            } else {
                sb.append(c);
                i++;
            }
        }
        return null;
    }

    static String beforeFileBase(String fileNameCell, String folderCell) {
        String fn = fileNameCell == null ? "" : fileNameCell.trim();
        if (!fn.isEmpty()) {
            int dot = fn.lastIndexOf('.');
            return dot > 0 ? fn.substring(0, dot) : fn;
        }
        String folder = folderCell == null ? "" : folderCell.trim().replace('\\', '/');
        if (folder.isEmpty() || ".".equals(folder)) {
            return "";
        }
        int slash = folder.lastIndexOf('/');
        String seg = slash >= 0 ? folder.substring(slash + 1) : folder;
        int dot = seg.lastIndexOf('.');
        return dot > 0 ? seg.substring(0, dot) : seg;
    }
}
