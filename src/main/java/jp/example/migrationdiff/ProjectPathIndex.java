package jp.example.migrationdiff;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * プロジェクトフォルダ配下のファイルパス一覧を UTF-8 テキスト（1 行 1 パス）で書き出す。
 * ファイル名は絶対パス文字列の SHA-256（hex）のみ（拡張子なし）。保存先は {@link UiStateStore#stateDirectory()}/{@value #SUBDIR_NAME}。
 */
public final class ProjectPathIndex {

    static final String SUBDIR_NAME = "path-index";

    private ProjectPathIndex() {}

    public static Path indexDirectory() {
        return UiStateStore.stateDirectory().resolve(SUBDIR_NAME);
    }

    /**
     * {@code projectRoot} 以下の通常ファイルを再帰走査し、絶対パスを行ごとに書いたインデックスファイルを作成してそのパスを返す。
     *
     * @param projectRoot 存在するディレクトリ
     */
    public static Path writeRecursiveFilePaths(Path projectRoot) throws IOException {
        if (!Files.isDirectory(projectRoot)) {
            throw new IOException("フォルダではありません: " + projectRoot);
        }
        Path rootAbs = projectRoot.toAbsolutePath().normalize();
        String hash = sha256Hex(rootAbs.toString());
        Path dir = indexDirectory();
        Files.createDirectories(dir);
        Path out = dir.resolve(hash);
        try (Stream<Path> stream = Files.walk(rootAbs);
                BufferedWriter writer = Files.newBufferedWriter(out, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            stream.filter(Files::isRegularFile).forEachOrdered(p -> {
                try {
                    writer.write(p.toAbsolutePath().normalize().toString());
                    writer.newLine();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException u) {
            throw new IOException(u.getMessage(), u.getCause());
        }
        return out;
    }

    private static String sha256Hex(String input) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.ROOT, "%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

}
