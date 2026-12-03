# -*- coding: utf-8 -*-
"""wxr 2026-12-04 v3.5.0：Project 缓存指纹纳入引擎参数；ensureDecompiled 支持同包批量预取"""
import io
p = r"D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\core\Project.java"
s = io.open(p, encoding="utf-8").read()

def rep(old, new):
    global s
    if old not in s:
        raise SystemExit("NOT FOUND: " + old[:100])
    s = s.replace(old, new, 1)

# 1. checkEngineCache：把参数指纹写进 engine.txt 一起比对
old = '''    /** 同一输入的缓存若来自其他引擎，丢弃旧反编译产物，避免串引擎 */
    private void checkEngineCache() {
        File tag = new File(workDir, ENGINE_TAG);
        String cur = engine == null ? "" : engine.name();
        String old = null;
        if (tag.isFile()) {
            try {
                old = new String(java.nio.file.Files.readAllBytes(tag.toPath()),
                        StandardCharsets.UTF_8).trim();
            } catch (IOException ignored) {
            }
        }
        if (old != null && !old.isEmpty() && !old.equals(cur)) {
            IoUtil.deleteDir(decompiledDir);
            IoUtil.deleteDir(flatDir);
        }
        writeEngineTag(cur);
    }
'''
new = '''    /**
     * 同一输入的缓存若来自其他引擎 / 引擎参数已变（v3.5.0），丢弃旧反编译产物，
     * 避免串引擎、也避免改了参数还在用旧产物（用户反馈"拉参数没反应"的根因）。
     */
    private void checkEngineCache() {
        File tag = new File(workDir, ENGINE_TAG);
        String cur = cacheTag();
        String old = null;
        if (tag.isFile()) {
            try {
                old = new String(java.nio.file.Files.readAllBytes(tag.toPath()),
                        StandardCharsets.UTF_8).trim();
            } catch (IOException ignored) {
            }
        }
        if (old != null && !old.isEmpty() && !old.equals(cur)) {
            IoUtil.deleteDir(decompiledDir);
            IoUtil.deleteDir(flatDir);
            fullDone = false;
        }
        writeEngineTag(cur);
    }

    /** 缓存标签 = 引擎名 + 参数指纹（v3.5.0） */
    private String cacheTag() {
        String name = engine == null ? "" : engine.name();
        return name + "|" + EngineOptions.fingerprint(Config.get());
    }
'''
rep(old, new)

# 2. useEngine 写标签也用 cacheTag
rep('        writeEngineTag(e == null ? "" : e.name());',
    '        engine = e;\n        writeEngineTag(cacheTag());')
# 上面 rep 会在 useEngine 里插入重复 engine=e？检查：useEngine 原先已有 engine=e 行，rep 只替换 writeEngineTag 那行。
# 修正：去掉刚插入的多余 engine=e
s = s.replace('        engine = e;\n        engine = e;\n        writeEngineTag(cacheTag());',
              '        engine = e;\n        writeEngineTag(cacheTag());', 1)

# 3. import EngineOptions（Config 同包无需 import，EngineOptions 也同包）
# 无需 import

# 4. ensureDecompiled 批量预取：把 collectGroup 换成批量（同包最多 prefetchSize 个）
old2 = '''            List<File> group = collectGroup(rel);
            if (group.isEmpty()) {
'''
new2 = '''            List<File> group = collectGroup(rel);
            // v3.5.0 批量预取：一次 JVM 起、同包多类产出，后续点同包类直接读缓存秒开
            Config cfg = Config.get();
            if (cfg.prefetchEnabled && cfg.prefetchSize > 0)
                group = expandPrefetch(group, rel, cfg.prefetchSize);
            if (group.isEmpty()) {
'''
rep(old2, new2)

# 5. 新增 expandPrefetch 方法：放在 collectGroup 之前
anchor = '''    private List<File> collectGroup(String outerRel) {
'''
method = '''    /**
     * v3.5.0 单类批量预取（wxr 2026-12-04）：点一个类时，把同包的一批 class 一起反编译。
     * JVM 冷启动 1~3 秒是"点开慢"的根源——一次起 JVM 反编译一批，后续同包类点开直接读缓存。
     * 上限 prefetchSize 个，且只取同包（不跨包），避免大包拖慢首次点击。
     */
    private List<File> expandPrefetch(List<File> group, String outerRel, int limit) {
        if (group == null || group.isEmpty()) return group;
        int slash = outerRel.lastIndexOf('/');
        String dirRel = slash < 0 ? "" : outerRel.substring(0, slash + 1);
        File dir = new File(unpackedDir, dirRel);
        File[] fs = dir.listFiles();
        if (fs == null) return group;
        java.util.LinkedHashSet<File> out = new java.util.LinkedHashSet<File>(group);
        // 先收内部类（已有），再按文件名顺序补同包其它类，保证主类稳定在首位
        for (File f : fs) {
            if (out.size() >= limit) break;
            String n = f.getName();
            if (f.isFile() && n.endsWith(".class") && n.indexOf('$') < 0) out.add(f);
        }
        return new ArrayList<File>(out);
    }

'''
rep(anchor, method + anchor)

io.open(p, "w", encoding="utf-8", newline="\n").write(s)
print("Project.java patched, len=", len(s))
