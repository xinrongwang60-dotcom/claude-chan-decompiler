# -*- coding: utf-8 -*-
# wxr 2026-12-04: v3.4.1 推送（main + tag），网络抽风时重试并绕代理直连
import subprocess, time

CWD = r"D:\wxr-tools\decompiler-cn"
LOG = CWD + r"\build\_push_341.txt"

def run(args):
    return subprocess.run(args, capture_output=True, cwd=CWD)

attempts = []
for i in range(6):
    use_direct = i >= 3  # 前 3 次走默认配置，后 3 次绕代理直连
    args = ["git"]
    if use_direct:
        args += ["-c", "http.proxy="]
    args += ["push", "origin", "main", "v3.4.1"]
    r = run(args)
    out = (r.stdout + r.stderr).decode("utf-8", "replace")
    attempts.append("=== attempt %d (direct=%s) exit=%d ===\n%s" % (i + 1, use_direct, r.returncode, out[:1500]))
    if r.returncode == 0:
        break
    time.sleep(3)

ok = r.returncode == 0
text = ("PUSH OK" if ok else "PUSH FAILED") + "\n" + "\n".join(attempts)
open(LOG, "w", encoding="utf-8").write(text)
print("done", r.returncode)
