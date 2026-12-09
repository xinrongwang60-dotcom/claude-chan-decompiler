/**
 * UpdateChecker —— 应用内更新检查器（低风险版：只检查、只提示、只打开网页，不碰本地文件）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** GitHub Releases 更新检查：读 latest 版本，比 Config.VERSION，失败静默。 */
public final class UpdateChecker {
    /** GitHub 仓库 API（latest release） */
    public static final String API_LATEST =
            "https://api.github.com/repos/xinrongwang60-dotcom/claude-chan-decompiler/releases/latest";
    /** Release 页（给浏览器打开用） */
    public static final String RELEASE_PAGE =
            "https://github.com/xinrongwang60-dotcom/claude-chan-decompiler/releases/latest";
    /** 自动检查间隔：24 小时（毫秒） */
    public static final long CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000;
    /** 响应体读取上限：256KB，防止异常大响应卡住 */
    private static final int MAX_BODY = 256 * 1024;

    private UpdateChecker() {}

    /** 远端发布信息 */
    public static final class UpdateInfo {
        public final String version;
        public final String notes;
        public final String url;

        public UpdateInfo(String version, String notes, String url) {
            this.version = UpdateChecker.normalizeVersion(version);
            this.notes = notes == null ? "" : notes.trim();
            this.url = url == null || url.trim().isEmpty() ? RELEASE_PAGE : url.trim();
        }
    }

    /**
     * 是否应该发起检查。force=true 时忽略开关与时间（手动点「检查更新」）；
     * 否则要求：开关开启 + 距上次检查超过 24h。
     */
    public static boolean shouldCheck(boolean force) {
        Config c = Config.get();
        if (force) return true;
        if (!c.updateCheckEnabled) return false;
        long last = c.lastUpdateCheck;
        return last <= 0 || System.currentTimeMillis() - last >= CHECK_INTERVAL_MS;
    }

    /** 标记本次已检查（写内存 + 落盘，失败忽略） */
    public static void markChecked() {
        Config c = Config.get();
        c.lastUpdateCheck = System.currentTimeMillis();
        try { c.save(); } catch (Exception ignored) { /* 保存失败不阻断主流程 */ }
    }

    /** 标记跳过某版本（下次自动检查不再提示该版本） */
    public static void markSkipped(String version) {
        Config c = Config.get();
        c.skippedVersion = version == null ? "" : version.trim();
        try { c.save(); } catch (Exception ignored) { /* 保存失败不阻断主流程 */ }
    }

    /** 当前版本是否被用户标记为「跳过」 */
    public static boolean isSkipped(String version) {
        String s = Config.get().skippedVersion;
        return s != null && !s.trim().isEmpty() && s.trim().equals(version);
    }

    /**
     * 拉取 latest release 信息。网络失败、解析失败、限流一律返回 null（静默），
     * 不向 UI 抛任何异常。
     */
    public static UpdateInfo fetch() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(API_LATEST).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "ClaudeChan-UpdateChecker");
            int code = conn.getResponseCode();
            if (code != 200) return null;
            String body = readBody(conn.getInputStream());
            if (body == null || body.trim().isEmpty()) return null;
            Object parsed = MiniJson.parse(body);
            if (!(parsed instanceof Map)) return null;
            Map<?, ?> m = (Map<?, ?>) parsed;
            Object tag = m.get("tag_name");
            if (tag == null) return null;
            String version = normalizeVersion(String.valueOf(tag));
            if (version.isEmpty()) return null;
            Object notes = m.get("body");
            Object url = m.get("html_url");
            return new UpdateInfo(version,
                    notes == null ? "" : String.valueOf(notes),
                    url == null ? RELEASE_PAGE : String.valueOf(url));
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Exception ignored) { /* 连接可能已断开 */ }
        }
    }

    /** 去掉 tag 的 v 前缀与空白，得到纯版本串 */
    public static String normalizeVersion(String v) {
        if (v == null) return "";
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1).trim();
        return s;
    }

    /**
     * 比较版本号：远端口径是否比本地新。按点分数字段逐段比较，非数字段按 0 处理。
     * 例：3.7.1 > 3.7.0；3.10.0 > 3.9.9；3.7 > 3.7.0（相等，不提示）。
     */
    public static boolean isNewer(String remote, String local) {
        String a = normalizeVersion(remote);
        String b = normalizeVersion(local);
        if (a.isEmpty() || b.isEmpty()) return false;
        String[] aa = a.split("\\.");
        String[] bb = b.split("\\.");
        int n = Math.max(aa.length, bb.length);
        for (int i = 0; i < n; i++) {
            int x = numAt(aa, i);
            int y = numAt(bb, i);
            if (x > y) return true;
            if (x < y) return false;
        }
        return false;
    }

    private static int numAt(String[] arr, int i) {
        if (i >= arr.length) return 0;
        String s = arr[i].trim();
        int end = 0;
        while (end < s.length() && Character.isDigit(s.charAt(end))) end++;
        if (end == 0) return 0;
        try {
            return Integer.parseInt(s.substring(0, end));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 读取响应体（限流 256KB，UTF-8） */
    private static String readBody(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n, total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > MAX_BODY) break;
            bo.write(buf, 0, n);
        }
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    /** 截断更新说明用于弹窗展示（GitHub body 可能很长） */
    public static String clipNotes(String notes, int maxChars) {
        if (notes == null) return "";
        String s = notes.trim();
        if (s.length() <= maxChars) return s;
        return s.substring(0, maxChars) + "\n…";
    }
}
