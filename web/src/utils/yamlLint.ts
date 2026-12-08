/**
 * yamlLint.ts —— YAML 缩进识别与轻量语法诊断（v3.10.4）
 *
 * Monaco 核心包只带 YAML 分词器，不带 YAML 语言服务（校验/补全），
 * 这里用零依赖的流式扫描给出缩进、Tab、重复 key、冒号空格、引号闭合等提醒，
 * 通过 monaco.editor.setModelMarkers 直接显示在编辑器里。
 *
 * 设计约束：只扫文本，不解析复杂 YAML 语义；宁可少报，不要误报干扰编辑。
 */

export interface YamlDiagnostic {
  /** 0 基行号 */
  line: number
  /** 0 基列号 */
  column: number
  /** 高亮长度 */
  length: number
  severity: 'error' | 'warning' | 'info'
  message: string
}

export interface YamlIndent {
  width: number
  style: 'space' | 'tab'
}

/** 从文本推断缩进宽度与风格；默认 2 空格。 */
export function detectIndent(text: string): YamlIndent {
  const lines = String(text || '').split(/\r?\n/)
  const spaces: number[] = []
  let tab = false
  for (const line of lines) {
    if (!line.trim() || /^\s*#/.test(line)) continue
    const m = /^([ \t]+)/.exec(line)
    if (!m) continue
    if (m[1].indexOf('\t') >= 0) tab = true
    const n = m[1].replace(/\t/g, '  ').length
    if (n > 0) spaces.push(n)
  }
  if (!spaces.length) return { width: 2, style: tab ? 'tab' : 'space' }
  spaces.sort((a, b) => a - b)
  // 取最小的正缩进作为宽度；4 空格文件会识别成 4，混合缩进识别成 2
  return { width: spaces[0], style: tab ? 'tab' : 'space' }
}

interface KeyFrame {
  indent: number
  keys: Set<string>
}

/** 扫描 YAML 文本，返回 Monaco 可直接消费的诊断。 */
export function lintYaml(text: string, indentWidth?: number): YamlDiagnostic[] {
  const src = String(text || '')
  const lines = src.split(/\r?\n/)
  const width = indentWidth && indentWidth > 0 ? indentWidth : detectIndent(src).width
  const out: YamlDiagnostic[] = []
  const frames: KeyFrame[] = []
  let blockScalarIndent = -1
  let flowSquare = 0
  let flowCurly = 0

  const push = (line: number, column: number, length: number,
                severity: YamlDiagnostic['severity'], message: string) => {
    out.push({ line, column, length: Math.max(1, length), severity, message })
  }

  for (let i = 0; i < lines.length; i++) {
    const raw = lines[i]
    if (!raw.trim()) continue
    const lead = /^[ \t]*/.exec(raw) || ['']
    const indentText = lead[0]
    const indent = indentText.replace(/\t/g, '  ').length
    const body = raw.slice(indentText.length)

    // 块标量内容（| / >）不套用 key 规则
    if (blockScalarIndent >= 0) {
      if (indent > blockScalarIndent || !body.trim()) continue
      blockScalarIndent = -1
    }

    // 1) Tab 缩进：YAML 规范明确禁止
    if (indentText.indexOf('\t') >= 0) {
      push(i, 0, indentText.length, 'error', 'YAML 不允许使用 Tab 缩进，请改用空格')
    } else if (indent > 0 && indent % width !== 0) {
      // 2) 缩进不是宽度的整数倍
      push(i, 0, indentText.length, 'warning', `缩进应为 ${width} 的倍数，当前为 ${indent}`)
    }

    if (/^\s*#/.test(body)) continue
    if (/^---\s*$/.test(body) || /^\.\.\.\s*$/.test(body)) {
      frames.length = 0
      continue
    }

    // 跨行缩进跳跃提醒（超过一个层级）
    if (frames.length) {
      const parent = frames[frames.length - 1].indent
      if (indent > parent + width && !/^\s*-/.test(body)) {
        push(i, 0, indentText.length, 'warning',
          `缩进跳跃过大：从 ${parent} 到 ${indent}，建议每次增加 ${width}`)
      }
    }

    // 3) key:value 缺空格（排除 URL、时间、纯数字）
    const colonHit = /^([\w.\-"']+):(\S)/.exec(body)
    if (colonHit && !/^[0-9/:]/.test(colonHit[2])) {
      push(i, indentText.length + colonHit[1].length, 1, 'warning',
        '冒号后建议留一个空格，例如 key: value')
    }

    // 4) 重复 key（同一缩进层级、同一父节点下）
    const keyHit = /^([\w.\-"']+)\s*:/.exec(body)
    if (keyHit) {
      while (frames.length && frames[frames.length - 1].indent > indent) frames.pop()
      let frame = frames[frames.length - 1]
      if (!frame || frame.indent < indent) {
        frame = { indent, keys: new Set<string>() }
        frames.push(frame)
      }
      const key = keyHit[1]
      if (frame.keys.has(key)) {
        push(i, indentText.length, key.length, 'warning',
          `重复的键「${key}」，YAML 解析时后者会覆盖前者`)
      } else {
        frame.keys.add(key)
      }
      if (/:\s*[>|]\s*$/.test(body)) blockScalarIndent = indent
    }

    // 5) 单引号未闭合（简版：忽略转义与双引号内的单引号）
    const single = (body.match(/'/g) || []).length
    if (single % 2 === 1) {
      push(i, raw.length - 1, 1, 'error', '单引号未闭合')
    }
    const double = (body.match(/"/g) || []).length
    if (double % 2 === 1) {
      push(i, raw.length - 1, 1, 'error', '双引号未闭合')
    }

    // 6) 行尾空格
    if (/\s+$/.test(raw)) {
      push(i, raw.trimEnd().length, raw.length - raw.trimEnd().length, 'info', '行尾有多余空格')
    }

    // 7) 流式括号计数（忽略引号内字符的粗略处理）
    const clean = body.replace(/'[^']*'|"[^"]*"/g, '')
    for (const ch of clean) {
      if (ch === '[') flowSquare++
      else if (ch === ']') flowSquare--
      else if (ch === '{') flowCurly++
      else if (ch === '}') flowCurly--
    }
  }

  if (flowSquare > 0) {
    push(Math.max(0, lines.length - 1), 0, 1, 'warning', `有 ${flowSquare} 个「[」未闭合`)
  }
  if (flowCurly > 0) {
    push(Math.max(0, lines.length - 1), 0, 1, 'warning', `有 ${flowCurly} 个「{」未闭合`)
  }

  return out
}
