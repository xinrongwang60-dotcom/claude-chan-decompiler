# -*- coding: utf-8 -*-
"""wxr 2026-12-04 v3.5.0：三个引擎参数化（用 EngineOptions 替换硬编码）"""
import io

# ---------- FernflowerEngine ----------
p = r"D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\engine\FernflowerEngine.java"
s = io.open(p, encoding="utf-8").read()
s = s.replace("import cn.wxr.decompiler.core.Config;",
              "import cn.wxr.decompiler.core.Config;\nimport cn.wxr.decompiler.core.EngineOptions;", 1)
old = '''        cmd.add("org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler");
        cmd.add("-dgs=1");
'''
new = '''        cmd.add("org.jetbrains.java.decompiler.main.decompiler.ConsoleDecompiler");
        // v3.5.0：参数从配置读取（default 预设仍是 -dgs=1，与旧版一致）
        cmd.addAll(EngineOptions.fernflower(c));
'''
assert old in s, "ff cmd not found"
s = s.replace(old, new, 1)
io.open(p, "w", encoding="utf-8", newline="\n").write(s)
print("FernflowerEngine patched")

# ---------- CfrEngine ----------
p = r"D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\engine\CfrEngine.java"
s = io.open(p, encoding="utf-8").read()
s = s.replace("import cn.wxr.decompiler.core.Config;",
              "import cn.wxr.decompiler.core.Config;\nimport cn.wxr.decompiler.core.EngineOptions;", 1)
old = '''        final List<String> prefix = Arrays.asList(
                c.engineJava.getAbsolutePath(),
                "-Dfile.encoding=UTF-8",
                "-cp", c.cfrJar.getAbsolutePath(),
                "org.benf.cfr.reader.Main",
                "--outputdir", outDir.getAbsolutePath());
'''
new = '''        final List<String> prefix = new ArrayList<String>(Arrays.asList(
                c.engineJava.getAbsolutePath(),
                "-Dfile.encoding=UTF-8",
                "-cp", c.cfrJar.getAbsolutePath(),
                "org.benf.cfr.reader.Main",
                "--outputdir", outDir.getAbsolutePath()));
        // v3.5.0：CFR 附加参数（默认空串；可填 --comments false 等）
        prefix.addAll(EngineOptions.cfr(c));
'''
assert old in s, "cfr cmd not found"
s = s.replace(old, new, 1)
io.open(p, "w", encoding="utf-8", newline="\n").write(s)
print("CfrEngine patched")

# ---------- JadxEngine ----------
p = r"D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\engine\JadxEngine.java"
s = io.open(p, encoding="utf-8").read()
s = s.replace("import cn.wxr.decompiler.core.Config;",
              "import cn.wxr.decompiler.core.Config;\nimport cn.wxr.decompiler.core.EngineOptions;", 1)
old = '            cmd.add(String.valueOf(Math.max(4, Math.min(Runtime.getRuntime().availableProcessors(), 16))));'
new = '            cmd.add(String.valueOf(EngineOptions.jadxThreads(c))); // v3.5.0 线程数可调'
assert old in s, "jadx threads not found"
s = s.replace(old, new, 1)
io.open(p, "w", encoding="utf-8", newline="\n").write(s)
print("JadxEngine patched")

# ---------- BatchParallel 可调线程数 ----------
p = r"D:\wxr-tools\decompiler-cn\src\cn\wxr\decompiler\engine\BatchParallel.java"
s = io.open(p, encoding="utf-8").read()
old = '        int workers = Math.max(2, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));'
new = '        int workers = cn.wxr.decompiler.core.EngineOptions.threads(cn.wxr.decompiler.core.Config.get()); // v3.5.0 可调'
assert old in s, "batch workers not found"
s = s.replace(old, new, 1)
io.open(p, "w", encoding="utf-8", newline="\n").write(s)
print("BatchParallel patched")
