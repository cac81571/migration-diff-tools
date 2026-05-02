package jp.example.migrationdiff;

import groovy.lang.Binding;
import groovy.lang.GroovyShell;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/**
 * Runs Groovy scripts from {@code scripts/} (or {@link #PROP_SCRIPTS_DIR}) with a shared binding map.
 */
public final class GroovyScriptRunner {

    public static final String PROP_SCRIPTS_DIR = "migration.diff.scripts.dir";

    /** {@link #runScriptCapturingStdout(String, Map)} の戻り値 */
    public static final class RunOutcome {
        private final Object returnValue;
        private final String stdout;

        public RunOutcome(Object returnValue, String stdout) {
            this.returnValue = returnValue;
            this.stdout = stdout != null ? stdout : "";
        }

        public Object getReturnValue() {
            return returnValue;
        }

        /** {@link System#out} と実行中に差し替えた {@link System#err} に出力されたテキスト */
        public String getStdout() {
            return stdout;
        }
    }

    private final Path scriptsDirectory;

    public GroovyScriptRunner(Path scriptsDirectory) {
        this.scriptsDirectory = Objects.requireNonNull(scriptsDirectory);
    }

    public static Path resolveScriptsDirectory() {
        String override = System.getProperty(PROP_SCRIPTS_DIR);
        if (override != null && !override.isBlank()) {
            return Path.of(override.trim()).toAbsolutePath().normalize();
        }
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path scripts = cwd.resolve("scripts");
        if (Files.isDirectory(scripts)) {
            return scripts;
        }
        return cwd;
    }

    public Object runScript(String scriptFileName, Map<String, Object> variables) throws IOException {
        return runScriptCapturingStdout(scriptFileName, variables).getReturnValue();
    }

    /**
     * 評価中のみ {@link System#out}/{@link System#err} をバッファへリダイレクトし、終了後に復元する。
     */
    public RunOutcome runScriptCapturingStdout(String scriptFileName, Map<String, Object> variables) throws IOException {
        Path scriptPath = scriptsDirectory.resolve(scriptFileName);
        if (!Files.isRegularFile(scriptPath)) {
            throw new IOException("スクリプトが見つかりません: " + scriptPath);
        }
        String source = Files.readString(scriptPath, StandardCharsets.UTF_8);
        Binding binding = new Binding();
        if (variables != null) {
            variables.forEach(binding::setVariable);
        }
        binding.setVariable("scriptsDir", scriptsDirectory.toString());

        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        PrintStream capture = new PrintStream(buf, true, StandardCharsets.UTF_8);
        PrintStream prevOut = System.out;
        PrintStream prevErr = System.err;
        Object value;
        try {
            System.setOut(capture);
            System.setErr(capture);
            GroovyShell shell = new GroovyShell(binding);
            value = shell.evaluate(source);
        } finally {
            System.setOut(prevOut);
            System.setErr(prevErr);
            capture.flush();
            capture.close();
        }
        return new RunOutcome(value, buf.toString(StandardCharsets.UTF_8));
    }
}
