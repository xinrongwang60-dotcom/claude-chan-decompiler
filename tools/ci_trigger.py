# -*- coding: utf-8 -*-
"""
tools/ci_trigger.py —— v3.8.0 wxr：触发 GitHub Actions 并轮询结果

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

用法：
    python tools/ci_trigger.py            # 触发 release.yml 并等结果
    python tools/ci_trigger.py --wait 300
"""
import json
import os
import ssl
import sys
import time
import urllib.request

REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
API = "https://api.github.com"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "_ci_trigger.txt")

lines = []


def log(s):
    lines.append(s)
    print(s)


def token():
    p = os.path.join(ROOT, "_gh_token.txt")
    with open(p, "r", encoding="utf-8") as f:
        return f.read().strip()


def api(method, path, body=None):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(API + path, data=data, method=method, headers={
        "Authorization": "Bearer " + token(),
        "Accept": "application/vnd.github+json",
        "User-Agent": "cc-ci-trigger",
        "Content-Type": "application/json",
    })
    opener = urllib.request.build_opener(
        urllib.request.ProxyHandler({}),
        urllib.request.HTTPSHandler(context=ssl.create_default_context()))
    with opener.open(req, timeout=120) as r:
        raw = r.read()
    return json.loads(raw.decode("utf-8")) if raw else {}


def main():
    wait_s = 300
    for i, a in enumerate(sys.argv):
        if a == "--wait" and i + 1 < len(sys.argv):
            wait_s = int(sys.argv[i + 1])

    # 1) 找到 main 分支最近一次 workflow run（推 tag 才会自动跑，这里用 dispatch）
    log("=== 触发 release.yml (workflow_dispatch) ===")
    try:
        api("POST", "/repos/%s/actions/workflows/release.yml/dispatches" % REPO,
            {"ref": "main"})
        log("dispatch 已发送")
    except Exception as e:  # noqa: BLE001
        log("dispatch 失败: %r" % (e,))

    # 2) 找最新 run
    time.sleep(6)
    runs = api("GET", "/repos/%s/actions/workflows/release.yml/runs?per_page=3" % REPO)
    rr = runs.get("workflow_runs", [])
    if not rr:
        log("没有找到 run")
        _dump()
        return 1
    run = rr[0]
    log("run %s  status=%s conclusion=%s head=%s" % (
        run["id"], run["status"], run["conclusion"], (run.get("head_sha") or "")[:8]))
    run_id = run["id"]

    # 3) 轮询
    deadline = time.time() + wait_s
    final = None
    while time.time() < deadline:
        time.sleep(12)
        r = api("GET", "/repos/%s/actions/runs/%s" % (REPO, run_id))
        log("  status=%s conclusion=%s" % (r["status"], r["conclusion"]))
        if r["status"] == "completed":
            final = r
            break

    # 4) 结果
    jobs = api("GET", "/repos/%s/actions/runs/%s/jobs?per_page=50" % (REPO, run_id))
    log("")
    log("=== job 明细 ===")
    ok_all = True
    for j in jobs.get("jobs", []):
        log("job %-18s status=%-9s conclusion=%s" % (j["name"], j["status"], j["conclusion"]))
        if j["conclusion"] != "success":
            ok_all = False
        for st in j.get("steps", []) or []:
            mark = "X" if st.get("conclusion") == "failure" else ("-" if st.get("conclusion") == "skipped" else "o")
            log("   [%s] %s" % (mark, st.get("name")))
    log("")
    log("run %s => %s" % (run_id, "ALL GREEN" if ok_all else "HAS FAILURE"))
    _dump()
    return 0 if ok_all else 1


def _dump():
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception:  # noqa: BLE001
        import traceback
        log("FATAL")
        log(traceback.format_exc())
        _dump()
        sys.exit(2)
