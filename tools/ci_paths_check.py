# -*- coding: utf-8 -*-
"""
tools/ci_paths_check.py —— v3.8.0 wxr：核对 CI workflow 引用的每个文件路径是否真的在 git 仓库里

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

【为什么需要这个门禁】
    2026-12-04 v3.8.0 首次跑 GitHub Actions 时，`build` job 卡在核心测试门禁，
    日志实锤是：
        javac: file not found: _test/NavIndex370Test.java
    根因是 .gitignore 里有一行 `_test/`，把整个测试目录排除在仓库之外。
    v3.8.0 新增的 4 个测试源文件（NavIndex370Test / UpdateChecker370Test /
    ApiServer380Test / AiService380Test）本地写完就忘了入库，
    于是 CI 上 javac 找不到文件、exit code 2。

    更隐蔽的是：历史上有一些文件是用 `git add -f` 强行入库的
    （icons/ lib/ res/ dist/ 里的部分文件），
    所以「本地能跑」不等于「仓库里有」，光靠本地验证发现不了这类问题。
    这个脚本就是补上这个洞：发版前先核对，缺一个就直接拦住。

【判定规则】
    1. 解析 .github/workflows/release.yml，抓出里面出现的路径字面量；
    2. 剔除「构建期生成」的路径（dist/ build/ appdir/ installer/ 等）；
    3. 剩下的逐个用 `git ls-files` 核对是否已入库；
    4. 有缺失 → 打印清单并 exit 1，CI 立即失败。

【用法】
    python tools/ci_paths_check.py            # 缺失则 exit 1
    python tools/ci_paths_check.py --verbose  # 额外打印已通过的文件
"""
import io
import os
import re
import subprocess
import sys

# 仓库根 = 本脚本所在目录的上一级（不写死路径，CI 上是 Linux runner）
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WF_REL = os.path.join(".github", "workflows", "release.yml")

# 构建期生成的路径：这些不该在仓库里，路径出现在 workflow 里是正常的
# 注意：dist/ 下面有两个文件是入库的（ClaudeChan.sh、 使用说明.md），
# 它们是发版需要的静态资源，所以 dist/ 不能整目录当成「生成物」。
GENERATED_PREFIXES = (
    "build/", "appdir/", "installer/", "web/dist/", "web/release/",
    "web/runtime_jre/", "web/runtime/", "web/build-resources/",
    "web/node_modules/", "web/shots/", "web/.vite/",
)
GENERATED_EXACT = (
    "build/sources.txt", "build/donate.png",
    "dist/ClaudeChan.jar",
    "appdir/ClaudeChan.jar", "appdir/user-guide.md",
)

# 手工清单：workflow 各 step 实际依赖、且必须入库的文件
REQUIRED = [
    # 构建 Java 后端
    "lib/rsyntaxtextarea.jar",
    "lib/cfr-bcv.jar",
    "lib/dex2jar-bcv.jar",
    "res/i18n/messages.properties",
    "res/donate.png",
    "icons/claude_chan_16.png",
    "icons/claude_chan_32.png",
    "icons/claude_chan_48.png",
    "icons/claude_chan_64.png",
    "icons/claude_chan_128.png",
    "icons/claude_chan_256.png",
    "icons/claude_chan_v2.ico",
    "ClaudeChanCLI.bat",
    "dist/ClaudeChan.sh",
    "dist/使用说明.md",
    "使用说明.md",
    # 发版文档
    "README.md",
    "CHANGELOG.md",
    # 前端
    "web/package.json",
    "web/package-lock.json",
    "web/index.html",
    "web/vite.config.ts",
    "web/tsconfig.json",
    "web/src/main.ts",
    "web/electron/main.cjs",
    "web/electron/preload.cjs",
    "web/electron-builder.config.ts",
    # 核心测试门禁（.gitignore 白名单放行的那些）
    "_test/HistoryStoreTest.java",
    "_test/FormatDetectTest.java",
    "_test/I18nTest.java",
    "_test/HexTextTest.java",
    "_test/NavIndex370Test.java",
    "_test/UpdateChecker370Test.java",
    "_test/ApiServer380Test.java",
    "_test/AiService380Test.java",
    "_test/ConfigPath380Test.java",
    "_test/cn/wxr/decompiler/ui/SyntaxSniffTest.java",
    "_test/cn/wxr/decompiler/core/EngineOptionsTest.java",
]

PATH_RE = re.compile(
    r"(?<![\w/.-])((?:[\w.-]+/)+[\w.一-鿿-]+\.(?:java|jar|md|bat|sh|ts|json|png|ico|properties|vue|cjs|txt|yml))"
)


def run(args):
    p = subprocess.run(args, cwd=ROOT, capture_output=True)
    return p.stdout.decode("utf-8", "replace"), p.stderr.decode("utf-8", "replace"), p.returncode


def tracked_files():
    """git ls-files -z：避免 core.quotepath 把中文路径转义成 \\346\\... 而匹配不上。"""
    out, err, rc = run(["git", "-c", "core.quotepath=false", "ls-files", "-z"])
    if rc != 0:
        print("!! git ls-files 失败: " + err.strip())
        return set()
    return set(x for x in out.split("\0") if x)


def is_generated(p):
    if p in GENERATED_EXACT:
        return True
    for pre in GENERATED_PREFIXES:
        if p.startswith(pre):
            return True
    return False


def main():
    verbose = "--verbose" in sys.argv
    wf_path = os.path.join(ROOT, WF_REL)
    if not os.path.isfile(wf_path):
        print("!! 找不到 workflow 文件: " + WF_REL)
        return 2

    with io.open(wf_path, "r", encoding="utf-8") as f:
        wf = f.read()

    tracked = tracked_files()

    candidates = list(REQUIRED)
    for m in PATH_RE.finditer(wf):
        p = m.group(1)
        # 去掉 ../ 前缀：workflow 里的 `( cd build && jar xf ../lib/rsyntaxtextarea.jar )`
        # 实际指的是仓库根下的 lib/，不是字面的 ../lib/
        p = p.lstrip("./")
        while p.startswith("../"):
            p = p[3:]
        if p not in candidates:
            candidates.append(p)

    ok, missing, skipped = [], [], []
    for p in sorted(set(candidates)):
        if is_generated(p):
            skipped.append(p)
            continue
        if p in tracked:
            ok.append(p)
        else:
            missing.append(p)

    print("=== CI 路径入库核对 ===")
    print("  已入库: %d    缺失: %d    构建期生成(跳过): %d" % (len(ok), len(missing), len(skipped)))
    if verbose:
        for p in ok:
            print("  [OK ] " + p)
    for p in skipped:
        print("  [-- ] " + p + "   (构建期生成)")

    if missing:
        print("")
        print("=== 以下路径被 workflow 引用但未入库，CI 上会报 No such file or directory ===")
        for p in missing:
            print("  [MISS] " + p)
        print("")
        print("排查方法：")
        print("  1) git check-ignore -v <路径>   看是否被 .gitignore 挡掉")
        print("  2) 需要入库的话：git add -f <路径>")
        print("  3) 若本就不该入库，改 workflow 让它从别处生成")
        return 1

    print("")
    print("all CI paths are tracked by git  ✓")
    return 0


if __name__ == "__main__":
    sys.exit(main())
