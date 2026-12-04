# -*- coding: utf-8 -*-
"""v3.7.0 wxr 2026-12-04：CI core 门禁加入 UpdateChecker370Test（纯逻辑，不联网）"""
import io, sys
p = '.github/workflows/release.yml'
s = io.open(p, encoding='utf-8').read()

def rep(old, new, tag):
    global s
    if s.count(old) != 1:
        print('BAD %s count=%d' % (tag, s.count(old))); sys.exit(2)
    s = s.replace(old, new, 1)

rep('''            _test/NavIndex370Test.java
''', '''            _test/NavIndex370Test.java \\
            _test/UpdateChecker370Test.java
''', 'compile-list')

rep('''          java -Dfile.encoding=UTF-8 -cp build:build/_test NavIndex370Test
          echo "core tests passed"
''', '''          java -Dfile.encoding=UTF-8 -cp build:build/_test NavIndex370Test
          java -Dfile.encoding=UTF-8 -cp build:build/_test UpdateChecker370Test
          echo "core tests passed"
''', 'run-list')

io.open(p, 'w', encoding='utf-8').write(s)
print('OK CI gate updated with UpdateChecker370Test')
