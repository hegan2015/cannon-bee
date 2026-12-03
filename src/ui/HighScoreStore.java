package ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 最高分落盘（需求 §3.8：`cannon-bee/.highscore`）。
 *
 * <p>刻意做成"纯文本一行整数"，不引 JSON/序列化：出错时用户可以直接
 * 打开文件看懂、改掉。任何 IO 失败都静默降级为 0，持久化永远不该
 * 影响一局的正常进行。
 */
final class HighScoreStore {

    /** 默认路径：相对启动目录（run.sh 会先 cd 到项目根）。 */
    static final Path DEFAULT_PATH = Paths.get(".highscore");

    private HighScoreStore() {}

    static int load() {
        return load(DEFAULT_PATH);
    }

    static int load(Path path) {
        try {
            if (!Files.isReadable(path)) return 0;
            String s = Files.readString(path, StandardCharsets.UTF_8).trim();
            if (s.isEmpty()) return 0;
            int v = Integer.parseInt(s);
            return Math.max(v, 0);
        } catch (IOException | NumberFormatException e) {
            // 文件损坏或读不了：当作没有记录，绝不因此中断游戏
            return 0;
        }
    }

    static void save(int score) {
        save(DEFAULT_PATH, score);
    }

    static void save(Path path, int score) {
        try {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.writeString(path, Integer.toString(Math.max(score, 0)),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            // 只读目录、磁盘满等情况：不影响游戏
        }
    }
}
