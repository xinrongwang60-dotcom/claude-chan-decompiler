/**
 * previewLang.ts —— 压缩包内条目的高亮语言判定（v3.20.0）
 *
 * ArchiveViewer 以前用 <pre> 直接吐纯文本，配置文件和源码全是一片黑字。
 * 这里按扩展名给 Monaco 语言 ID，猜不出来再退回内容嗅探。
 */
import { sniffLanguage } from './langSniff'

const EXT: Record<string, string> = {
  java: 'java',
  kt: 'kotlin',
  scala: 'scala',
  groovy: 'java',
  jsp: 'html',
  xml: 'xml',
  xsl: 'xml',
  xsd: 'xml',
  wsdl: 'xml',
  pom: 'xml',
  dtd: 'xml',
  tld: 'xml',
  fxml: 'xml',
  svg: 'xml',
  html: 'html',
  htm: 'html',
  xhtml: 'html',
  vue: 'html',
  json: 'json',
  jsonc: 'json',
  yml: 'yaml',
  yaml: 'yaml',
  properties: 'ini',
  ini: 'ini',
  cfg: 'ini',
  conf: 'ini',
  toml: 'ini',
  env: 'ini',
  sql: 'sql',
  js: 'javascript',
  mjs: 'javascript',
  cjs: 'javascript',
  jsx: 'javascript',
  ts: 'typescript',
  tsx: 'typescript',
  css: 'css',
  scss: 'css',
  less: 'css',
  md: 'markdown',
  markdown: 'markdown',
  sh: 'shell',
  bat: 'bat',
  cmd: 'bat',
  ps1: 'powershell',
  py: 'python',
  go: 'go',
  rs: 'rust',
  c: 'cpp',
  h: 'cpp',
  cpp: 'cpp',
  hpp: 'cpp',
  cs: 'csharp',
  php: 'php',
  rb: 'ruby',
  dockerfile: 'dockerfile',
  tf: 'ini',
  hcl: 'ini',
  proto: 'ini',
  log: 'plaintext',
  txt: 'plaintext',
  mf: 'ini',
  gradle: 'java',
}

/** 反编译出来的 .java / 包内源码统一走这里。 */
export function previewLang(path: string, text = ''): string {
  const name =
    String(path || '')
      .split(/[\\/]/)
      .pop() || ''
  const low = name.toLowerCase()
  if (/^dockerfile$/i.test(name)) return 'dockerfile'
  if (/^makefile$|^gnumakefile$|^cmakelists\.txt$/i.test(name)) return 'plaintext'
  if (/^manifest\.mf$|^application\.properties$/i.test(name)) return 'ini'
  const ext = low.includes('.') ? low.slice(low.lastIndexOf('.') + 1) : ''
  if (EXT[ext]) return EXT[ext]
  return sniffLanguage(text, name).lang || 'plaintext'
}
