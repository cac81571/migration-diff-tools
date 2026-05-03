package jp.example.migrationdiff;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * 「収集」「コピー」「クリア」のファイル操作（従来 Groovy スクリプト相当）。
 */
public final class CollectCopyClearService {

    private CollectCopyClearService() {}

    public static String collect(
            CollectUiBridge collectUi,
            String beforeProjectPath,
            String afterProjectPath,
            String beforeAdditionalMultiline,
            String afterAdditionalMultiline) throws IOException {
        StringBuilder log = new StringBuilder();
        Objects.requireNonNull(collectUi, "collectUi");
        Path beforeRoot = Paths.get(trimOrEmpty(beforeProjectPath)).normalize().toAbsolutePath();
        Path afterRoot = Paths.get(trimOrEmpty(afterProjectPath)).normalize().toAbsolutePath();
        if (!Files.isDirectory(beforeRoot)) {
            throw new IllegalStateException("移行前プロジェクトがフォルダではありません: " + beforeRoot);
        }
        if (!Files.isDirectory(afterRoot)) {
            throw new IllegalStateException("移行後プロジェクトがフォルダではありません: " + afterRoot);
        }

        collectUi.clearCopySourceTables();
        ln(log, "[collect] コピー元フォルダ列をクリアしました");

        List<Path> beforeFilePathList = buildFilePathList(beforeRoot);
        List<Path> afterFilePathList = buildFilePathList(afterRoot);

        int beforeAdded = 0;
        for (String raw : toLines(beforeAdditionalMultiline)) {
            Path candidate = resolveCandidate(beforeRoot, raw);
            if (Files.isRegularFile(candidate)) {
                String folderRel = relativeFolderPathForProjectFile(beforeRoot, candidate);
                String fn = fileNameOrEmpty(candidate);
                if (collectUi.appendBeforeCopySourceRelative(folderRel, fn)) {
                    beforeAdded++;
                }
            } else {
                String name = fileNameOf(raw);
                Path hit = findByFileName(beforeFilePathList, name);
                if (hit != null && Files.isRegularFile(hit)) {
                    String folderRel = relativeFolderPathForProjectFile(beforeRoot, hit);
                    String fn = fileNameOrEmpty(hit);
                    if (collectUi.appendBeforeCopySourceRelative(folderRel, fn)) {
                        beforeAdded++;
                        ln(log, "[collect][移行前] 未存在のためファイル名検索で補完: " + raw + " -> "
                                + PathGridTables.bindingRelativeFilePath(fn, folderRel));
                    }
                } else {
                    ln(log, "[collect][移行前] 未存在かつファイル名検索も未ヒット: " + raw);
                }
            }
        }

        int afterAdded = 0;
        for (String raw : toLines(afterAdditionalMultiline)) {
            Path candidate = resolveCandidate(afterRoot, raw);
            if (Files.isRegularFile(candidate)) {
                String folderRel = relativeFolderPathForProjectFile(afterRoot, candidate);
                String fn = fileNameOrEmpty(candidate);
                if (collectUi.appendAfterCopySourceRelative(folderRel, fn)) {
                    afterAdded++;
                }
            } else {
                String name = fileNameOf(raw);
                Path hit = findByFileName(afterFilePathList, name);
                if (hit != null && Files.isRegularFile(hit)) {
                    String folderRel = relativeFolderPathForProjectFile(afterRoot, hit);
                    String fn = fileNameOrEmpty(hit);
                    if (collectUi.appendAfterCopySourceRelative(folderRel, fn)) {
                        afterAdded++;
                        ln(log, "[collect][移行後] 未存在のためファイル名検索で補完: " + raw + " -> "
                                + PathGridTables.bindingRelativeFilePath(fn, folderRel));
                    }
                } else {
                    ln(log, "[collect][移行後] 未存在かつファイル名検索も未ヒット: " + raw);
                }
            }
        }

        ln(log, "[collect] 収集完了: 移行前 " + beforeAdded + " 件, 移行後 " + afterAdded + " 件 をコピー元フォルダへ追加");
        collectUi.sortCopySourceTablesByPath();
        ln(log, "[collect] コピー元フォルダをパス順にソートしました");
        return log.toString();
    }

    public static String copy(
            CollectUiBridge collectUi,
            CopyUiBridge copyUi,
            String beforeProjectPath,
            String afterProjectPath,
            String beforeCopyDestPath,
            String afterCopyDestPath,
            String beforeTargetFilePaths,
            String afterTargetFilePaths) throws IOException {
        StringBuilder log = new StringBuilder();
        Objects.requireNonNull(collectUi, "collectUi");
        Objects.requireNonNull(copyUi, "copyUi");

        copyUi.clearCopyDestTables();
        ln(log, "[copy] コピー先フォルダ列をクリアしました");

        Path beforeRoot = Paths.get(trimOrEmpty(beforeProjectPath)).normalize().toAbsolutePath();
        Path beforeDestRoot = Paths.get(trimOrEmpty(beforeCopyDestPath)).normalize().toAbsolutePath();
        Path afterRoot = Paths.get(trimOrEmpty(afterProjectPath)).normalize().toAbsolutePath();
        Path afterDestRoot = Paths.get(trimOrEmpty(afterCopyDestPath)).normalize().toAbsolutePath();

        int beforeCopied = copySide(log, "移行前", beforeRoot, beforeDestRoot, beforeTargetFilePaths);
        List<PathGridTables.GridFileRow> beforeListed = listCopyDestFileRows(beforeDestRoot);
        copyUi.setBeforeCopyDestPaths(beforeListed);
        ln(log, "[copy][移行前] コピー先一覧（ファイル名・フォルダ）: " + beforeListed.size() + " 件");

        int afterCopied = copySide(log, "移行後", afterRoot, afterDestRoot, afterTargetFilePaths);
        List<PathGridTables.GridFileRow> afterListed = listCopyDestFileRows(afterDestRoot);
        copyUi.setAfterCopyDestPaths(afterListed);
        ln(log, "[copy][移行後] コピー先一覧（ファイル名・フォルダ）: " + afterListed.size() + " 件");

        collectUi.sortCopySourceTablesByPath();
        ln(log, "[copy] コピー元フォルダをパス順にソートしました");
        ln(log, "[copy] 完了: 移行前 " + beforeCopied + " 件, 移行後 " + afterCopied + " 件");
        return log.toString();
    }

    public static String clearCopyDest(CopyUiBridge copyUi, String beforeCopyDestPath, String afterCopyDestPath)
            throws IOException {
        StringBuilder log = new StringBuilder();
        Objects.requireNonNull(copyUi, "copyUi");
        copyUi.clearCopyDestTables();
        ln(log, "[clear] コピー先フォルダ列をクリアしました");

        Path beforeDestRoot = Paths.get(trimOrEmpty(beforeCopyDestPath)).normalize().toAbsolutePath();
        Path afterDestRoot = Paths.get(trimOrEmpty(afterCopyDestPath)).normalize().toAbsolutePath();

        clearDirectoryContents(beforeDestRoot);
        ln(log, "[clear][移行前] コピー先フォルダ配下を空にしました: " + beforeDestRoot);
        clearDirectoryContents(afterDestRoot);
        ln(log, "[clear][移行後] コピー先フォルダ配下を空にしました: " + afterDestRoot);
        ln(log, "[clear] 完了");
        return log.toString();
    }

    private static int copySide(
            StringBuilder log, String label, Path projectRoot, Path copyDestRoot, String sourceMultiline)
            throws IOException {
        if (!Files.isDirectory(projectRoot)) {
            throw new IllegalStateException(label + "プロジェクトがフォルダではありません: " + projectRoot);
        }
        clearDirectoryContents(copyDestRoot);
        ln(log, "[copy][" + label + "] コピー先フォルダを空にしました: " + copyDestRoot);
        int copied = 0;
        for (String raw : toLines(sourceMultiline)) {
            Path src = resolveSource(projectRoot, raw);
            if (Files.isRegularFile(src)) {
                Path rel = relativeFromRoot(projectRoot, src);
                Path dst = copyDestRoot.resolve(rel).normalize();
                Path parent = dst.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                copied++;
                ln(log, "[copy][" + label + "] コピー: " + src + " -> " + dst);
            } else if (Files.isDirectory(src)) {
                copied += copyDirectoryTree(log, label, projectRoot, copyDestRoot, src);
            } else {
                ln(log, "[copy][" + label + "] コピー元が未存在のためスキップ: " + raw);
            }
        }
        return copied;
    }

    /**
     * プロジェクトルート配下のディレクトリを走査し、通常ファイルをコピー先へ相対パス維持でコピーする。
     *
     * @return コピーしたファイル数
     */
    private static int copyDirectoryTree(
            StringBuilder log, String label, Path projectRoot, Path copyDestRoot, Path sourceDirAbs)
            throws IOException {
        int n = 0;
        try (Stream<Path> stream = Files.walk(sourceDirAbs)) {
            List<Path> files = stream.filter(Files::isRegularFile).sorted().toList();
            for (Path file : files) {
                Path relFile;
                try {
                    relFile = projectRoot.relativize(file.normalize());
                } catch (IllegalArgumentException ex) {
                    ln(log, "[copy][" + label + "] プロジェクト外のためスキップ: " + file);
                    continue;
                }
                Path dst = copyDestRoot.resolve(relFile).normalize();
                Path parent = dst.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(file, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                n++;
                ln(log, "[copy][" + label + "] コピー: " + file + " -> " + dst);
            }
        }
        return n;
    }

    /** コピー先ルート直下の各通常ファイルを、ファイル名＋親フォルダの相対パス（ルート直下は {@code "."}）の行にして返す */
    private static List<PathGridTables.GridFileRow> listCopyDestFileRows(Path root) throws IOException {
        List<PathGridTables.GridFileRow> out = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return out;
        }
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile).forEach(p -> {
                Path fn = p.getFileName();
                String fileName = fn == null ? "" : fn.toString();
                Path parent = p.getParent();
                String folder;
                if (parent == null) {
                    folder = ".";
                } else {
                    try {
                        Path relParent = root.relativize(parent.normalize());
                        String s = norm(relParent.toString());
                        folder = s.isEmpty() ? "." : s;
                    } catch (IllegalArgumentException e) {
                        folder = ".";
                    }
                }
                out.add(new PathGridTables.GridFileRow(fileName, folder));
            });
        }
        return out;
    }

    /**
     * 収集でフォルダ列に載せる相対パス（{@code file} の親をプロジェクトルートからの相対にする。ルート直下ファイルは
     * {@code "."}）。
     */
    private static String relativeFolderPathForProjectFile(Path projectRoot, Path fileAbs) {
        Path abs = fileAbs.normalize();
        Path parent = abs.getParent();
        if (parent == null) {
            return ".";
        }
        try {
            Path rel = projectRoot.normalize().relativize(parent.normalize());
            String s = norm(rel.toString());
            return s.isEmpty() ? "." : s;
        } catch (IllegalArgumentException e) {
            return ".";
        }
    }

    private static void clearDirectoryContents(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            Files.createDirectories(dir);
            return;
        }
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("コピー先がフォルダではありません: " + dir);
        }
        List<Path> targets = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.filter(p -> !p.equals(dir)).forEach(targets::add);
        }
        targets.sort(Comparator.comparingInt(Path::getNameCount).reversed());
        for (Path p : targets) {
            Files.deleteIfExists(p);
        }
    }

    private static Path resolveSource(Path projectRoot, String raw) {
        Path p = Paths.get(raw);
        return p.isAbsolute() ? p.normalize() : projectRoot.resolve(raw).normalize();
    }

    private static Path relativeFromRoot(Path root, Path src) {
        try {
            return root.relativize(src).normalize();
        } catch (IllegalArgumentException ignored) {
            Path fn = src.getFileName();
            return fn == null ? src : fn;
        }
    }

    private static List<Path> buildFilePathList(Path root) throws IOException {
        List<Path> list = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(p -> Files.isRegularFile(p)).forEach(p -> list.add(p.normalize()));
        }
        return list;
    }

    private static Path findByFileName(List<Path> list, String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return null;
        }
        for (Path p : list) {
            try {
                if (p.getFileName().toString().equalsIgnoreCase(fileName)) {
                    return p;
                }
            } catch (Exception ignored) {
                // skip
            }
        }
        return null;
    }

    private static String fileNameOrEmpty(Path fileAbs) {
        Path fn = fileAbs.getFileName();
        return fn == null ? "" : fn.toString();
    }

    private static String fileNameOf(String raw) {
        try {
            Path p = Paths.get(raw);
            Path fn = p.getFileName();
            return fn == null ? "" : fn.toString();
        } catch (Exception ignored) {
            String s = norm(raw);
            int pos = s.lastIndexOf('/');
            return pos >= 0 ? s.substring(pos + 1) : s;
        }
    }

    private static String toUiPath(Path root, Path abs) {
        try {
            return norm(root.relativize(abs).toString());
        } catch (IllegalArgumentException ignored) {
            return norm(abs.toString());
        }
    }

    private static Path resolveCandidate(Path root, String raw) {
        Path p = Paths.get(raw);
        return p.isAbsolute() ? p.normalize() : root.resolve(raw).normalize();
    }

    private static String norm(String s) {
        return s.replace('\\', '/').trim();
    }

    private static List<String> toLines(String text) {
        if (text == null || text.trim().isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String t = line.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private static String trimOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static void ln(StringBuilder sb, String line) {
        sb.append(line).append('\n');
    }
}
