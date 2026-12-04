# -*- coding: utf-8 -*-
# wxr 2026-12-04: 轮询 GitHub Actions v3.4.0 构建状态与 Release 产物
import subprocess, time, json

REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
OUT = r"D:\wxr-tools\decompiler-cn\build\_ci_status.txt"
lines = []
final = "TIMEOUT"

for i in range(40):  # 最多 40 * 30s = 20 分钟
    r = subprocess.run(["curl", "-s", "-m", "25",
                        "https://api.github.com/repos/%s/actions/runs?per_page=3" % REPO],
                       capture_output=True, timeout=60)
    try:
        data = json.loads(r.stdout.decode("utf-8", "replace"))
        runs = data.get("workflow_runs", [])
        tag_run = None
        for w in runs:
            if w.get("head_branch") == "v3.4.0":
                tag_run = w
                break
        if tag_run:
            st = tag_run.get("status"), tag_run.get("conclusion")
            lines.append("poll %d: run %s status=%s conclusion=%s" % (i + 1, tag_run.get("id"), st[0], st[1]))
            if st[0] == "completed":
                final = "COMPLETED conclusion=" + str(st[1])
                break
        else:
            lines.append("poll %d: no v3.4.0 run yet" % (i + 1))
    except Exception as e:
        lines.append("poll %d: parse err %r" % (i + 1, e))
    time.sleep(30)

# Release 产物
r = subprocess.run(["curl", "-s", "-m", "25",
                    "https://api.github.com/repos/%s/releases/tags/v3.4.0" % REPO],
                   capture_output=True, timeout=60)
try:
    rel = json.loads(r.stdout.decode("utf-8", "replace"))
    lines.append("release: name=%s" % rel.get("name"))
    for a in rel.get("assets", []):
        lines.append("asset: %s (%.2f MB)" % (a.get("name"), a.get("size", 0) / 1048576.0))
except Exception as e:
    lines.append("release parse err %r" % e)

lines.append("FINAL " + final)
open(OUT, "w", encoding="utf-8").write("\n".join(lines))
print("done", final)
