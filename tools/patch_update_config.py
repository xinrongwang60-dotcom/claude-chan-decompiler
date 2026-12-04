# -*- coding: utf-8 -*-
"""v3.7.0 wxr 2026-12-04：Config 增加自更新检查的持久字段（带断言的精确补丁）"""
import io, sys

p = 'src/cn/wxr/decompiler/core/Config.java'
s = io.open(p, encoding='utf-8').read()

def rep(old, new, tag):
    global s
    if s.count(old) != 1:
        print('BAD %s count=%d' % (tag, s.count(old))); sys.exit(2)
    s = s.replace(old, new, 1)

# 1) 字段声明
rep(
'''    public volatile int uiFontSize = 13;
    public volatile int uiScale = 100;
''',
'''    public volatile int uiFontSize = 13;
    public volatile int uiScale = 100;
    // v3.7.0 wxr 2026-12-04：应用内更新检查（低风险版，只检查/只提示，不替换任何文件）
    /** 启动时是否自动检查更新（默认开，可在设置中心关闭） */
    public volatile boolean updateCheckEnabled = true;
    /** 上次检查时间（毫秒时间戳，0=从未检查） */
    public volatile long lastUpdateCheck = 0L;
    /** 用户选择「跳过此版本」的版本号（该版本不再自动提示） */
    public volatile String skippedVersion = "";
''', 'fields')

# 2) load：在 engineThreads 校验后加读取
rep(
'''        prefetchEnabled = boolProp(p, "prefetchEnabled", true);
        theme = p.getProperty("theme");
''',
'''        prefetchEnabled = boolProp(p, "prefetchEnabled", true);
        // v3.7.0 wxr：更新检查配置
        updateCheckEnabled = boolProp(p, "updateCheckEnabled", true);
        lastUpdateCheck = longProp(p, "lastUpdateCheck", 0L);
        String sv = p.getProperty("skippedVersion");
        skippedVersion = sv == null ? "" : sv.trim();
        theme = p.getProperty("theme");
''', 'load')

# 3) longProp 辅助方法
rep(
'''    /** 布尔属性读取：缺省回落默认值 */
    private static boolean boolProp(Properties p, String key, boolean def) {
''',
'''    /** 长整数属性读取：缺省/非法回落默认值（更新检查时间戳用） */
    private static long longProp(Properties p, String key, long def) {
        try {
            return Long.parseLong(p.getProperty(key, String.valueOf(def)).trim());
        } catch (Exception e) {
            return def;
        }
    }

    /** 布尔属性读取：缺省回落默认值 */
    private static boolean boolProp(Properties p, String key, boolean def) {
''', 'longProp')

# 4) save：在 uiScale 后写盘（找 save() 里的 uiScale 行）
rep(
'''        p.setProperty("uiScale", String.valueOf(uiScale));
        p.setProperty("ffPreset", ffPreset == null ? "default" : ffPreset);
''',
'''        p.setProperty("uiScale", String.valueOf(uiScale));
        p.setProperty("updateCheckEnabled", String.valueOf(updateCheckEnabled));
        p.setProperty("lastUpdateCheck", String.valueOf(lastUpdateCheck));
        p.setProperty("skippedVersion", skippedVersion == null ? "" : skippedVersion);
        p.setProperty("ffPreset", ffPreset == null ? "default" : ffPreset);
''', 'save')

io.open(p, 'w', encoding='utf-8').write(s)
print('OK Config update fields patched')
