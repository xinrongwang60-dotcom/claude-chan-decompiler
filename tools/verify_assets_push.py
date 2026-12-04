# -*- coding: utf-8 -*-
# wxr 2026-12-04: 验证 assets 提交是否推上远端 main
import subprocess

REPO = r"D:\wxr-tools\decompiler-cn"
OUT = REPO + r"\build\_assets_push.txt"
lines = []
r = subprocess.run(["git", "-C", REPO, "log", "--oneline", "-2"], capture_output=True, timeout=30)
lines.append("local: " + r.stdout.decode("utf-8", "replace").strip().replace("\n", " | "))
ok = False
for i in range(5):
    r2 = subprocess.run(["git", "-C", REPO, "-c", "http.proxy=", "ls-remote", "origin", "refs/heads/main"],
                        capture_output=True, timeout=60)
    remote_sha = r2.stdout.decode().strip().split("\t")[0]
    local_sha = subprocess.run(["git", "-C", REPO, "rev-parse", "HEAD"],
                               capture_output=True, timeout=30).stdout.decode().strip()
    lines.append("try %d remote=%s local=%s" % (i + 1, remote_sha[:9], local_sha[:9]))
    if remote_sha == local_sha:
        ok = True
        break
    subprocess.run(["git", "-C", REPO, "-c", "http.proxy=", "-c", "https.proxy=", "push", "origin", "main"],
                   capture_output=True, timeout=300)
    lines.append("  pushed again")
lines.append("FINAL " + ("OK" if ok else "FAIL"))
open(OUT, "w", encoding="utf-8").write("\n".join(lines))
print("done")
