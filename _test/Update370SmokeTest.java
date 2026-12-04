/**
 * Update370SmokeTest —— v3.7.0 应用内更新检查 GUI 冒烟（低风险版）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.7.0）
 */
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.core.UpdateChecker;
import cn.wxr.decompiler.ui.MainFrame;
import cn.wxr.decompiler.ui.UpdateDialog;

import java.lang.reflect.Method;
import java.lang.reflect.Field;

/** 验证更新检查功能的结构完整性：类/方法/字段/i18n 全都到位，不联网不弹窗。 */
public class Update370SmokeTest {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) throws Exception {
        // 1) UpdateChecker API 齐全
        for (String m : new String[]{"fetch", "normalizeVersion", "isNewer", "shouldCheck",
                "markChecked", "markSkipped", "isSkipped", "clipNotes"}) {
            boolean found = false;
            for (Method mm : UpdateChecker.class.getDeclaredMethods())
                if (mm.getName().equals(m)) { found = true; break; }
            check("UpdateChecker." + m + " exists", found);
        }

        // 2) UpdateDialog 类可加载且有 (Frame, UpdateInfo) 构造器
        boolean ctor = false;
        for (java.lang.reflect.Constructor<?> c : UpdateDialog.class.getDeclaredConstructors())
            if (c.getParameterCount() == 2) ctor = true;
        check("UpdateDialog 2-arg constructor", ctor);

        // 3) MainFrame.checkUpdateAsync(boolean) 存在
        boolean m = false;
        for (Method mm : MainFrame.class.getDeclaredMethods())
            if (mm.getName().equals("checkUpdateAsync")) m = true;
        check("MainFrame.checkUpdateAsync exists", m);

        // 4) Config 新字段存在且有默认值
        boolean f1 = false, f2 = false, f3 = false;
        for (Field f : Config.class.getDeclaredFields()) {
            if (f.getName().equals("updateCheckEnabled")) f1 = true;
            if (f.getName().equals("lastUpdateCheck")) f2 = true;
            if (f.getName().equals("skippedVersion")) f3 = true;
        }
        check("Config.updateCheckEnabled field", f1);
        check("Config.lastUpdateCheck field", f2);
        check("Config.skippedVersion field", f3);
        check("Config.updateCheckEnabled default true", Config.get().updateCheckEnabled);

        // 5) i18n key 全部有译文（不返回 key 本身）
        String[] keys = {"MainFrame.s690", "SettingsDialog.s39", "SettingsDialog.s40",
                "UpdateDialog.s1", "UpdateDialog.s2", "UpdateDialog.s3", "UpdateDialog.s4",
                "UpdateDialog.s5", "UpdateDialog.s6", "UpdateDialog.s7", "UpdateDialog.s8"};
        for (String k : keys) {
            String v = I18n.t(k);
            check("i18n " + k, v != null && !v.equals(k) && !v.trim().isEmpty());
        }

        // 6) UpdateDialog.s2 带 {0}/{1} 占位符
        String pattern = I18n.t("UpdateDialog.s2");
        check("UpdateDialog.s2 has placeholders", pattern.contains("{0}") && pattern.contains("{1}"));

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
