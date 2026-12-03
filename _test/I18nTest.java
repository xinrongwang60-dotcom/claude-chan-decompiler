package cn.wxr.decompiler.core;

/**
 * v3.0.0 I18n 自测：四语言加载 / 回退 / key 缺失返回原文 / 语言切换。
 * 前置：res/i18n/*.properties 已拷贝到 build/res/i18n（appDir=build）。
 * 作者 wxr，日期 2026-12-03。
 */
public class I18nTest {
    private static int pass, fail;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) pass++;
        else fail++;
    }

    public static void main(String[] a) throws Exception {
        // 1) 默认中文
        Config.get().uiLanguage = "zh";
        I18n.reload();
        check("zh 默认", "zh".equals(I18n.lang()));
        check("zh 菜单=文件", "文件".equals(I18n.t("MainFrame.s7")));
        check("zh s18 含冒号", I18n.t("MainFrame.s18").startsWith("源文件:"));

        // 2) 英文
        Config.get().uiLanguage = "en";
        I18n.reload();
        check("en lang()", "en".equals(I18n.lang()));
        check("en 菜单=Files", "Files".equals(I18n.t("MainFrame.s7")));
        check("en 工具=Tools(T)", "Tools(T)".equals(I18n.t("MainFrame.s118")));
        check("en 主题名=Aurora · Day", "Aurora · Day".equals(I18n.t("ThemeManager.s570")));

        // 3) 日文（部分覆盖，未覆盖 key 回落中文）
        Config.get().uiLanguage = "ja";
        I18n.reload();
        check("ja 菜单=ファイル", "ファイル".equals(I18n.t("MainFrame.s7")));
        check("ja 未覆盖回落中文", I18n.t("DepsDialog.s416").startsWith("分析失败"));
        System.out.println("DEBUG ja s416=[" + I18n.t("DepsDialog.s416") + "]");

        // 4) 韩文
        Config.get().uiLanguage = "ko";
        I18n.reload();
        check("ko 菜单=파일", "파일".equals(I18n.t("MainFrame.s7")));
        check("ko 未覆盖回落中文", I18n.t("DepsDialog.s416").startsWith("分析失败"));

        // 5) 不存在的 key 原样返回
        check("缺 key 原样返回", "No.Such.Key".equals(I18n.t("No.Such.Key")));
        check("tf 不炸", I18n.tf("No.Such.Key", 1).equals("No.Such.Key"));

        // 6) 非法语言回落中文（wxr 2026-12-04: v3.4.0 后 fr 已是合法语言，改用 xx）
        Config.get().uiLanguage = "xx";
        I18n.reload();
        check("非法语言回落", I18n.t("MainFrame.s7").equals("文件"));

        // 7) v3.4.0 多语言：西文语言包 + 英文中间回退
        Config.get().uiLanguage = "fr";
        I18n.reload();
        check("fr 菜单=Fichiers", "Fichiers".equals(I18n.t("MainFrame.s7")));
        check("fr 未覆盖回落英文(非中文)", "Aurora · Day".equals(I18n.t("ThemeManager.s570")));
        check("fr 设置=Paramètres", "Paramètres".equals(I18n.t("MainFrame.s670")));

        Config.get().uiLanguage = "de";
        I18n.reload();
        check("de 菜单=Dateien", "Dateien".equals(I18n.t("MainFrame.s7")));
        check("de 未覆盖回落英文", "Aurora · Day".equals(I18n.t("ThemeManager.s570")));

        Config.get().uiLanguage = "ru";
        I18n.reload();
        check("ru 菜单=Файлы", "Файлы".equals(I18n.t("MainFrame.s7")));

        Config.get().uiLanguage = "vi";
        I18n.reload();
        check("vi 菜单=Tệp", "Tệp".equals(I18n.t("MainFrame.s7")));

        // 8) v3.4.0 繁体中文全量包
        Config.get().uiLanguage = "zh-TW";
        I18n.reload();
        check("zh-TW 菜单=檔案", "檔案".equals(I18n.t("MainFrame.s7")));
        check("zh-TW 设置=設定", "設定".equals(I18n.t("MainFrame.s670")));

        // 9) 恢复中文
        Config.get().uiLanguage = "zh";
        I18n.reload();
        check("恢复 zh", "文件".equals(I18n.t("MainFrame.s7")));

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 2);
    }
}
