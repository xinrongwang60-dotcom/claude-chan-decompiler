# -*- coding: utf-8 -*-
# wxr 2026-12-04: 轮询 v3.5.1 CI（build + installer 两个 job）直到完成，结果写文件。
# 网络策略：先直连 api.github.com，连续失败自动切 7897 本地代理（v3.5.1 会话实测代理可用、直连被重置）。
import io
import json
import subprocess
import time
import urllib.request

REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
OUT = r"D:\wxr-tools\decompiler-cn\build\_ci351.txt"
COMMIT = "d4614b4"
log = []
proxy_state = {"mode": "direct", "fails": 0}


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
    headers = {"Authorization": "token " + TOK, "User-Agent": "wxr"}
    url = "https://api.github.com" + path
    modes = ["direct"] if proxy_state["mode"] == "direct" else ["proxy"]
    if proxy_state["mode"] == "direct":
        modes.append("proxy")  # 直连失败自动试代理
    for m in modes:
        try:
            if m == "proxy":
                op = urllib.request.build_opener(urllib.request.ProxyHandler(
                    {"http": "http://127.0.0.1:7897", "https": "http://127.0.0.1:7897"}))
                with op.open(urllib.request.Request(url, headers=headers), timeout=30) as r:
                    data = json.loads(r.read().decode("utf-8"))
                proxy_state["mode"] = "proxy"
            else:
                req = urllib.request.Request(url, headers=headers)
                with urllib.request.urlopen(req, timeout=30) as r:
                    data = json.loads(r.read().decode("utf-8"))
            proxy_state["fails"] = 0
            return data
        except Exception as e:
            if m == "direct":
                proxy_state["fails"] += 1
                if proxy_state["fails"] >= 2:
                    proxy_state["mode"] = "proxy"
                    out("switch to proxy 7897 (direct fail x%d)" % proxy_state["fails"])
            else:
                raise
    raise RuntimeError("all net modes failed")


deadline = time.time() + 40 * 60
final_run_id = None
while time.time() < deadline:
    try:
        runs = api("/repos/%s/actions/runs?per_page=4" % REPO)
        states = []
        pending = 0
        latest = None
        for run in runs.get("workflow_runs", []):
            if run["head_branch"] in ("v3.5.1", "main") and run["name"] == "build-release":
                st, cc = run["status"], run["conclusion"]
                states.append("%s %s %s" % (st, cc or "-", run["head_sha"][:7]))
                if run["head_sha"][:7] == COMMIT:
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
