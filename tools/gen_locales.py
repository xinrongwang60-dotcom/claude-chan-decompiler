# -*- coding: utf-8 -*-
"""
tools/gen_locales.py —— 生成 Vue 前端各语言文案包

 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 用法：python tools/gen_locales.py
 *
 * 【策略】
 * 基准语言 = 英文（en.ts）与中文（zh.ts）已完整翻译。
 * 其余 10 种语言（ja/ko/fr/de/es/ru/pt/vi/id/zh-TW）当前复用英文文案作为占位，
 * 保证 vue-i18n 的 fallbackChain 行为稳定（缺 key 自动回退 en，不会显示空白）。
 * 后续要补正式翻译时，只改对应 locales/xx.ts 即可，不影响其它语言。
 *
 * 为什么不自动机翻：机翻后的反编译术语（类/方法/字节码/混淆）往往不准，
 * 宁可先回退英文，也不要给用户错的术语。
"""
import io
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
WEB = os.path.dirname(HERE)
LOCALES = os.path.join(WEB, 'web', 'src', 'locales')

LANGS = [
    ('ja', 'Japanese', '日本語'),
    ('ko', 'Korean', '한국어'),
    ('fr', 'French', 'Français'),
    ('de', 'German', 'Deutsch'),
    ('es', 'Spanish', 'Español'),
    ('ru', 'Russian', 'Русский'),
    ('pt', 'Portuguese', 'Português'),
    ('vi', 'Vietnamese', 'Tiếng Việt'),
    ('id', 'Indonesian', 'Bahasa Indonesia'),
    ('zh-TW', 'Traditional Chinese', '繁體中文'),
]

HEADER = '''/**
 * locales/%s.ts —— Claude 大小姐反编译工坊 · Vue 前端%s文案
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * v3.8.0 wxr：当前暂用英文文案占位（缺失项自动回退 en，不会显示空白）。
 * 补正式翻译时直接改本文件对应文案即可，不影响其它语言。
 */
import en from './en'

export default en as typeof en
'''


def main():
    os.makedirs(LOCALES, exist_ok=True)
    n = 0
    for code, name, native in LANGS:
        p = os.path.join(LOCALES, code + '.ts')
        content = HEADER % (code, native)
        with io.open(p, 'w', encoding='utf-8') as f:
            f.write(content)
        n += 1
    print('generated %d locale files in %s' % (n, LOCALES))


if __name__ == '__main__':
    main()
