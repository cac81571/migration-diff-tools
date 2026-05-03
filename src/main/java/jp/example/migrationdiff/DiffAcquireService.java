package jp.example.migrationdiff;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 「DIFF取得」: WinMerge を非対話で起動し HTML レポートを出力する（従来 diffAcquire.groovy 相当）。
 */
public final class DiffAcquireService {

    private DiffAcquireService() {}

    /**
     * WinMerge プロセスを起動する（完了を待たない）。ログ用メッセージを返す。
     *
     * @param winMergePath      WinMerge 実行ファイルのパス
     * @param beforeDiffFolder  移行前 DIFF 対象（右）
     * @param afterDiffFolder   移行後 DIFF 対象（左）
     * @param diffFileName      出力 HTML のベース名テンプレート（{@code ${beforeFileBase}} 可）
     * @param diffOutputFolder  レポート出力先フォルダ
     */
    public static String runDiffAcquire(
            String winMergePath,
            String beforeDiffFolder,
            String afterDiffFolder,
            String diffFileName,
            String diffOutputFolder) throws IOException {
        StringBuilder log = new StringBuilder();
        String wm = trimOrEmpty(winMergePath);
        if (wm.isEmpty()) {
            ln(log, "[diffAcquire] WinMergeパスが空です。");
            return log.toString();
        }

        String leftRaw = trimOrEmpty(afterDiffFolder);
        String rightRaw = trimOrEmpty(beforeDiffFolder);
        if (leftRaw.isEmpty() || rightRaw.isEmpty()) {
            ln(log, "[diffAcquire] DIFF対象パス（移行後／移行前）のどちらかが空です。");
            return log.toString();
        }

        Path left = Paths.get(leftRaw).normalize().toAbsolutePath();
        Path right = Paths.get(rightRaw).normalize().toAbsolutePath();
        if (!Files.exists(left) || !Files.exists(right)) {
            ln(log, "[diffAcquire] DIFF対象が存在しません。left=" + left + ", right=" + right);
            return log.toString();
        }

        String nameTemplate = trimOrEmpty(diffFileName);
        String beforeFileBase = "";
        if (Files.isRegularFile(right)) {
            Path fn = right.getFileName();
            String n = fn == null ? "" : fn.toString();
            int dot = n.lastIndexOf('.');
            beforeFileBase = dot > 0 ? n.substring(0, dot) : n;
        }
        String baseName = nameTemplate.replace("${beforeFileBase}", beforeFileBase).trim();
        if (baseName.isEmpty()) {
            baseName = "diff-report";
        }
        if (!baseName.toLowerCase().endsWith(".html")) {
            baseName = baseName + ".html";
        }

        Path outDir = Paths.get(trimOrEmpty(diffOutputFolder)).normalize().toAbsolutePath();
        Files.createDirectories(outDir);
        Path report = outDir.resolve(baseName).normalize();
        Path reportParent = report.getParent();
        if (reportParent != null) {
            Files.createDirectories(reportParent);
        }

        List<String> cmd = new ArrayList<>(12);
        cmd.add(wm);
        cmd.add("/noninteractive");
        cmd.add("/minimize");
        cmd.add("/r");
        cmd.add("/or");
        cmd.add(report.toString());
        cmd.add(left.toString());
        cmd.add(right.toString());

        ln(log, "[diffAcquire] コマンド: " + String.join(" ", cmd));
        ln(log, "[diffAcquire] report: " + report);

        new ProcessBuilder(cmd)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();

        return log.toString();
    }

    private static String trimOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static void ln(StringBuilder sb, String line) {
        sb.append(line).append('\n');
    }
}
