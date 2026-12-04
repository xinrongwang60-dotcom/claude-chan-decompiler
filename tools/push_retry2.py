# -*- coding: utf-8 -*-
# wxr 2026-12-04: git push 绕过代理直连重试（HTTP_PROXY 指向失效端口的老问题）
import subprocess, time

REPO = r"D:\wxr-tools\decompiler-cn"
OUT = REPO + r"\build\_push_result2.txt"
lines = []
ok = False
for i in range(6):
    r = subprocess.run(["git", "-C", REPO, "-c", "http.proxy=", "-c", "https.proxy=",
                        "push", "origin", "main", "v3.4.0"],
                       capture_output=True, timeout=300)
    out = (r.stdout + r.stderr).decode("utf-8", "replace")
    lines.append("try %d exit=%d\n%s" % (i + 1, r.returncode, out[-600:]))
    if r.returncode == 0:
        ok = True
        break
    time.sleep(6)

r2 = subprocess.run(["git", "-C", REPO, "-c", "http.proxy=", "ls-remote", "--tags", "origin", "v3.4.0"],
                    capture_output=True, timeout=120)
lines.append("remote tag check: %s" % r2.stdout.decode("utf-8", "replace").strip())
lines.append("FINAL " + ("OK" if ok and r2.stdout.strip() else "FAIL"))
open(OUT, "w", encoding="utf-8").write("\n".join(lines))
print("done")
