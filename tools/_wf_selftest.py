# -*- coding: utf-8 -*-
"""
tools/_wf_selftest.py —— v3.8.0 wxr：自测 check_workflow.py 的重复键检测是否真的有效

开发者：wxr
联系邮箱：2807660832@qq.com
更新时间：2026-12-04（v3.8.0）

背景：
    门禁脚本自己如果查不出真问题，那它就是新的假保险。
    这里构造几个真实的坑，确认检查器能报出来；再构造几个正常写法，确认不误报。
"""
import os
import sys

BASE = r"D:\wxr-tools\decompiler-cn"
sys.path.insert(0, os.path.join(BASE, "tools"))

import check_workflow  # noqa: E402

TMP = os.path.join(BASE, "_wf_selftest_cases")
OUT = os.path.join(BASE, "_wf_selftest.txt")

# (用例名, YAML 文本, 期望是否报重复键)
CASES = [
    (
        "with 块里两个 path（v3.8.0 真实踩过的坑）",
        "jobs:\n"
        "  build:\n"
        "    steps:\n"
        "      - uses: actions/upload-artifact@v4\n"
        "        with:\n"
        "          path: web/release/*.exe\n"
        "          path: web/release/*.msi\n",
        True,
    ),
    (
        "正常：每个 step 都有 name",
        "jobs:\n"
        "  build:\n"
        "    steps:\n"
        "      - name: A\n"
        "        uses: x@v1\n"
        "      - name: B\n"
        "        uses: y@v2\n",
        False,
    ),
    (
        "正常：两个 job 各有 steps",
        "jobs:\n"
        "  build:\n"
        "    steps:\n"
        "      - name: A\n"
        "        uses: x@v1\n"
        "  installer:\n"
        "    steps:\n"
        "      - name: B\n"
        "        uses: y@v2\n",
        False,
    ),
    (
        "正常：同名 with 键在不同 step 里",
        "jobs:\n"
        "  build:\n"
        "    steps:\n"
        "      - name: A\n"
        "        with:\n"
        "          path: a.txt\n"
        "      - name: B\n"
        "        with:\n"
        "          path: b.txt\n",
        False,
    ),
    (
        "重复：同 job 下两个 run 键",
        "jobs:\n"
        "  build:\n"
        "    steps:\n"
        "      - name: A\n"
        "        run: echo 1\n"
        "        run: echo 2\n",
        True,
    ),
    (
        "正常：块标量 run 里含冒号",
        "jobs:\n"
        "  build:\n"
        "    steps:\n"
        "      - name: A\n"
        "        run: |\n"
        "          echo \"a: b\"\n"
        "          echo \"c: d\"\n",
        False,
    ),
    (
        "重复：on 块里两个 push",
        "on:\n"
        "  push:\n"
        "    tags:\n"
        "      - 'v*'\n"
        "  push:\n"
        "    branches:\n"
        "      - main\n",
        True,
    ),
]


def main():
    if not os.path.isdir(TMP):
        os.makedirs(TMP)
    lines = []
    all_ok = True
    for i, (name, text, expect_dup) in enumerate(CASES):
        p = os.path.join(TMP, "case%d.yml" % i)
        with open(p, "w", encoding="utf-8") as f:
            f.write(text)
        dups = check_workflow.find_dups(p)
        got = len(dups) > 0
        status = "OK " if got == expect_dup else "BAD"
        if got != expect_dup:
            all_ok = False
        lines.append("[%s] %s" % (status, name))
        lines.append("       expect_dup=%s  got=%s" % (expect_dup, got))
        for d in dups:
            lines.append("       -> " + d)
    lines.append("")
    lines.append("selftest: %s" % ("PASS" if all_ok else "FAIL"))
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))
    print("\n".join(lines))
    return 0 if all_ok else 1


if __name__ == "__main__":
    sys.exit(main())
