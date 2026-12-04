# -*- coding: utf-8 -*-
# wxr 2026-12-04: 校验 v3.5.0 Release 资产是否全部就位
import io
import json
import subprocess
import urllib.request

REPO = "xinrongwang60-dotcom/claude-chan-decompiler"
OUT = r"D:\wxr-tools\decompiler-cn\build\_release350.txt"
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


# 1) latest release
try:
    rel = api("/repos/%s/releases/latest" % REPO)
    out("LATEST tag=%s name=%s published=%s" %
        (rel.get("tag_name"), rel.get("name"), rel.get("published_at")))
    assets = rel.get("assets", [])
    out("ASSETS count=%d" % len(assets))
    for a in assets:
        out("  ASSET %s  size=%d  downloads=%d" %
            (a["name"], a["size"], a["download_count"]))
    names = set(a["name"] for a in assets)
    expected = ["ClaudeChan-3.5.0-cross.zip", "ClaudeChan-3.5.0.msi",
                "ClaudeChan-latest-cross.zip", "ClaudeChan-latest.msi"]
    for e in expected:
        out("CHECK %s : %s" % (e, "OK" if e in names else "MISSING"))
except Exception as e:
    out("latest err " + repr(e))

# 2) by-tag release v3.5.0
try:
    rel2 = api("/repos/%s/releases/tags/v3.5.0" % REPO)
    out("BYTAG tag=%s name=%s assets=%d" %
        (rel2.get("tag_name"), rel2.get("name"), len(rel2.get("assets", []))))
    body = rel2.get("body") or ""
    out("BODY has_changelog=%s len=%d" %
        ("3.5.0" in body or "引擎参数" in body, len(body)))
except Exception as e:
    out("bytag err " + repr(e))

io.open(OUT, "w", encoding="utf-8").write("\n".join(log))
print("saved")
