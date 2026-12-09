/**
 * fileKind.test.ts —— 文件类型判定与 MIME 映射的单元测试（v3.16.0）
 *
 * 覆盖 kindOfPath 的分流优先级（office > pdf > archive > media > text > binary > other）
 * 以及几个真实踩过的坑（.svg 同时命中媒体与文本、无扩展名文件名、大小写、路径分隔符）。
 */
import { describe, it, expect } from 'vitest'
import { baseName, kindOfPath, mimeOfPath } from './fileKind'

describe('baseName', () => {
  it('提取 Windows 反斜杠路径的文件名', () => {
    expect(baseName('C:\\a\\b\\Main.java')).toBe('Main.java')
  })
  it('提取 POSIX 正斜杠路径的文件名', () => {
    expect(baseName('/usr/lib/a/b.jar')).toBe('b.jar')
  })
  it('压缩包内条目路径', () => {
    expect(baseName('WEB-INF/classes/com/demo/App.class')).toBe('App.class')
  })
  it('空输入返回空串', () => {
    expect(baseName('')).toBe('')
  })
})

describe('kindOfPath 分流优先级', () => {
  it('Office 文档', () => {
    expect(kindOfPath('a/b/report.docx')).toBe('office')
    expect(kindOfPath('data.xlsx')).toBe('office')
    expect(kindOfPath('slide.pptx')).toBe('office')
    expect(kindOfPath('book.epub')).toBe('office')
  })

  it('PDF 单独成类，不被 office/archive 抢走', () => {
    expect(kindOfPath('manual.pdf')).toBe('pdf')
    expect(kindOfPath('MANUAL.PDF')).toBe('pdf')
  })

  it('压缩包（jar/war/apk/zip/tar.gz）', () => {
    expect(kindOfPath('app.jar')).toBe('archive')
    expect(kindOfPath('web.war')).toBe('archive')
    expect(kindOfPath('app-release.apk')).toBe('archive')
    expect(kindOfPath('pkg.tar.gz')).toBe('archive')
  })

  it('图片：svg 归图片而不是文本（媒体判定优先）', () => {
    expect(kindOfPath('logo.png')).toBe('image')
    expect(kindOfPath('icon.svg')).toBe('image')
    expect(kindOfPath('photo.JPEG')).toBe('image')
  })

  it('音频与视频细分', () => {
    expect(kindOfPath('bgm.mp3')).toBe('audio')
    expect(kindOfPath('voice.wav')).toBe('audio')
    expect(kindOfPath('clip.mp4')).toBe('video')
    expect(kindOfPath('movie.mkv')).toBe('video')
  })

  it('文本与代码', () => {
    expect(kindOfPath('Main.java')).toBe('text')
    expect(kindOfPath('config.yaml')).toBe('text')
    expect(kindOfPath('app.ts')).toBe('text')
    expect(kindOfPath('README.md')).toBe('text')
    expect(kindOfPath('data.json')).toBe('text')
  })

  it('无扩展名的知名文本文件名按文本打开', () => {
    expect(kindOfPath('Makefile')).toBe('text')
    expect(kindOfPath('Dockerfile')).toBe('text')
    expect(kindOfPath('hosts')).toBe('text')
  })

  it('原生二进制走 hex 查看，不读成文本', () => {
    expect(kindOfPath('libnative.dll')).toBe('binary')
    expect(kindOfPath('app.exe')).toBe('binary')
    expect(kindOfPath('libfoo.so')).toBe('binary')
    expect(kindOfPath('cache.db')).toBe('binary')
  })

  it('无法识别的扩展名归 other', () => {
    expect(kindOfPath('data.unknownext')).toBe('other')
    expect(kindOfPath('noext')).toBe('other')
  })

  it('判定与目录无关，只看文件名', () => {
    expect(kindOfPath('C:\\deep\\dir.with.dots\\a.jar')).toBe('archive')
    expect(kindOfPath('/x/y/z/notes.txt')).toBe('text')
  })
})

describe('mimeOfPath', () => {
  it('常见媒体类型', () => {
    expect(mimeOfPath('a.png')).toBe('image/png')
    expect(mimeOfPath('a.jpg')).toBe('image/jpeg')
    expect(mimeOfPath('a.jpeg')).toBe('image/jpeg')
    expect(mimeOfPath('a.svg')).toBe('image/svg+xml')
    expect(mimeOfPath('a.mp4')).toBe('video/mp4')
    expect(mimeOfPath('a.mp3')).toBe('audio/mpeg')
    expect(mimeOfPath('a.pdf')).toBe('application/pdf')
  })

  it('大小写不敏感', () => {
    expect(mimeOfPath('A.PNG')).toBe('image/png')
  })

  it('未知类型回落 octet-stream', () => {
    expect(mimeOfPath('a.zzz')).toBe('application/octet-stream')
    expect(mimeOfPath('noext')).toBe('application/octet-stream')
  })
})
