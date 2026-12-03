# -*- coding: utf-8 -*-
import io
zh, ja, ko = set(), set(), set()
for f, s in [(r'res/i18n/messages.properties', zh),
             (r'res/i18n/messages_ja.properties', ja),
             (r'res/i18n/messages_ko.properties', ko)]:
    for line in io.open(f, encoding='utf-8'):
        line = line.strip()
        if line and not line.startswith('#') and '=' in line:
            s.add(line.split('=', 1)[0])
out = ['zh=%d ja=%d ko=%d' % (len(zh), len(ja), len(ko))]
out.append('ja_missing_sample: ' + repr(sorted(zh - ja)[:10]))
out.append('ko_missing_sample: ' + repr(sorted(zh - ko)[:10]))
io.open('st6.txt', 'w', encoding='utf-8').write('\n'.join(out))
print('done')
