/**
 * Theme —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.ui;

/** 全局主题入口：转交 ThemeManager（内置多套配色 / 导入 IDEA 主题）。 */
public final class Theme {
    private Theme() {
    }

    public static void applyGlobal(boolean dark) {
        ThemeManager.applyStartup();
    }
}
