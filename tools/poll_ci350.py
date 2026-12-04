# -*- coding: utf-8 -*-
# wxr 2026-12-04: 轮询 v3.5.0 CI（build + installer 两个 job）直到全部完成，结果写文件
import io
import json
import subprocess
import time
import urllib.request

REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
OUT = r"D:\wxr-tools\decompiler-cn\build\_ci350.txt"
log = []


def out(s):
    log.append(s)
    print(s, flush=True)


def token():
    cred = subprocess.run(["git", "credential", "fill"],
                          input=b"protocol=https\nhost=github.com\n\n",
                          capture_output=True)
    for line in cred.stdout.decode("utf-8", "replace").splitlines():
        if line.startswith("password="):
            return line[9:]
    return ""


TOK = token()


def api(path):
    req = urllib.request.Request("https://api.github.com" + path,
                                 headers={"Authorization": "token " + TOK,
                                          "User-Agent": "wxr"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.loads(r.read().decode("utf-8"))


deadline = time.time() + 40 * 60
final_run_id = None
while time.time() < deadline:
    try:
        runs = api("/repos/%s/actions/runs?per_page=4" % REPO)
        states = []
        pending = 0
        latest = None
        for run in runs.get("workflow_runs", []):
            if run["head_branch"] in ("v3.5.0", "main") and run["name"] == "build-release":
                st, cc = run["status"], run["conclusion"]
                states.append("%s %s %s" % (st, cc or "-", run["head_sha"][:7]))
                if run["head_sha"][:7] == "96feebb":
                    latest = run
                    if st in ("in_progress", "queued", "pending", "waiting"):
                        pending += 1
        out(time.strftime("%H:%M:%S") + " " + " | ".join(states))
        if latest and pending == 0:
            final_run_id = latest["id"]
            out("FINAL status=%s conclusion=%s" % (latest["status"], latest["conclusion"]))
            break
    except Exception as e:
        out("poll err " + repr(e))
    time.sleep(45)

if final_run_id:
    try:
        jobs = api("/repos/%s/actions/runs/%d/jobs" % (REPO, final_run_id))
        for j in jobs.get("jobs", []):
            out("JOB %s %s %s" % (j["name"], j["status"], j["conclusion"]))
    except Exception as e:
        out("jobs err " + repr(e))

io.open(OUT, "w", encoding="utf-8").write("\n".join(log))
print("saved")
