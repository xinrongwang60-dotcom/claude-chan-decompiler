/**
 * langSniff.ts —— 前端内容嗅探（v3.10.2）
 *
 * 与后端 core/ContentSniff.java 的 Monaco 语言 ID 保持一致。
 * 用途：
 *  - 压缩包内无扩展名条目：读取文本后直接定语言；
 *  - 独立打开的无扩展名文件：后端嗅探结果缺失时的兜底；
 *  - 任何扩展名不可信的文本：按内容重新匹配高亮。
 *
 * 只扫前 64KB，避免大文件卡顿。
 */

export interface SniffedLang {
  lang: string
  label: string
  confidence: number
}

const HEAD_LIMIT = 64 * 1024

function hit(re: RegExp, s: string): boolean {
  re.lastIndex = 0
  return re.test(s)
}

function looksProperties(head: string): boolean {
  let any = false
  let lines = 0
  for (const raw of head.split(/\r?\n/, 41)) {
    const s = raw.trim()
    if (!s) continue
    if (++lines > 40) break
    any = true
    if (!/^[#!;].*$|^\[[^\]]+\]$|^[\w.\-/]+\s*[=:]\s*.*$/.test(s)) return false
  }
  return any
}

/** 按文本内容推断 Monaco 语言；识别不出返回 plaintext。 */
export function sniffLanguage(text: string, name = ''): SniffedLang {
  const base =
    String(name || '')
      .split(/[\\/]/)
      .pop() || ''
  // 文件名本身是强信号（Dockerfile / Makefile 常无扩展名）
  if (/^dockerfile$/i.test(base)) return { lang: 'dockerfile', label: 'Dockerfile', confidence: 95 }
  if (/^makefile$|^gnumakefile$|^cmakelists\.txt$/i.test(base))
    return { lang: 'plaintext', label: 'Makefile', confidence: 90 }
  if (/^hosts$|^htaccess$/i.test(base)) return { lang: 'ini', label: 'INI / Properties', confidence: 80 }

  const t = String(text || '')
  const head = t.length > HEAD_LIMIT ? t.slice(0, HEAD_LIMIT) : t
  const s = head.trim()
  if (!s) return { lang: 'plaintext', label: '纯文本', confidence: 40 }
  const low = s.toLowerCase()
  const first = low.split(/\r?\n/, 2)[0] || ''

  if (low.startsWith('#!')) {
    if (first.includes('python')) return { lang: 'python', label: 'Python', confidence: 98 }
    if (first.includes('node') || first.includes('/js') || first.includes('deno'))
      return { lang: 'javascript', label: 'JavaScript', confidence: 98 }
    if (first.includes('ruby')) return { lang: 'ruby', label: 'Ruby', confidence: 98 }
    if (first.includes('perl')) return { lang: 'perl', label: 'Perl', confidence: 98 }
    if (first.includes('php')) return { lang: 'php', label: 'PHP', confidence: 98 }
    if (first.includes('lua')) return { lang: 'lua', label: 'Lua', confidence: 98 }
    if (first.includes('pwsh') || first.includes('powershell'))
      return { lang: 'powershell', label: 'PowerShell', confidence: 98 }
    return { lang: 'shell', label: 'Shell', confidence: 92 }
  }

  if (
    low.includes('<!doctype html') ||
    low.startsWith('<html') ||
    (low.includes('<html') && low.includes('</html>')) ||
    low.includes('<head>') ||
    low.includes('<body>')
  )
    return { lang: 'html', label: 'HTML', confidence: 92 }
  if (
    low.startsWith('<?xml') ||
    low.startsWith('<svg') ||
    low.includes('xmlns:') ||
    low.startsWith('<manifest') ||
    low.startsWith('<project') ||
    low.startsWith('<configuration') ||
    low.startsWith('<beans')
  )
    return { lang: 'xml', label: 'XML', confidence: 94 }

  if (low.includes('<?php')) return { lang: 'php', label: 'PHP', confidence: 98 }
  if (
    (s[0] === '{' || s[0] === '[') &&
    (head.includes('":') || head.includes("':")) &&
    (s.endsWith('}') || s.endsWith(']'))
  )
    return { lang: 'json', label: 'JSON', confidence: 92 }

  if (hit(/^\s*(package\s+\w+\s*$|func\s+\w+\s*\(|import\s+\()/m, head))
    return { lang: 'go', label: 'Go', confidence: 85 }
  if (hit(/^\s*(fn\s+\w+\s*\(|use\s+std::|let\s+mut\s+)/m, head)) return { lang: 'rust', label: 'Rust', confidence: 85 }
  if (hit(/^\s*(using\s+[\w.]+\s*;|namespace\s+[\w.]+\s*\{)/m, head))
    return { lang: 'csharp', label: 'C#', confidence: 84 }
  if (low.startsWith('#include') || low.startsWith('#define') || hit(/^\s*int\s+main\s*\(/m, head))
    return { lang: 'cpp', label: 'C/C++', confidence: 88 }

  if (
    hit(/^\s*package\s+[\w.]+\s*;/m, head) ||
    hit(/^\s*(public\s+)?(final\s+|abstract\s+)?(class|interface|enum)\s+\w+/m, head) ||
    low.includes('@override') ||
    low.includes('import java.')
  )
    return { lang: 'java', label: 'Java', confidence: 90 }

  if (
    hit(/^\s*(export\s+)?interface\s+\w+/m, head) ||
    hit(/^\s*(export\s+)?type\s+\w+\s*=/m, head) ||
    low.includes('import type') ||
    low.includes(': string')
  )
    return { lang: 'typescript', label: 'TypeScript', confidence: 76 }
  if (
    low.includes('const ') ||
    low.includes('let ') ||
    low.includes('=>') ||
    low.includes('function(') ||
    low.includes('require(') ||
    low.includes('export default')
  )
    return { lang: 'javascript', label: 'JavaScript', confidence: 72 }

  if (
    hit(/^\s*(async\s+)?def\s+\w+\s*\(/m, head) ||
    low.startsWith('import ') ||
    (low.startsWith('from ') && low.includes(' import ')) ||
    low.includes('if __name__')
  )
    return { lang: 'python', label: 'Python', confidence: 88 }

  if (hit(/^\s*(set\s+-e|export\s+\w+=|if\s+\[|for\s+\w+\s+in\s)/m, head))
    return { lang: 'shell', label: 'Shell', confidence: 75 }
  // v3.10.3：不能只凭开头的 $ 就判 PowerShell——SCSS 的 $var: red; 会被误判
  if (
    low.includes('write-host') ||
    low.includes('param(') ||
    low.includes('$_') ||
    low.includes('$env:') ||
    low.includes('get-') ||
    low.includes('set-') ||
    low.includes('new-object')
  )
    return { lang: 'powershell', label: 'PowerShell', confidence: 78 }
  if (
    /^\s*(select\s+.+\s+from\s+|insert\s+into\s+|update\s+\w+\s+set\s+|delete\s+from\s+|create\s+(table|view|index)\s+|alter\s+table\s+|drop\s+(table|view)\s+)/i.test(
      s,
    )
  )
    return { lang: 'sql', label: 'SQL', confidence: 90 }
  // SCSS/LESS 变量语法要在通用 CSS 之前判
  if (low.startsWith('$') && low.includes(':') && /^[^{}]+\{[^{}]*(:|;)[^{}]*\}/.test(s))
    return { lang: 'scss', label: 'SCSS', confidence: 80 }
  if (low.startsWith('@') && low.includes(':') && /^[^{}]+\{[^{}]*(:|;)[^{}]*\}/.test(s))
    return { lang: 'less', label: 'LESS', confidence: 78 }
  if (/^[^{}]+\{[^{}]*(:|;)[^{}]*\}/.test(s)) return { lang: 'css', label: 'CSS', confidence: 78 }

  if (hit(/^\s*(syntax\s*=\s*"proto[23]"|message\s+\w+\s*\{)/m, head))
    return { lang: 'protobuf', label: 'Protocol Buffers', confidence: 92 }
  if (hit(/^\s*(query|mutation|subscription|type|schema)\s+\w*\s*\{/m, head))
    return { lang: 'graphql', label: 'GraphQL', confidence: 88 }
  if (hit(/^\s*(resource|variable|provider|module|data)\s+"[^"]+"\s*\{/m, head))
    return { lang: 'hcl', label: 'HCL / Terraform', confidence: 90 }
  if (hit(/^\s*(FROM|RUN|COPY|ADD|WORKDIR|EXPOSE|ENTRYPOINT|CMD)\s+/m, head))
    return { lang: 'dockerfile', label: 'Dockerfile', confidence: 92 }

  if (low.startsWith('---') || hit(/^\s*[\w-][\w .-]*:\s*[^=;{}]+$/m, head))
    return { lang: 'yaml', label: 'YAML', confidence: 74 }
  if (looksProperties(head)) return { lang: 'ini', label: 'INI / Properties', confidence: 72 }
  if (hit(/^\s*(#{1,6}\s+\S|[-*+]\s+\S|\d+\.\s+\S|```|\|.*\|)/m, head))
    return { lang: 'markdown', label: 'Markdown', confidence: 68 }
  if (low.startsWith("require '") || low.startsWith('puts ') || hit(/^\s*def\s+\w+.*$/m, head))
    return { lang: 'ruby', label: 'Ruby', confidence: 70 }
  if (low.startsWith('use strict;') || low.includes('my $')) return { lang: 'perl', label: 'Perl', confidence: 74 }
  if (low.startsWith('local ') || (low.includes('function ') && low.includes('end')))
    return { lang: 'lua', label: 'Lua', confidence: 70 }

  return { lang: 'plaintext', label: '纯文本', confidence: 35 }
}
