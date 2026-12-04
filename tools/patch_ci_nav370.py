# -*- coding: utf-8 -*-
"""v3.7.0 wxr：CI core tests 门禁加 NavIndex370Test。"""
import io, sys

P = r"D:\wxr-tools\decompiler-cn\.github\workflows\release.yml"
s = io.open(P, encoding="utf-8").read()

old1 = "            _test/HexTextTest.java\n          java -Dfile.encoding=UTF-8 -cp build:build/_test HistoryStoreTest"
new1 = "            _test/HexTextTest.java \\\n            _test/NavIndex370Test.java\n          java -Dfile.encoding=UTF-8 -cp build:build/_test HistoryStoreTest"
if s.count(old1) != 1:
    print("BAD1", s.count(old1)); sys.exit(2)
s = s.replace(old1, new1)

old2 = "          java -Dfile.encoding=UTF-8 -cp build:build/_test HexTextTest\n          echo \"core tests passed\""
new2 = "          java -Dfile.encoding=UTF-8 -cp build:build/_test HexTextTest\n          java -Dfile.encoding=UTF-8 -cp build:build/_test NavIndex370Test\n          echo \"core tests passed\""
if s.count(old2) != 1:
    print("BAD2", s.count(old2)); sys.exit(2)
s = s.replace(old2, new2)

io.open(P, "w", encoding="utf-8").write(s)
print("CI gate updated with NavIndex370Test")
