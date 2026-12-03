# -*- coding: utf-8 -*-
# wxr 2026-12-04: 给 v3.4.2 Release 补传固定文件名资产（ClaudeChan-latest.msi / -cross.zip），
# 使 releases/latest/download/ 直链立即生效。用后删除 token 文件。
import json, os, subprocess, sys, urllib.request

BASE = r"D:\wxr-tools\decompiler-cn"
REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
TOKEN = open(BASE + r"\build\_gh_token.txt").read().strip()
LOG = BASE + r"\build\_upload_latest.txt"

def api(url):
    req = urllib.request.Request(url, headers={
        "Accept": "application/vnd.github+json",
        "Authorization": "Bearer " + TOKEN,
        "User-Agent": "claudechan-ci"})
    return urllib.request.urlopen(req, timeout=60).read()

# 1) 取 release upload_url 与资产
rel = json.loads(api("https://api.github.com/repos/%s/releases/tags/v3.4.2" % REPO).decode("utf-8"))
upload_base = rel["upload_url"].split("{")[0]
existing = {a["name"] for a in rel["assets"]}

# 2) 下载现有版本化资产 → 固定名
jobs = [
    ("ClaudeChan-3.4.2-cross.zip", "ClaudeChan-latest-cross.zip",
     "application/zip"),
    ("ClaudeChan-3.4.2.msi", "ClaudeChan-latest.msi",
     "application/octet-stream"),
]
lines = []
for src, dst, ctype in jobs:
    if src not in existing:
        lines.append("SKIP missing source asset: " + src)
        continue
    tmp = os.path.join(BASE, "build", "_" + dst)
    if not (os.path.isfile(tmp) and os.path.getsize(tmp) > 1024 * 1024):
        url = "https://github.com/%s/releases/download/v3.4.2/%s" % (REPO, src)
        urllib.request.urlretrieve(url, tmp)  # 公开资产匿名可下
        lines.append("downloaded %s -> %s (%d bytes)" % (src, dst, os.path.getsize(tmp)))
    # 3) 上传（已存在同名资产则先删）
    if dst in existing:
        aid = [a["id"] for a in rel["assets"] if a["name"] == dst][0]
        req = urllib.request.Request(
            "https://api.github.com/repos/%s/releases/assets/%d" % (REPO, aid),
            method="DELETE", headers={
                "Authorization": "Bearer " + TOKEN, "User-Agent": "claudechan-ci"})
        urllib.request.urlopen(req, timeout=60)
        lines.append("deleted old asset " + dst)
    data = open(tmp, "rb").read()
    req = urllib.request.Request(
        upload_base + "?name=" + dst, data=data, method="POST", headers={
            "Authorization": "Bearer " + TOKEN,
            "Content-Type": ctype,
            "Content-Length": str(len(data)),
            "User-Agent": "claudechan-ci"})
    resp = json.loads(urllib.request.urlopen(req, timeout=600).read().decode("utf-8"))
    lines.append("uploaded %s (%d bytes) state=%s" % (dst, resp.get("size", -1), resp.get("state")))
    os.remove(tmp)

# 4) 校验直链
for name in ("ClaudeChan-latest.msi", "ClaudeChan-latest-cross.zip"):
    u = "https://github.com/%s/releases/latest/download/%s" % (REPO, name)
    req = urllib.request.Request(u, method="HEAD")
    try:
        r = urllib.request.urlopen(req, timeout=60)
        lines.append("LINK OK %s -> %d bytes" % (u, int(r.headers.get("Content-Length", -1))))
    except Exception as e:
        lines.append("LINK FAIL %s -> %s" % (u, e))

open(LOG, "w", encoding="utf-8").write("\n".join(lines))
print("done")
