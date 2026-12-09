/**
 * v3.17.2：App.vue 拆分后的纯函数回归。
 *
 * 这三个函数原本埋在 App.vue 里、只能靠手点界面验证；抽成模块级导出后
 * 至少能把「路径拼接 / 绝对路径识别 / 计数格式化」这些纯逻辑锁死。
 * 它们是最容易在重构中悄悄改坏、又最难靠肉眼发现的部分。
 */
import { describe, it, expect } from 'vitest'
import { isAbsolutePath, joinPath } from '@/composables/useTabs'
import { fmtCount, fmtSize } from '@/composables/useFileStat'

describe('isAbsolutePath', () => {
  it('识别 Windows 盘符路径（正反斜杠都算）', () => {
    expect(isAbsolutePath('C:\\Users\\a\\b.jar')).toBe(true)
    expect(isAbsolutePath('D:/out/project')).toBe(true)
    expect(isAbsolutePath('z:relative-but-has-colon')).toBe(false)
  })

  it('识别 UNC 共享路径', () => {
    expect(isAbsolutePath('\\\\server\\share\\x.jar')).toBe(true)
  })

  it('识别 POSIX 绝对路径', () => {
    expect(isAbsolutePath('/usr/local/x.jar')).toBe(true)
  })

  it('相对路径一律为 false', () => {
    expect(isAbsolutePath('com/demo/User.java')).toBe(false)
    expect(isAbsolutePath('META-INF/MANIFEST.MF')).toBe(false)
    expect(isAbsolutePath('')).toBe(false)
  })
})

describe('joinPath', () => {
  it('工程根为空时返回空串，避免拼出裸相对路径', () => {
    expect(joinPath('', 'a/b.java')).toBe('')
  })

  it('根目录用反斜杠时，拼出来的分隔符也用反斜杠', () => {
    expect(joinPath('D:\\proj', 'com\\demo\\A.java')).toBe('D:\\proj\\com\\demo\\A.java')
  })

  it('根目录用正斜杠时，拼出来的分隔符也用正斜杠', () => {
    expect(joinPath('/home/u/proj', 'com/demo/A.java')).toBe('/home/u/proj/com/demo/A.java')
  })

  it('混用分隔符的根目录按正斜杠处理（不猜用户意图）', () => {
    expect(joinPath('D:/proj/sub', 'a.java')).toBe('D:/proj/sub/a.java')
  })

  it('根目录末尾多余分隔符会被吃掉', () => {
    expect(joinPath('D:\\proj\\', 'a.java')).toBe('D:\\proj\\a.java')
    expect(joinPath('/home/u/proj///', 'a.java')).toBe('/home/u/proj/a.java')
  })

  it('相对路径开头的分隔符会被吃掉，不会拼出双斜杠', () => {
    expect(joinPath('D:\\proj', '\\a.java')).toBe('D:\\proj\\a.java')
  })

  it('已经是绝对路径时原样返回，不再拼根目录', () => {
    expect(joinPath('D:\\proj', 'E:\\other\\x.java')).toBe('E:\\other\\x.java')
    expect(joinPath('/home/u/proj', '/etc/hosts')).toBe('/etc/hosts')
  })
})

describe('fmtSize', () => {
  it('0 与负数显示占位符，不显示 0 B 误导用户', () => {
    expect(fmtSize(0)).toBe('—')
    expect(fmtSize(-1)).toBe('—')
  })

  it('字节 / KB / MB 三档换算', () => {
    expect(fmtSize(999)).toBe('999 B')
    expect(fmtSize(1024)).toBe('1.0 KB')
    expect(fmtSize(1536)).toBe('1.5 KB')
    expect(fmtSize(1048576)).toBe('1.00 MB')
    expect(fmtSize(1048576 * 2.5)).toBe('2.50 MB')
  })
})

describe('fmtCount', () => {
  it('万以下直接显示数字', () => {
    expect(fmtCount(0)).toBe('0')
    expect(fmtCount(9999)).toBe('9999')
  })

  it('万 / 亿两档收敛，避免状态栏被长数字撑开', () => {
    expect(fmtCount(10000)).toBe('1.0万')
    expect(fmtCount(123456)).toBe('12.3万')
    expect(fmtCount(100000000)).toBe('1.0亿')
    expect(fmtCount(250000000)).toBe('2.5亿')
  })
})
