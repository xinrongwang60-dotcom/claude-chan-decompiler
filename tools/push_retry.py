# -*- coding: utf-8 -*-
# wxr 2026-12-04: git push 重试推送（网络抽风场景，循环 6 次）
import subprocess, time, sys

REPO = r"D:\wxr-tools\decompiler-cn"
OUT = REPO + r"\build\_push_result.txt"
lines = []
ok = False
for i in range(6):
    r = subprocess.run(["git", "-C", REPO, "push", "origin", "main", "v3.4.0"],
                       capture_output=True, timeout=300)
    out = (r.stdout + r.stderr).decode("utf-8", "replace")
    lines.append("try %d exit=%d\n%s" % (i + 1, r.returncode, out[-600:]))
    if r.returncode == 0:
        ok = True
        break
    time.sleep(5)

# 终验：远端是否有 tag
r2 = subprocess.run(["git", "-C", REPO, "ls-remote", "--tags", "origin", "v3.4.0"],
                    capture_output=True, timeout=120)
lines.append("remote tag check: %s" % r2.stdout.decode("utf-8", "replace").strip())
lines.append("FINAL " + ("OK" if ok and r2.stdout.strip() else "FAIL"))
open(OUT, "w", encoding="utf-8").write("\n".join(lines))
print("done")
