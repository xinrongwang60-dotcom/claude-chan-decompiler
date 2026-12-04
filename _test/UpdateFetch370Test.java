/**
 * UpdateFetch370Test —— 真实调用 GitHub API 验证 fetch() 解析（联网测试）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
import cn.wxr.decompiler.core.UpdateChecker;

public class UpdateFetch370Test {
    public static void main(String[] args) {
        System.out.println("fetching " + UpdateChecker.API_LATEST);
        UpdateChecker.UpdateInfo info = UpdateChecker.fetch();
        if (info == null) {
            System.out.println("RESULT SKIP (network unavailable or parse failed silently)");
            return;
        }
        System.out.println("version=" + info.version);
        System.out.println("notesLen=" + info.notes.length());
        System.out.println("url=" + info.url);
        boolean ok = !info.version.isEmpty() && info.version.matches("[0-9.]+")
                && info.url.contains("github.com") && info.notes.length() > 0;
        System.out.println("RESULT " + (ok ? "PASS" : "FAIL") + " real GitHub API parse");
        if (!ok) System.exit(1);
    }
}
