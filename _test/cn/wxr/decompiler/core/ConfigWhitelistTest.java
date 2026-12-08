/**
 * ConfigWhitelistTest —— 配置白名单回归（主题 / 界面语言）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.9.0）
 *
 * 【为什么需要这个测试】
 *   /api/config 曾直接把请求里的 theme、lang 写进 config.properties。
 *   一条 `"theme":"blink"` 会让前端落进未定义的暗色分支，重启后还带着脏值；
 *   非法 lang 同理会让界面语言菜单显示空白。白名单必须只有一份，
 *   API 写入和本地读取共用，否则两边迟早漂移。
 *
 * 【覆盖】
 *   1) 主题规范化只认 light/dark/aurora，大小写/空白不敏感
 *   2) 语言规范化只认 Config.LANGS，zh-tw 写回标准写法 zh-TW
 *   3) isSupported* 与 normalize* 判定一致
 *   4) 当前生效配置本身必须落在白名单内
 */
package cn.wxr.decompiler.core;

public class ConfigWhitelistTest {

    static int pass = 0;
    static int fail = 0;

    static void check(String name, boolean ok, String why) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name);
        } else {
            fail++;
            System.out.println("  FAIL  " + name + " :: " + why);
        }
    }

    public static void main(String[] args) {
        System.out.println("=== ConfigWhitelistTest ===");

        check("主题规范化：DARK → dark",
                "dark".equals(Config.normalizeTheme("  DARK  ")),
                "实际=" + Config.normalizeTheme("  DARK  "));
        check("主题规范化：aurora 保留",
                "aurora".equals(Config.normalizeTheme("aurora")),
                "实际=" + Config.normalizeTheme("aurora"));
        check("主题规范化：非法值返回 null",
                Config.normalizeTheme("blink") == null,
                "非法主题被放行了");
        check("主题空值安全",
                Config.normalizeTheme(null) == null && Config.normalizeTheme("   ") == null,
                "null/空白应判非法");
        check("isSupportedTheme 与 normalizeTheme 一致",
                Config.isSupportedTheme(" Light ") && !Config.isSupportedTheme("__bad__"),
                "两个白名单入口不一致");

        check("语言规范化：zh-tw → zh-TW",
                "zh-TW".equals(Config.normalizeLang(" zh-tw ")),
                "实际=" + Config.normalizeLang(" zh-tw "));
        check("语言规范化：en 保留",
                "en".equals(Config.normalizeLang("EN")),
                "实际=" + Config.normalizeLang("EN"));
        check("语言规范化：非法值返回 null",
                Config.normalizeLang("xx-pirate") == null,
                "非法语言被放行了");
        check("语言空值安全",
                Config.normalizeLang(null) == null && Config.normalizeLang("  ") == null,
                "null/空白应判非法");
        check("isSupportedLang 与 normalizeLang 一致",
                Config.isSupportedLang("FR") && !Config.isSupportedLang("xx-pirate"),
                "两个白名单入口不一致");

        Config cfg = Config.get();
        check("当前主题在白名单内",
                Config.isSupportedTheme(cfg.theme),
                "theme=" + cfg.theme);
        check("当前语言在白名单内",
                Config.isSupportedLang(cfg.uiLanguage),
                "lang=" + cfg.uiLanguage);

        System.out.println("=== 结果: " + pass + " 通过, " + fail + " 失败 ===");
        if (fail > 0) System.exit(1);
    }
}
