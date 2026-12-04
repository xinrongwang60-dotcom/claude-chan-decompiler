# -*- coding: utf-8 -*-
"""
tools/ci_check.py —— v3.8.0 wxr：查看 GitHub Actions 最近运行的 job 状态与失败步骤

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

说明：
    仓库为公开仓库，Actions 运行记录可用匿名 API 查询（60 次/小时配额），
    免去 Git Credential Manager 子进程依赖（沙箱内 GCM 会被拦）。
    所有结果写入绝对路径文件，避免宿主吞 stdout。

用法：
    python tools/ci_check.py
    python tools/ci_check.py --logs <run_id> <job_id>
"""
import io
import json
import os
import ssl
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile

REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
API_HOST = "api.github.com"
PROXY = "http://127.0.0.1:7897"
ROOT = r"D:\wxr-tools\decompiler-cn"
OUT = os.path.join(ROOT, "_ci_out.txt")
TOKEN_FILE = os.path.join(ROOT, "_gh_token.txt")


def read_token():
    """token 优先读 _gh_token.txt（由 GCM 导出），其次读环境变量。"""
    if os.path.isfile(TOKEN_FILE):
        with open(TOKEN_FILE, "r", encoding="utf-8") as f:
            t = f.read().strip()
            if t:
                return t
    return os.environ.get("GITHUB_TOKEN", "").strip()

_lines = []


def say(s):
    _lines.append(s)


def dump():
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("\n".join(_lines))


class _NoAuthRedirect(urllib.request.HTTPRedirectHandler):
    """跨主机重定向时去掉 Authorization 头。

    GitHub 的 job 日志端点会 302 到 Azure blob 的签名 URL，
    urllib 默认把原请求头（含 GitHub Bearer token）一起带过去，
    blob 会因为多了一个无效 Authorization 头而返回 401。
    """

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        new = super().redirect_request(req, fp, code, msg, headers, newurl)
        if new is not None:
            old_host = urllib.parse.urlparse(req.full_url).netloc
            new_host = urllib.parse.urlparse(newurl).netloc
            if old_host != new_host:
                new.remove_header("Authorization")
        return new


def api_get(path, raw=False):
    """请求 api.github.com：优先直连，失败回退本地 Clash 代理。"""
    url = "https://" + API_HOST + path
    token = read_token()
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "cc-ci-check",
    }
    if token:
        headers["Authorization"] = "Bearer " + token
    ctx = ssl.create_default_context()
    last = None
    for proxy in (None, PROXY):
        try:
            if proxy:
                opener = urllib.request.build_opener(
                    urllib.request.ProxyHandler({"http": proxy, "https": proxy}),
                    urllib.request.HTTPSHandler(context=ctx),
                    _NoAuthRedirect())
            else:
                opener = urllib.request.build_opener(
                    urllib.request.ProxyHandler({}),
                    urllib.request.HTTPSHandler(context=ctx),
                    _NoAuthRedirect())
            with opener.open(urllib.request.Request(url, headers=headers), timeout=120) as r:
                data = r.read()
            return data if raw else json.loads(data.decode("utf-8"))
        except Exception as e:  # noqa: BLE001
            last = e
            say("  [retry] %s via %s failed: %s" % (path, proxy or "direct", e))
    raise last


def main():
    if len(sys.argv) >= 4 and sys.argv[1] == "--logs":
        run_id, job_id = sys.argv[2], sys.argv[3]
        # 注意：单个 job 日志端点是 /actions/jobs/{job_id}/logs（不带 run_id 前缀）
        data = api_get("/repos/%s/actions/jobs/%s/logs" % (REPO, job_id), raw=True)
        zpath = os.path.join(ROOT, "ci_log_%s_%s.zip" % (run_id, job_id))
        with open(zpath, "wb") as f:
            f.write(data)
        say("SAVED %s %d bytes" % (zpath, len(data)))
        # 单 job 日志端点返回的是纯文本（run 级日志端点才返回 zip）
        tail = os.path.join(ROOT, "ci_log_%s_%s.txt" % (run_id, job_id))
        try:
            text = data.decode("utf-8", "replace")
        except Exception as e:  # noqa: BLE001
            say("decode fail: %r" % (e,))
            text = ""
        if text.lstrip().startswith("PK"):
            try:
                zf = zipfile.ZipFile(io.BytesIO(data))
                text = "\n".join(zf.read(n).decode("utf-8", "replace") for n in zf.namelist())
            except Exception as e:  # noqa: BLE001
                say("zip read fail: %r" % (e,))
        with open(tail, "w", encoding="utf-8") as f:
            f.write(text)
        say("TEXT %s (%d chars)" % (tail, len(text)))
        return 0

    try:
        runs = api_get("/repos/%s/actions/workflows/release.yml/runs?per_page=6" % REPO)
    except Exception as e:  # noqa: BLE001
        say("RUNS_FAIL %r" % (e,))
        return 1
    say("=== recent release.yml runs ===")
    for r in runs.get("workflow_runs", []):
        say("run %s  ref=%s  status=%s conclusion=%s  head=%s  created=%s" % (
            r["id"], r.get("head_branch"), r["status"], r["conclusion"],
            (r.get("head_sha") or "")[:8], r.get("created_at")))
        try:
            jobs = api_get("/repos/%s/actions/runs/%s/jobs?per_page=50" % (REPO, r["id"]))
        except Exception as e:  # noqa: BLE001
            say("   JOBS_FAIL %r" % (e,))
            continue
        for j in jobs.get("jobs", []):
            say("   job %-18s id=%s status=%-9s conclusion=%s" % (
                j["name"], j["id"], j["status"], j["conclusion"]))
            for st in j.get("steps", []) or []:
                mark = "X" if st.get("conclusion") == "failure" else ("-" if st.get("conclusion") == "skipped" else "o")
                say("      [%s] %s" % (mark, st.get("name")))
    return 0


if __name__ == "__main__":
    try:
        rc = main()
    except Exception:  # noqa: BLE001
        import traceback
        say("FATAL")
        say(traceback.format_exc())
        rc = 2
    dump()
    sys.exit(rc)
