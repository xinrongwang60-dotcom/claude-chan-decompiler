# -*- coding: utf-8 -*-
# wxr 2026-12-04: 轮询 v3.4.1 CI 与 Release 产出，结果写文件
import json, subprocess, time

REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
OUT = r"D:\wxr-tools\decompiler-cn\build\_ci341.txt"

def api(url):
    r = subprocess.run(["curl.exe", "-s", "-H", "Accept: application/vnd.github+json", url],
                       capture_output=True)
    return json.loads(r.stdout.decode("utf-8", "replace"))

lines = []
final = None
for i in range(60):  # 最多 30 分钟
    time.sleep(30)
    runs = api("https://api.github.com/repos/%s/actions/runs?per_page=5" % REPO)
    run = None
    for it in runs.get("workflow_runs", []):
        if it.get("head_branch") == "v3.4.1":
            run = it
            break
    if run is None:
        lines.append("t+%ds: no run for v3.4.1 yet" % (i * 30))
        continue
    lines.append("t+%ds: %s status=%s conclusion=%s" % (i * 30, run["name"], run["status"], run["conclusion"]))
    if run["status"] == "completed":
        final = run["conclusion"]
        break

if final:
    rel = api("https://api.github.com/repos/%s/releases/tags/v3.4.1" % REPO)
    if rel and rel.get("assets"):
        for a in rel["assets"]:
            lines.append("ASSET: %s (%.2f MB)" % (a["name"], a["size"] / 1048576.0))
        lines.append("RELEASE: %s" % rel.get("name", ""))
    else:
        lines.append("RELEASE: not found or no assets yet")

open(OUT, "w", encoding="utf-8").write("\n".join(lines) + ("\nFINAL=" + str(final) if final else "\nTIMEOUT"))
print("done")
