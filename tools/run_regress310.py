# -*- coding: utf-8 -*-
"""v3.1.0 全量回归：编译 _test 并跑核心测试套件，结果写 UTF-8 报告"""
import io, os, subprocess, glob

BASE = r"D:\wxr-tools\decompiler-cn"
JDK = r"D:\jdk8\jdk8u512-b09\bin"
JAR = os.path.join(BASE, "dist", "ClaudeChan.jar")
TDIR = os.path.join(BASE, "build", "_test")

os.makedirs(TDIR, exist_ok=True)
# 清旧 class
for c in glob.glob(TDIR + "/*.class"):
    os.remove(c)

tests = ["CfgCheck.java", "EditorSelfTest.java", "FormatDetectTest.java",
         "HistoryStoreTest.java", "I18nTest.java", "ReplaceTest.java", "UserDataTest.java",
         "FatJarFlowTest.java"]
args = [t for t in tests if os.path.exists(os.path.join(BASE, "_test", t))]
r = subprocess.run([JDK + r"\javac.exe", "-encoding", "UTF-8", "-nowarn",
                    "-cp", JAR, "-d", TDIR] + [os.path.join(BASE, "_test", t) for t in args],
                   capture_output=True)
out = (r.stdout + r.stderr).decode("gbk", "replace")
if r.returncode != 0:
    print("TEST COMPILE FAIL:\n" + out[:2000])
    raise SystemExit(1)
print("test compile ok:", len(args))

CP = JAR + ";" + TDIR
runs = [
    ("HistoryStoreTest", ["-cp", CP, "HistoryStoreTest"], 120),
    ("FormatDetectTest", ["-cp", CP, "cn.wxr.decompiler.core.FormatDetectTest"], 120),
    ("I18nTest", ["-cp", CP, "cn.wxr.decompiler.core.I18nTest"], 120),
    ("EditorSelfTest", ["-cp", CP, "cn.wxr.decompiler.ui.EditorSelfTest"], 180),
    ("ReplaceTest", ["-cp", CP, "ReplaceTest"], 120),
    ("UserDataTest", ["-cp", CP, "UserDataTest"], 120),
    ("CfgCheck", ["-cp", CP, "CfgCheck"], 120),
]
report = []
for name, cmd, tmo in runs:
    try:
        r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8"] + cmd,
                           capture_output=True, timeout=tmo)
        o = (r.stdout + r.stderr).decode("utf-8", "replace")
        tail = o.strip().splitlines()[-1] if o.strip() else "(no output)"
        if "RESULT" in o:
            line = [l for l in o.splitlines() if "RESULT" in l][-1]
            tail = line.strip()
        report.append("%-22s exit=%d  %s" % (name, r.returncode, tail))
    except subprocess.TimeoutExpired as e:
        out = (e.stdout or b"").decode("utf-8", "replace")
        report.append("%-22s TIMEOUT(%ds)  %s" % (name, tmo, out[-200:] if out else "(no partial output)"))

# FatJarFlowTest（需要样本 jar 参数，沿用 v2.9.x 的验收样本）
sample = None
for cand in [r"D:\wxr-tools\decompiler-cn\_test\obf-sample.jar",
             r"D:\lims-sampling-provider.jar",
             r"D:\wxr-tools\decompiler-cn\_test\lims-sampling-provider.jar"]:
    if os.path.exists(cand):
        sample = cand
        break
if sample:
    try:
        r = subprocess.run([JDK + r"\java.exe", "-Dfile.encoding=UTF-8", "-cp", CP,
                            "cn.wxr.decompiler.core.FatJarFlowTest", sample],
                           capture_output=True, timeout=180)
        o = (r.stdout + r.stderr).decode("utf-8", "replace")
        line = [l for l in o.splitlines() if "open_ms" in l or "RESULT" in l]
        report.append("%-22s exit=%d  %s" % ("FatJarFlowTest", r.returncode,
                                             (line[-1].strip() if line else (o.strip().splitlines() or ["(no output)"])[-1])))
    except Exception as e:
        report.append("FatJarFlowTest TIMEOUT/ERR " + str(e))
else:
    report.append("FatJarFlowTest SKIP（无样本）")

io.open(os.path.join(BASE, "build", "regress310.txt"), "w", encoding="utf-8").write("\n".join(report))
print("\n".join(report))
