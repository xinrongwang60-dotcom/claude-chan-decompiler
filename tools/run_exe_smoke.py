# -*- coding: utf-8 -*-
# wxr 2026-12-04: exe 冒烟——启动 ClaudeChan.exe，按 javaw PID 快照判断新进程出现，然后只杀新增 PID
import subprocess, time, re

EXE = r"D:\wxr-tools\decompiler-cn\dist\ClaudeChan.exe"
OUT = r"D:\wxr-tools\decompiler-cn\build\_exe_smoke.txt"

def javaws():
    r = subprocess.run(["tasklist", "/FI", "IMAGENAME eq javaw.exe", "/FO", "CSV"],
                       capture_output=True)
    pids = set()
    for line in r.stdout.decode("gbk", "replace").splitlines():
        m = re.match(r'"javaw\.exe","(\d+)"', line.strip())
        if m:
            pids.add(int(m.group(1)))
    return pids

before = javaws()
p = subprocess.Popen([EXE], cwd=r"D:\wxr-tools\decompiler-cn\dist")
time.sleep(14)
after = javaws()
new = after - before
lines = ["before=%s" % sorted(before), "after=%s" % sorted(after),
         "new=%s" % sorted(new)]
ok = len(new) > 0
lines.append("RESULT " + ("OK new javaw launched" if ok else "FAIL no new javaw"))
# 清理：只杀新增 PID
for pid in new:
    subprocess.run(["taskkill", "/PID", str(pid), "/F"], capture_output=True)
    lines.append("killed %d" % pid)
p.terminate()
open(OUT, "w", encoding="utf-8").write("\n".join(lines))
print("done")
