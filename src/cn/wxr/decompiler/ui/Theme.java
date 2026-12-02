package cn.wxr.decompiler.ui;

/** 全局主题入口：转交 ThemeManager（内置多套配色 / 导入 IDEA 主题）。 */
public final class Theme {
    private Theme() {
    }

    public static void applyGlobal(boolean dark) {
        ThemeManager.applyStartup();
    }
}
