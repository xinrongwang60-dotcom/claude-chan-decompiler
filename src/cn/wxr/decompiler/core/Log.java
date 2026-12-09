/**
 * Log —— 统一日志出口（v3.17.2）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-10（v3.17.2）
 *
 * 【为什么需要它】
 * 这个项目的 CLI 把 stdout 当契约用：`--audit` 输出 JSON、`--tools` 输出工具清单、
 * `--apk-info` 输出 APK 摘要，AI Agent 与 CI 都直接解析这些内容。
 * 一旦库代码往 stdout 打一行调试信息，JSON 就被污染、Agent 直接解析失败。
 *
 * 所以这里立两条规矩：
 *  1. Log 只写 stderr，永不碰 stdout；
 *  2. 库代码（除 Cli / Main 两个入口）不得直接 System.out，由自检门禁守着。
 *
 * 【级别】
 *   ERROR < WARN < INFO < DEBUG
 * 默认 WARN：只出真正的异常线索，正常使用看不到任何输出。
 * 打开方式（优先级从高到低）：
 *  - CLI 参数 --verbose（等价 DEBUG）/ --quiet（等价 ERROR）
 *  - 系统属性 -Dcc.log.level=debug
 *  - 环境变量 CC_LOG_LEVEL=debug
 *  - 兼容旧开关 -Dcc.cache.debug（存在即 DEBUG）
 */
package cn.wxr.decompiler.core;

import java.io.PrintStream;
import java.text.SimpleDateFormat;
import java.util.Date;

public final class Log {

    public static final int ERROR = 1;
    public static final int WARN = 2;
    public static final int INFO = 3;
    public static final int DEBUG = 4;

    /** 永远写 stderr：stdout 是命令输出契约，不能被日志污染。 */
    private static final PrintStream OUT = System.err;

    private static volatile int level = WARN;
    private static volatile boolean withTime = false;

    static {
        // 静态初始化时按「系统属性 → 环境变量 → 旧开关」推断一次级别，
        // 这样命令行工具不加任何参数也能被 CC_LOG_LEVEL 控制。
        String v = System.getProperty("cc.log.level");
        if (v == null || v.isEmpty()) v = System.getenv("CC_LOG_LEVEL");
        if (v != null && !v.isEmpty()) setLevelByName(v);
        if (System.getProperty("cc.cache.debug") != null) level = DEBUG;
    }

    private Log() {
    }

    // ---------- 配置 ----------

    public static void setLevel(int l) {
        level = l < ERROR ? ERROR : (l > DEBUG ? DEBUG : l);
    }

    public static int level() {
        return level;
    }

    /** 接受 error / warn / info / debug（大小写不敏感），非法值保持原级别。 */
    public static void setLevelByName(String name) {
        if (name == null) return;
        String n = name.trim().toLowerCase(java.util.Locale.ROOT);
        if ("error".equals(n) || "quiet".equals(n) || "0".equals(n)) setLevel(ERROR);
        else if ("warn".equals(n) || "warning".equals(n) || "1".equals(n)) setLevel(WARN);
        else if ("info".equals(n) || "2".equals(n)) setLevel(INFO);
        else if ("debug".equals(n) || "verbose".equals(n) || "3".equals(n)) setLevel(DEBUG);
    }

    /** 输出是否带时间戳（默认不带，CLI 场景下时间戳只是噪音）。 */
    public static void setWithTime(boolean on) {
        withTime = on;
    }

    public static boolean isDebug() {
        return level >= DEBUG;
    }

    public static boolean isInfo() {
        return level >= INFO;
    }

    // ---------- 输出 ----------

    public static void error(String tag, Object msg) {
        write(ERROR, "ERROR", tag, msg);
    }

    public static void error(String tag, Object msg, Throwable t) {
        write(ERROR, "ERROR", tag, msg);
        if (t != null && level >= DEBUG) t.printStackTrace(OUT);
    }

    public static void warn(String tag, Object msg) {
        write(WARN, "WARN", tag, msg);
    }

    public static void info(String tag, Object msg) {
        write(INFO, "INFO", tag, msg);
    }

    public static void debug(String tag, Object msg) {
        write(DEBUG, "DEBUG", tag, msg);
    }

    public static void debug(String tag, Object msg, Throwable t) {
        if (!isDebug()) return;
        write(DEBUG, "DEBUG", tag, msg);
        if (t != null) t.printStackTrace(OUT);
    }

    /**
     * 自检探针：只在 DEBUG 级别输出，且刻意走 stdout。
     *
     * 用于 GUI 自检这类"需要被外部脚本抓取"的场景——但它和普通日志一样默认关闭，
     * 不会在正常使用时往 stdout 吐东西。目前没有调用方，保留给后续 GUI 自动化。
     */
    public static void probe(String tag, Object msg) {
        if (!isDebug()) return;
        System.out.println("PROBE " + tag + " " + msg);
    }

    private static void write(int lv, String name, String tag, Object msg) {
        if (lv > level) return;
        StringBuilder sb = new StringBuilder(64);
        if (withTime) {
            sb.append(new SimpleDateFormat("HH:mm:ss.SSS").format(new Date())).append(' ');
        }
        sb.append('[').append(name).append(']');
        if (tag != null && !tag.isEmpty()) sb.append('[').append(tag).append(']');
        sb.append(' ').append(msg == null ? "null" : String.valueOf(msg));
        OUT.println(sb.toString());
        OUT.flush();
    }
}
