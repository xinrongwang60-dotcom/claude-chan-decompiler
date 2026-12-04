/**
 * UpdateChecker370Test —— 更新检查器核心逻辑单测
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.UpdateChecker;

public class UpdateChecker370Test {
    static int pass = 0, fail = 0;

    static void ok(String name, boolean cond) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) {
        // normalizeVersion：去 v 前缀
        ok("normalize v prefix", "3.7.0".equals(UpdateChecker.normalizeVersion("v3.7.0")));
        ok("normalize V prefix", "3.7.0".equals(UpdateChecker.normalizeVersion("V3.7.0")));
        ok("normalize plain", "3.7.1".equals(UpdateChecker.normalizeVersion("3.7.1")));
        ok("normalize null", "".equals(UpdateChecker.normalizeVersion(null)));
        ok("normalize blank", "".equals(UpdateChecker.normalizeVersion("  ")));

        // isNewer：逐段数字比较
        ok("patch newer", UpdateChecker.isNewer("v3.7.1", "3.7.0"));
        ok("minor newer", UpdateChecker.isNewer("3.8.0", "3.7.9"));
        ok("major newer", UpdateChecker.isNewer("v4.0.0", "3.9.9"));
        ok("double digit minor", UpdateChecker.isNewer("3.10.0", "3.9.9"));
        ok("equal not newer", !UpdateChecker.isNewer("3.7.0", "v3.7.0"));
        ok("older not newer", !UpdateChecker.isNewer("3.6.0", "3.7.0"));
        ok("v vs plain equal", !UpdateChecker.isNewer("v3.7.0", "3.7"));
        ok("suffix handled", UpdateChecker.isNewer("3.7.1-beta", "3.7.0"));

        // clipNotes
        String shortText = "line1\nline2";
        ok("clip short unchanged", shortText.equals(UpdateChecker.clipNotes(shortText, 100)));
        String longText = new String(new char[500]).replace('\0', 'x');
        String clipped = UpdateChecker.clipNotes(longText, 100);
        ok("clip long truncated", clipped.length() < longText.length() && clipped.endsWith("…"));
        ok("clip null empty", "".equals(UpdateChecker.clipNotes(null, 50)));

        // shouldCheck / markSkipped（用内存态，不改磁盘——save 失败被吞）
        Config c = Config.get();
        boolean oldEnabled = c.updateCheckEnabled;
        long oldLast = c.lastUpdateCheck;
        String oldSkip = c.skippedVersion;
        try {
            c.updateCheckEnabled = false;
            c.lastUpdateCheck = 0L;
            ok("disabled no auto check", !UpdateChecker.shouldCheck(false));
            ok("force overrides disabled", UpdateChecker.shouldCheck(true));

            c.updateCheckEnabled = true;
            c.lastUpdateCheck = 0L;
            ok("never checked -> should", UpdateChecker.shouldCheck(false));
            c.lastUpdateCheck = System.currentTimeMillis();
            ok("just checked -> skip", !UpdateChecker.shouldCheck(false));
            c.lastUpdateCheck = System.currentTimeMillis() - UpdateChecker.CHECK_INTERVAL_MS - 1000;
            ok("interval passed -> should", UpdateChecker.shouldCheck(false));

            UpdateChecker.markSkipped("v3.7.0");
            ok("markSkipped recorded", "v3.7.0".equals(c.skippedVersion));
            ok("isSkipped yes", UpdateChecker.isSkipped("v3.7.0"));
            ok("isSkipped no", !UpdateChecker.isSkipped("3.7.1"));
        } finally {
            c.updateCheckEnabled = oldEnabled;
            c.lastUpdateCheck = oldLast;
            c.skippedVersion = oldSkip;
        }

        // UpdateInfo 构造器兜底（url 空走 RELEASE_PAGE）
        UpdateChecker.UpdateInfo info = new UpdateChecker.UpdateInfo("v3.8.0", null, "");
        ok("info version normalized", "3.8.0".equals(info.version));
        ok("info notes empty", "".equals(info.notes));
        ok("info url fallback", UpdateChecker.RELEASE_PAGE.equals(info.url));

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
