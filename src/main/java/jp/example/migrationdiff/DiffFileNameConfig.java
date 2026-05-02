package jp.example.migrationdiff;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * DIFF ファイル名コンボの選択肢・既定値。
 * {@link UiStateStore#stateDirectory()} 直下の {@value #FILE_NAME} があれば優先し、無ければクラスパスの {@code /diff-file-names.properties} を読む。
 */
public final class DiffFileNameConfig {

    public static final String FILE_NAME = "diff-file-names.properties";

    private final List<String> choices;
    private final String defaultValue;

    private DiffFileNameConfig(List<String> choices, String defaultValue) {
        this.choices = choices;
        this.defaultValue = defaultValue == null ? "" : defaultValue;
    }

    public List<String> getChoices() {
        return choices;
    }

    /** 設定ファイルの {@code default}、または最初の選択肢 */
    public String getDefaultValue() {
        return defaultValue;
    }

    public static DiffFileNameConfig load(Path userConfigFile) {
        Properties props = new Properties();
        boolean loadedUser = false;
        try {
            if (Files.isRegularFile(userConfigFile)) {
                try (Reader r = Files.newBufferedReader(userConfigFile, StandardCharsets.UTF_8)) {
                    props.load(r);
                }
                loadedUser = true;
            }
        } catch (IOException e) {
            System.err.println("DIFFファイル名設定の読込に失敗しました: " + userConfigFile + " — " + e.getMessage());
        }
        if (!loadedUser) {
            try (InputStream in = DiffFileNameConfig.class.getResourceAsStream("/diff-file-names.properties")) {
                if (in != null) {
                    props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                System.err.println("既定の DIFFファイル名設定の読込に失敗しました: " + e.getMessage());
            }
        }
        return fromProperties(props);
    }

    static DiffFileNameConfig fromProperties(Properties props) {
        List<String> list = new ArrayList<>();
        String choicesLine = props.getProperty("choices", "");
        if (choicesLine != null && !choicesLine.isBlank()) {
            for (String part : choicesLine.split(",")) {
                String s = part.trim();
                if (!s.isEmpty() && !list.contains(s)) {
                    list.add(s);
                }
            }
        }
        String def = props.getProperty("default", "");
        def = def == null ? "" : def.trim();

        if (!def.isEmpty() && !list.contains(def)) {
            list.add(0, def);
        }
        if (def.isEmpty() && !list.isEmpty()) {
            def = list.get(0);
        }
        if (!def.isEmpty() && list.isEmpty()) {
            list.add(def);
        }
        return new DiffFileNameConfig(List.copyOf(list), def);
    }
}
