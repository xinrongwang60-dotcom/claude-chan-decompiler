# -*- coding: utf-8 -*-
"""
tools/push_via_api.py —— v3.8.0 wxr：用 GitHub REST API 推送 commit（绕过 git 协议被重置）

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

背景：
    本机直连 github.com 的 git 端点（info/refs?service=git-upload-pack）会被重置，
    但 api.github.com / raw.githubusercontent.com / codeload.github.com 都通。
    于是走 GitHub Git Data API 上传：blob -> tree -> commit -> update ref。

性能要点（本版优化）：
    1) 本地直接算 git blob sha（sha1("blob <len>\\0" + content)），
       命中远端已有对象的文件直接复用 sha，完全不用上传。
    2) HTTP 使用 keep-alive 长连接（http.client），避免每个 blob 一次 TLS 握手。
    3) 多线程并发上传（每个线程一条独立连接），配合指数退避重试。

用法：
    python tools/push_via_api.py                 # 推送 main + 打 tag
    python tools/push_via_api.py --no-tag        # 只推 main
    python tools/push_via_api.py --tag-only      # 只打 tag

凭据：
    从 Windows 凭据管理器读 git:https://github.com（Git Credential Manager 加密存储）。
    用 GCM 非交互模式导出：git-credential-manager.exe get
"""
import base64
import hashlib
import http.client
import json
import os
import socket
import ssl
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request

REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
API_HOST = "api.github.com"
API = "https://" + API_HOST
GCM = r"C:\Users\Administrator\.workbuddy\binaries\PortableGit\versions\1.2.0\mingw64\bin\git-credential-manager.exe"

WORKERS = 6


def get_token():
    """取 GitHub token。

    优先读本地缓存文件 _gh_token.txt（由 git-credential-manager 导出），
    沙箱里 GCM 子进程有时会被拦，这时缓存文件更可靠；
    没有缓存再回退到 GCM。token 只在内存里用，不写进提交。
    """
    cache = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                         "_gh_token.txt")
    if os.path.isfile(cache):
        with open(cache, "r", encoding="utf-8") as f:
            t = f.read().strip()
        if t:
            return t
    env = dict(os.environ)
    env["GCM_INTERACTIVE"] = "never"
    env["GCM_GUI_PROMPT"] = "0"
    p = subprocess.run([GCM, "get"], input=b"protocol=https\nhost=github.com\n\n",
                       capture_output=True, env=env, timeout=90)
    for line in p.stdout.decode("utf-8", "replace").splitlines():
        if line.startswith("password="):
            return line[9:].strip()
    raise SystemExit("!! 取不到 GitHub token，请先在 Git 里登录一次")


class Api:
    """带 keep-alive 长连接的 GitHub API 客户端（线程安全需每线程各持一份）。"""

    def __init__(self, token):
        self.token = token
        self._local = threading.local()

    def _conn(self):
        c = getattr(self._local, "conn", None)
        if c is None:
            ctx = ssl.create_default_context()
            c = http.client.HTTPSConnection(API_HOST, 443, timeout=120, context=ctx)
            self._local.conn = c
        return c

    def _reset(self):
        c = getattr(self._local, "conn", None)
        if c is not None:
            try:
                c.close()
            except Exception:
                pass
        self._local.conn = None

    def raw(self, method, path, data=None, retries=5):
        body = json.dumps(data).encode("utf-8") if data is not None else None
        headers = {
            "Authorization": "Bearer " + self.token,
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "wxr-claudechan",
        }
        if body is not None:
            headers["Content-Type"] = "application/json"
            headers["Content-Length"] = str(len(body))
        last = None
        for attempt in range(retries):
            try:
                c = self._conn()
                c.request(method, path, body=body, headers=headers)
                r = c.getresponse()
                raw = r.read()
                if r.status >= 500 or r.status == 429:
                    last = "HTTP %d %s" % (r.status, raw[:300])
                    self._reset()
                    time.sleep(1.5 * (attempt + 1))
                    continue
                txt = raw.decode("utf-8", "replace")
                if r.status >= 400:
                    raise SystemExit("API %s %s 失败：%d %s" % (method, path, r.status, txt[:500]))
                return json.loads(txt) if txt.strip() else None
            except SystemExit:
                raise
            except (socket.timeout, http.client.HTTPException, OSError) as e:
                last = repr(e)
                self._reset()
                time.sleep(1.2 * (attempt + 1))
        raise SystemExit("API %s %s 重试 %d 次仍失败：%s" % (method, path, retries, last))

    def get(self, path):
        return self.raw("GET", path)

    def post(self, path, data):
        return self.raw("POST", path, data)

    def patch(self, path, data):
        return self.raw("PATCH", path, data)


def git(*args, cwd=None):
    r = subprocess.run(["git"] + list(args), cwd=cwd, capture_output=True, timeout=600)
    return r.returncode, (r.stdout or b"").decode("utf-8", "replace"), (r.stderr or b"").decode("utf-8", "replace")


def blob_sha(data: bytes) -> str:
    """计算 git blob 的 sha1（与 git hash-object 完全一致）。"""
    h = hashlib.sha1()
    h.update(b"blob %d\0" % len(data))
    h.update(data)
    return h.hexdigest()


def remote_blob_shas(api):
    """取远端整棵树的全部 blob sha，用于命中已有对象直接复用。"""
    shas = set()
    stack = [("", "main")]
    seen = set()
    while stack:
        prefix, ref = stack.pop()
        t = api.get("/repos/%s/git/trees/%s?recursive=1" % (REPO, ref))
        for e in (t.get("tree") or []):
            if e.get("type") == "blob":
                shas.add(e["sha"])
        if t.get("truncated"):
            # 树过大时分片拉取
            for e in (t.get("tree") or []):
                if e.get("type") == "tree" and e["sha"] not in seen:
                    seen.add(e["sha"])
                    stack.append((e["path"], e["sha"]))
    return shas


def upload_blobs(files, api, existing):
    """并发上传 blob。existing 为远端已有 sha 集合，命中则直接复用不传输。"""
    result = {}
    lock = threading.Lock()
    todo = []
    reused = 0
    for local, remote in files:
        with open(local, "rb") as fh:
            data = fh.read()
        sha = blob_sha(data)
        if sha in existing:
            result[remote] = sha
            reused += 1
        else:
            todo.append((local, remote, data, sha))
    print("  复用远端已有对象 %d 个，需上传 %d 个" % (reused, len(todo)))

    done = [0]
    total = len(todo)

    def worker(items):
        for local, remote, data, _sha in items:
            payload = {"content": base64.b64encode(data).decode("ascii"), "encoding": "base64"}
            info = api.post("/repos/%s/git/blobs" % REPO, payload)
            with lock:
                result[remote] = info["sha"]
                done[0] += 1
                if done[0] % 10 == 0 or done[0] == total:
                    print("    上传进度 %d/%d" % (done[0], total), flush=True)

    chunk = max(1, (total + WORKERS - 1) // WORKERS)
    threads = []
    for i in range(0, total, chunk):
        t = threading.Thread(target=worker, args=(todo[i:i + chunk],), daemon=True)
        t.start()
        threads.append(t)
    for t in threads:
        t.join()
    print("  上传完成，共 %d 个条目" % len(result))
    return result


def fetch_remote_tree_map(api, remote_sha):
    """取远端 commit 的完整文件清单：{路径: blob_sha}。只拉树结构，不下载 blob 内容。

    比"把远端内容重建成本地对象"快一个数量级：一次 tree 请求即可。
    """
    result = {}
    stack = [("", remote_sha)]
    while stack:
        prefix, sha = stack.pop()
        t = api.get("/repos/%s/git/trees/%s?recursive=1" % (REPO, sha))
        for e in (t.get("tree") or []):
            if e.get("type") == "blob":
                result[(prefix + e["path"]).lstrip("/")] = e["sha"]
            elif e.get("type") == "tree" and t.get("truncated"):
                stack.append((prefix + e["path"] + "/", e["sha"]))
    return result


def local_index_map(repo_dir):
    """取本地 index 的文件清单：{路径: blob_sha}（用 git ls-files -s，不落盘内容）。"""
    code, out, err = git("ls-files", "-s", "-z", cwd=repo_dir)
    if code != 0:
        raise SystemExit("git ls-files 失败：" + err[:300])
    result = {}
    for rec in out.split("\0"):
        if not rec:
            continue
        # 格式：<mode> <sha> <stage>\t<path>
        head, _, path = rec.partition("\t")
        parts = head.split()
        if len(parts) >= 2:
            result[path] = parts[1]
    return result


def main():
    repo_dir = r"D:\wxr-tools\decompiler-cn"
    want_tag = "--no-tag" not in sys.argv
    tag_only = "--tag-only" in sys.argv
    tag_name = "v3.8.0"

    token = get_token()
    api = Api(token)
    me = api.get("/user")
    print("认证身份：%s" % me["login"])

    ref = api.get("/repos/%s/git/ref/heads/main" % REPO)
    remote_sha = ref["object"]["sha"]
    print("远端 main：%s" % remote_sha[:8])

    if not tag_only:
        # 0) 差异计算不依赖 git diff：
        #    远端 commit 可能是用 API 建的（本地对象库里没有它），
        #    而 github.com 的 git 端点在本机不通，没法 fetch。
        #    改成直接用 API 取远端树的文件清单（只拉结构不拉内容），与本地 index 比 sha。
        remote_map = fetch_remote_tree_map(api, remote_sha)
        local_map = local_index_map(repo_dir)
        print("远端文件 %d 个，本地 index %d 个" % (len(remote_map), len(local_map)))

        # 本地有、远端没有 或 内容不同 → 需要上传
        files = sorted(p for p, s in local_map.items()
                       if remote_map.get(p) != s)
        # 远端有、本地没有 → 需要删除
        deleted = sorted(set(remote_map) - set(local_map))
        # 未被 git 跟踪的新文件（ls-files --others）
        code2, out2, err2 = git("ls-files", "--others", "--exclude-standard", "-z", cwd=repo_dir)
        untracked = [x for x in out2.split("\0") if x]
        for u in untracked:
            if u not in files:
                files.append(u)
        files = sorted(set(files))
        print("待上传文件：%d（删除 %d，未跟踪 %d）" % (len(files), len(deleted), len(untracked)))

        if files:
            existing = remote_blob_shas(api)
            print("远端已有 blob 对象：%d" % len(existing))
            blobs = upload_blobs([(os.path.join(repo_dir, f.replace("/", os.sep)), f) for f in files],
                                 api, existing)

            # 2) 建 tree（base_tree = 远端 tree）
            base_tree = api.get("/repos/%s/git/commits/%s" % (REPO, remote_sha))["tree"]["sha"]
            entries = [{"path": p, "mode": "100644", "type": "blob", "sha": s} for p, s in blobs.items()]
            entries += [{"path": p, "mode": "100644", "type": "blob", "sha": None} for p in deleted]
            new_tree = api.post("/repos/%s/git/trees" % REPO, {"base_tree": base_tree, "tree": entries})
            print("新 tree：%s" % new_tree["sha"][:8])

            # 3) 建 commit
            code4, msg, _ = git("log", "-1", "--format=%B", "HEAD", cwd=repo_dir)
            commit = api.post("/repos/%s/git/commits" % REPO, {
                "message": msg.strip(),
                "tree": new_tree["sha"],
                "parents": [remote_sha],
            })
            print("新 commit：%s" % commit["sha"][:8])

            # 4) 更新 ref
            api.patch("/repos/%s/git/refs/heads/main" % REPO,
                      {"sha": commit["sha"], "force": False})
            print("main 已更新 -> %s" % commit["sha"][:8])

    if want_tag:
        code, out, err = git("rev-list", "-n", "1", tag_name, cwd=repo_dir)
        tag_sha = out.strip()
        print("tag %s -> %s" % (tag_name, tag_sha[:8]))
        try:
            api.post("/repos/%s/git/refs" % REPO, {"ref": "refs/tags/" + tag_name, "sha": tag_sha})
            print("tag %s 已创建" % tag_name)
        except SystemExit as e:
            if "422" in str(e):
                print("tag %s 已存在" % tag_name)
            else:
                raise

    print("完成")


if __name__ == "__main__":
    main()
