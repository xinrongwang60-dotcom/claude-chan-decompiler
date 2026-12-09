/**
 * ClaudeChan 反编译工坊 · VS Code 扩展
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-09（v3.17.0）
 *
 * 【设计原则】
 * 1. 不重复实现反编译逻辑：一切能力都落到 ClaudeChan CLI（--audit / --decompile /
 *    --explain / --search），IDE 只做「选目标 → 跑命令 → 呈现结果」。这样 GUI、
 *    CLI、MCP、IDE 四端行为永远一致，修一处即全端生效。
 * 2. 审计报告走结构化 JSON 再自绘 WebView，而不是把 Markdown 硬转 HTML ——
 *    转义更安全，也能按 VS Code 主题变量配色。
 * 3. 找不到 CLI 时给出可操作的引导（选择路径 + 记住配置），而不是抛个红叉。
 */
import * as vscode from 'vscode'
import * as cp from 'child_process'
import * as fs from 'fs'
import * as path from 'path'

const CONFIG = 'claudechan'
const PACK_EXT = /\.(jar|war|ear|aar|apk|dex|zip|class)$/i

let output: vscode.OutputChannel
let statusItem: vscode.StatusBarItem
/** 审计诊断集合（全局一份，避免每次审计新建导致泄漏） */
let diagCollection: vscode.DiagnosticCollection | undefined

// ==================== 配置与 CLI 定位 ====================

function cfg<T>(key: string, fallback: T): T {
  return vscode.workspace.getConfiguration(CONFIG).get<T>(key, fallback)
}

function isWin(): boolean {
  return process.platform === 'win32'
}

/** 常见安装位置候选（只做提示，不盲信）。 */
function candidatePaths(): string[] {
  const out: string[] = []
  const configured = cfg('cliPath', '')
  if (configured) out.push(configured)

  for (const f of vscode.workspace.workspaceFolders || []) {
    out.push(path.join(f.uri.fsPath, isWin() ? 'ClaudeChanCLI.bat' : 'ClaudeChanCLI.sh'))
    out.push(path.join(f.uri.fsPath, 'claudechan-cli'))
  }

  const home = process.env.USERPROFILE || process.env.HOME || ''
  if (home) {
    if (isWin()) {
      out.push(path.join(home, 'AppData', 'Local', 'Programs', 'ClaudeChan', 'ClaudeChanCLI.bat'))
      out.push(path.join(home, 'ClaudeChan', 'ClaudeChanCLI.bat'))
    } else {
      out.push('/usr/local/bin/claudechan-cli')
      out.push(path.join(home, '.local', 'bin', 'claudechan-cli'))
    }
  }
  return out
}

async function resolveCli(): Promise<string | undefined> {
  for (const p of candidatePaths()) {
    try {
      if (p && fs.existsSync(p)) return p
    } catch {
      /* 忽略不可访问路径 */
    }
  }
  const picked = await vscode.window.showWarningMessage(
    '没有找到 ClaudeChan CLI。请选择 ClaudeChanCLI.bat / claudechan-cli 的路径。',
    '选择路径',
    '取消',
  )
  if (picked !== '选择路径') return undefined
  const file = await vscode.window.showOpenDialog({
    canSelectMany: false,
    openLabel: '选择 CLI',
    filters: isWin() ? { 可执行: ['bat', 'cmd', 'exe'] } : { 可执行: ['sh', ''] },
  })
  if (!file || !file.length) return undefined
  const chosen = file[0].fsPath
  await vscode.workspace.getConfiguration(CONFIG).update('cliPath', chosen, vscode.ConfigurationTarget.Global)
  return chosen
}

/** 路径含空格时用双引号包裹（Windows cmd 与 POSIX sh 都接受）。 */
function quote(s: string): string {
  return /\s/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
}

interface RunResult {
  code: number
  stdout: string
  stderr: string
}

function runCli(cli: string, args: string[], token?: vscode.CancellationToken): Promise<RunResult> {
  return new Promise((resolve, reject) => {
    const cmd = [quote(cli), ...args.map(quote)].join(' ')
    output.appendLine(`\n$ ${cmd}`)
    const child = cp.spawn(cmd, {
      shell: true,
      windowsHide: true,
      env: { ...process.env, PYTHONIOENCODING: 'utf-8' },
    })
    let stdout = ''
    let stderr = ''
    child.stdout?.on('data', (b: Buffer) => {
      stdout += b.toString('utf8')
    })
    child.stderr?.on('data', (b: Buffer) => {
      stderr += b.toString('utf8')
    })
    child.on('error', reject)
    child.on('close', (code) => {
      if (stdout) output.appendLine(stdout.length > 8000 ? stdout.slice(0, 8000) + '\n…（已截断）' : stdout)
      if (stderr) output.appendLine(stderr)
      resolve({ code: code ?? 0, stdout, stderr })
    })
    token?.onCancellationRequested(() => {
      try {
        child.kill()
      } catch {
        /* ignore */
      }
    })
  })
}

// ==================== 审计报告类型（与 CLI JSON 对齐） ====================

interface AuditEvidence {
  cls: string
  snippet: string
}
interface AuditFinding {
  rule: string
  severity: 'critical' | 'high' | 'medium' | 'low' | 'info'
  category: string
  title: string
  detail: string
  remediation: string
  count: number
  evidence: AuditEvidence[]
}
interface AuditReport {
  ok: boolean
  target: string
  path?: string
  score: number
  grade: string
  durationMs: number
  stats: { classes: number; strings: number }
  summary: Record<string, number>
  findings: AuditFinding[]
  libraries: { name: string; prefix: string; classes: number }[]
  warnings: string[]
}

// ==================== 目标选择 ====================

async function pickTarget(uri?: vscode.Uri): Promise<string | undefined> {
  if (uri && uri.scheme === 'file') return uri.fsPath
  const active = vscode.window.activeTextEditor?.document.uri
  if (active && active.scheme === 'file' && PACK_EXT.test(active.fsPath)) return active.fsPath
  const files = await vscode.window.showOpenDialog({
    canSelectMany: false,
    openLabel: '选择要审计的包',
    filters: {
      'Java / Android 包': ['jar', 'war', 'ear', 'aar', 'apk', 'dex', 'zip', 'class'],
      全部文件: ['*'],
    },
  })
  return files && files.length ? files[0].fsPath : undefined
}

// ==================== 命令：安全审计 ====================

async function audit(uri?: vscode.Uri) {
  const cli = await resolveCli()
  if (!cli) return
  const target = await pickTarget(uri)
  if (!target) return

  await vscode.window.withProgress(
    { location: vscode.ProgressLocation.Notification, title: `ClaudeChan 正在审计 ${path.basename(target)}…`, cancellable: true },
    async (_progress, token) => {
      const r = await runCli(cli, ['--audit', target], token)
      if (r.code !== 0 && !r.stdout.trim().startsWith('{')) {
        vscode.window.showErrorMessage(`审计失败：${r.stderr.trim() || '未知错误'}`)
        return
      }
      let report: AuditReport
      try {
        report = JSON.parse(r.stdout) as AuditReport
      } catch {
        vscode.window.showErrorMessage('审计输出无法解析为 JSON，请查看输出面板')
        output.show(true)
        return
      }
      showReport(report)
      applyDiagnostics(report, target)
    },
  )
}

async function auditCurrent() {
  const editor = vscode.window.activeTextEditor
  if (!editor) {
    vscode.window.showInformationMessage('请先打开一个 jar / apk / dex 文件')
    return
  }
  await audit(editor.document.uri)
}

/** 把高危项写进「问题」面板，便于和既有检查流程合并。 */
function applyDiagnostics(report: AuditReport, target: string) {
  const level = cfg('auditFailOn', 'off')
  if (level === 'off' || !diagCollection) return
  const rank: Record<string, number> = { critical: 0, high: 1, medium: 2, low: 3, info: 4 }
  const threshold = rank[level] ?? 0
  const diags: vscode.Diagnostic[] = []
  for (const f of report.findings) {
    if ((rank[f.severity] ?? 9) > threshold) continue
    const d = new vscode.Diagnostic(
      new vscode.Range(0, 0, 0, 0),
      `[${f.severity}] ${f.title}（${f.count} 处）：${f.remediation}`,
      f.severity === 'critical' || f.severity === 'high'
        ? vscode.DiagnosticSeverity.Error
        : vscode.DiagnosticSeverity.Warning,
    )
    d.source = 'ClaudeChan'
    d.code = f.rule
    diags.push(d)
  }
  // jar 这类非文本文件也能挂诊断，用户点问题列表可直接看到包名
  diagCollection.set(vscode.Uri.file(target), diags)
}

// ==================== 报告 WebView ====================

function esc(s: unknown): string {
  return String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

function showReport(report: AuditReport) {
  const panel = vscode.window.createWebviewPanel(
    'claudechanAudit',
    `安全审计 · ${path.basename(report.target)}`,
    vscode.ViewColumn.Beside,
    { enableScripts: true, retainContextWhenHidden: true },
  )
  panel.webview.html = renderHtml(report)

  panel.webview.onDidReceiveMessage(async (msg: { type?: string; text?: string; rule?: string }) => {
    if (msg?.type === 'copy' && msg.text) {
      await vscode.env.clipboard.writeText(msg.text)
      vscode.window.showInformationMessage('已复制到剪贴板')
    } else if (msg?.type === 'save' && msg.text) {
      const dest = await vscode.window.showSaveDialog({
        saveLabel: '保存审计报告',
        filters: { Markdown: ['md'], JSON: ['json'] },
        defaultUri: vscode.Uri.file(
          path.join(
            vscode.workspace.workspaceFolders?.[0]?.uri.fsPath || '',
            `audit-${path.basename(report.target).replace(/\.[^.]+$/, '')}.md`,
          ),
        ),
      })
      if (dest) {
        await fs.promises.writeFile(dest.fsPath, msg.text, 'utf8')
        vscode.window.showInformationMessage('报告已保存：' + dest.fsPath)
      }
    } else if (msg?.type === 'rerun') {
      const target = report.path || report.target
      panel.dispose()
      await audit(vscode.Uri.file(target))
    }
  })
}

function renderHtml(r: AuditReport): string {
  const sevs = [
    { k: 'critical', label: '严重' },
    { k: 'high', label: '高危' },
    { k: 'medium', label: '中危' },
    { k: 'low', label: '低危' },
    { k: 'info', label: '提示' },
  ]
  const total = sevs.reduce((n, s) => n + (r.summary[s.k] || 0), 0)
  const R = 52
  const CIRC = 2 * Math.PI * R
  const dash = (CIRC * Math.max(0, Math.min(100, r.score))) / 100
  const gradeColor =
    r.grade === 'A' || r.grade === 'B' ? 'var(--vscode-charts-green, #4caf50)'
      : r.grade === 'C' ? 'var(--vscode-charts-yellow, #e6a23c)'
        : 'var(--vscode-charts-red, #f14c4c)'

  const findings = r.findings
    .map(
      (f) => `
    <details class="finding sev-${esc(f.severity)}" ${f.severity === 'critical' ? 'open' : ''}>
      <summary>
        <span class="dot"></span>
        <span class="ftitle">${esc(f.title)}</span>
        <span class="fcount">×${f.count}</span>
        <code class="frule">${esc(f.rule)}</code>
      </summary>
      <div class="fbody">
        <p class="fdetail">${esc(f.detail)}</p>
        ${
          f.evidence.length
            ? `<div class="ev">${f.evidence
                .map(
                  (e) => `<div class="evrow"><span class="evcls">${esc(e.cls)}</span><code>${esc(e.snippet)}</code></div>`,
                )
                .join('')}${
                f.count > f.evidence.length
                  ? `<div class="evmore">… 另有 ${f.count - f.evidence.length} 处</div>`
                  : ''
              }</div>`
            : ''
        }
        <div class="fix"><b>修复建议</b>${esc(f.remediation)}</div>
      </div>
    </details>`,
    )
    .join('')

  const libs = r.libraries.length
    ? `<h3>第三方依赖（${r.libraries.length}）</h3><div class="libs">${r.libraries
        .slice(0, 20)
        .map((l) => `<span class="lib">${esc(l.name)} <i>${l.classes}</i></span>`)
        .join('')}</div>`
    : ''

  const empty = total === 0
    ? `<div class="empty">未发现需要关注的问题，保持这个状态 ✅</div>`
    : ''

  return `<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8" />
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline';" />
<style>
  :root { color-scheme: light dark; }
  body {
    font-family: var(--vscode-font-family, system-ui, sans-serif);
    color: var(--vscode-foreground);
    background: var(--vscode-editor-background);
    padding: 18px 22px 40px; font-size: 13px; line-height: 1.6;
  }
  h1 { font-size: 17px; margin: 0 0 4px; }
  .sub { color: var(--vscode-descriptionForeground); font-size: 12px; margin-bottom: 16px; }
  .top { display: flex; gap: 20px; align-items: center; padding: 14px 16px;
         border: 1px solid var(--vscode-panel-border); border-radius: 10px;
         background: var(--vscode-editorWidget-background); }
  .gauge { position: relative; width: 112px; height: 112px; flex: none; }
  .gauge svg { transform: rotate(-90deg); }
  .gauge .track { fill: none; stroke: var(--vscode-panel-border); stroke-width: 9; }
  .gauge .bar { fill: none; stroke-width: 9; stroke-linecap: round; }
  .gauge .txt { position: absolute; inset: 0; display: flex; flex-direction: column;
                align-items: center; justify-content: center; }
  .gauge .num { font-size: 28px; font-weight: 700; line-height: 1; }
  .gauge .lvl { font-size: 11px; color: var(--vscode-descriptionForeground); }
  .grid { flex: 1; display: grid; grid-template-columns: repeat(5, 1fr); gap: 8px; }
  .cell { text-align: center; padding: 9px 2px; border-radius: 8px;
          border: 1px solid var(--vscode-panel-border); }
  .cell b { display: block; font-size: 19px; line-height: 1.2; }
  .cell span { font-size: 11px; color: var(--vscode-descriptionForeground); }
  .cell.critical b { color: var(--vscode-charts-red, #f14c4c); }
  .cell.high b { color: var(--vscode-charts-orange, #d18616); }
  .cell.medium b { color: var(--vscode-charts-yellow, #e6a23c); }
  .cell.low b, .cell.info b { color: var(--vscode-descriptionForeground); }
  .finding { border: 1px solid var(--vscode-panel-border); border-left: 3px solid var(--vscode-descriptionForeground);
             border-radius: 8px; margin: 8px 0; background: var(--vscode-editorWidget-background); }
  .finding.sev-critical { border-left-color: var(--vscode-charts-red, #f14c4c); }
  .finding.sev-high { border-left-color: var(--vscode-charts-orange, #d18616); }
  .finding.sev-medium { border-left-color: var(--vscode-charts-yellow, #e6a23c); }
  .finding summary { display: flex; align-items: center; gap: 8px; padding: 9px 12px;
                     cursor: pointer; list-style: none; }
  .finding summary::-webkit-details-marker { display: none; }
  .dot { width: 7px; height: 7px; border-radius: 50%; background: var(--vscode-descriptionForeground); flex: none; }
  .sev-critical .dot { background: var(--vscode-charts-red, #f14c4c); }
  .sev-high .dot { background: var(--vscode-charts-orange, #d18616); }
  .sev-medium .dot { background: var(--vscode-charts-yellow, #e6a23c); }
  .ftitle { font-weight: 600; }
  .fcount { font-size: 11px; padding: 0 6px; border-radius: 9px;
            background: var(--vscode-badge-background); color: var(--vscode-badge-foreground); }
  .frule { margin-left: auto; font-size: 10px; color: var(--vscode-descriptionForeground);
           font-family: var(--vscode-editor-font-family, monospace); }
  .fbody { padding: 0 12px 12px 27px; }
  .fdetail { margin: 0 0 8px; }
  .ev { background: var(--vscode-textCodeBlock-background); border-radius: 6px;
        padding: 8px 10px; margin-bottom: 8px; }
  .evrow { display: flex; gap: 8px; font-size: 11.5px; padding: 2px 0; }
  .evcls { color: var(--vscode-textLink-foreground); flex: none; max-width: 42%;
           overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .evrow code { font-family: var(--vscode-editor-font-family, monospace);
                overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .evmore { font-size: 11px; color: var(--vscode-descriptionForeground); padding-top: 4px; }
  .fix { background: var(--vscode-textBlockQuote-background); border-left: 3px solid var(--vscode-textLink-foreground);
         padding: 8px 10px; border-radius: 4px; font-size: 12px; }
  .fix b { margin-right: 6px; }
  h3 { font-size: 12px; color: var(--vscode-descriptionForeground); margin: 18px 0 6px; font-weight: 600; }
  .libs { display: flex; flex-wrap: wrap; gap: 6px; }
  .lib { font-size: 11px; padding: 2px 7px; border-radius: 10px;
         background: var(--vscode-badge-background); color: var(--vscode-badge-foreground); }
  .lib i { opacity: .7; font-style: normal; }
  .empty { padding: 28px; text-align: center; color: var(--vscode-descriptionForeground); }
  .actions { position: fixed; right: 22px; bottom: 16px; display: flex; gap: 8px; }
  button { font: inherit; font-size: 12px; padding: 6px 12px; border-radius: 6px; cursor: pointer;
           color: var(--vscode-button-foreground); background: var(--vscode-button-background); border: none; }
  button.sec { color: var(--vscode-button-secondaryForeground); background: var(--vscode-button-secondaryBackground); }
  button:hover { filter: brightness(1.1); }
</style></head>
<body>
  <h1>安全审计 · ${esc(r.target)}</h1>
  <div class="sub">${r.stats.classes} 个类 · ${r.stats.strings} 条字符串常量 · 耗时 ${r.durationMs} ms</div>

  <div class="top">
    <div class="gauge">
      <svg width="112" height="112" viewBox="0 0 120 120">
        <circle class="track" cx="60" cy="60" r="${R}"></circle>
        <circle class="bar" cx="60" cy="60" r="${R}" stroke="${gradeColor}"
                stroke-dasharray="${dash} ${CIRC}"></circle>
      </svg>
      <div class="txt"><span class="num" style="color:${gradeColor}">${r.score}</span>
        <span class="lvl">等级 ${esc(r.grade)}</span></div>
    </div>
    <div class="grid">
      ${sevs
        .map(
          (s) =>
            `<div class="cell ${s.k}"><b>${r.summary[s.k] || 0}</b><span>${s.label}</span></div>`,
        )
        .join('')}
    </div>
  </div>

  ${empty}
  ${findings}
  ${libs}
  ${r.warnings?.length ? `<h3>扫描告警</h3><div class="sub">${esc(r.warnings.join('；'))}</div>` : ''}

  <div class="actions">
    <button class="sec" onclick="send('rerun')">重新扫描</button>
    <button class="sec" onclick="send('copyAi')">复制 AI 提示词</button>
    <button onclick="send('save')">导出报告</button>
  </div>

<script>
  const vscode = acquireVsCodeApi();
  const REPORT = ${JSON.stringify(JSON.stringify(r))};
  function md() {
    const r = JSON.parse(REPORT);
    const lines = [];
    lines.push('# 安全审计报告 · ' + r.target);
    lines.push('');
    lines.push('- 风险评分：**' + r.score + ' / 100**（等级 ' + r.grade + '）');
    lines.push('- 扫描范围：' + r.stats.classes + ' 个类 / ' + r.stats.strings + ' 条字符串常量');
    lines.push('');
    for (const f of r.findings) {
      lines.push('## [' + f.severity + '] ' + f.title + '（' + f.count + ' 处）');
      lines.push('');
      lines.push(f.detail);
      lines.push('');
      for (const e of f.evidence) lines.push('- ' + e.cls + ' → ' + e.snippet);
      lines.push('');
      lines.push('**修复建议**：' + f.remediation);
      lines.push('');
    }
    lines.push('> 静态扫描仅用于定位「值得人工复核」的位置，敏感值已脱敏。');
    return lines.join('\\n');
  }
  function send(type) {
    if (type === 'copyAi') {
      const r = JSON.parse(REPORT);
      const head = '你是 Java/Android 安全审计专家。下面是对「' + r.target + '」的静态审计报告（评分 '
        + r.score + '/100）。请判断真实风险与误报、给出优先修复顺序，并对高危项给出具体修复代码。\\n\\n';
      vscode.postMessage({ type: 'copy', text: head + md() });
      return;
    }
    if (type === 'save') { vscode.postMessage({ type: 'save', text: md() }); return; }
    vscode.postMessage({ type });
  }
</script>
</body></html>`
}

// ==================== 命令：反编译 / 解读 / 搜索 ====================

async function decompile(uri?: vscode.Uri) {
  const cli = await resolveCli()
  if (!cli) return
  const target = await pickTarget(uri)
  if (!target) return
  const base = path.basename(target).replace(/\.[^.]+$/, '')
  const wsRoot = vscode.workspace.workspaceFolders?.[0]?.uri.fsPath
  const defaultDir = wsRoot ? path.join(wsRoot, `${base}-src`) : path.join(path.dirname(target), `${base}-src`)
  const outDir = await vscode.window.showInputBox({
    prompt: '反编译输出目录',
    value: defaultDir,
    valueSelection: [defaultDir.length, defaultDir.length],
  })
  if (!outDir) return

  await vscode.window.withProgress(
    { location: vscode.ProgressLocation.Notification, title: `ClaudeChan 正在反编译 ${base}…`, cancellable: true },
    async (_p, token) => {
      const r = await runCli(cli, ['--decompile', target, '-o', outDir], token)
      if (r.code !== 0) {
        vscode.window.showErrorMessage('反编译失败：' + (r.stderr.trim() || '请查看输出面板'))
        output.show(true)
        return
      }
      const pick = await vscode.window.showInformationMessage(
        `反编译完成：${outDir}`,
        '在工作区打开',
        '打开文件夹',
      )
      if (pick === '在工作区打开') {
        await vscode.commands.executeCommand('vscode.openFolder', vscode.Uri.file(outDir), {
          forceNewWindow: false,
        })
      } else if (pick === '打开文件夹') {
        await vscode.env.openExternal(vscode.Uri.file(outDir))
      }
    },
  )
}

async function explain(uri?: vscode.Uri) {
  const cli = await resolveCli()
  if (!cli) return
  const target = await pickTarget(uri)
  if (!target) return
  const cls = await vscode.window.showInputBox({
    prompt: '要解读的类（com.foo.Bar 或 com/foo/Bar）',
    placeHolder: 'com.example.demo.Demo',
  })
  if (!cls) return
  await vscode.window.withProgress(
    { location: vscode.ProgressLocation.Notification, title: `ClaudeChan 正在解读 ${cls}…`, cancellable: true },
    async (_p, token) => {
      const r = await runCli(cli, ['--explain', target, cls], token)
      output.clear()
      output.appendLine(r.stdout || r.stderr)
      output.show(true)
    },
  )
}

async function search(uri?: vscode.Uri) {
  const cli = await resolveCli()
  if (!cli) return
  const target = await pickTarget(uri)
  if (!target) return
  const kw = await vscode.window.showInputBox({ prompt: '要搜索的关键字 / 正则片段' })
  if (!kw) return
  await vscode.window.withProgress(
    { location: vscode.ProgressLocation.Notification, title: 'ClaudeChan 正在搜索…', cancellable: true },
    async (_p, token) => {
      const r = await runCli(cli, ['--search', target, kw], token)
      output.clear()
      output.appendLine(r.stdout || r.stderr)
      output.show(true)
    },
  )
}

async function openGui(uri?: vscode.Uri) {
  const target = uri?.fsPath || (await pickTarget())
  const configured = cfg('guiPath', '')
  let gui = configured
  if (!gui) {
    const home = process.env.USERPROFILE || process.env.HOME || ''
    const guesses = isWin()
      ? [
          path.join(home, 'AppData', 'Local', 'Programs', 'ClaudeChan', 'ClaudeChan.exe'),
          path.join(home, 'AppData', 'Local', 'Programs', 'claude-chan-decompiler', 'ClaudeChan.exe'),
        ]
      : ['/Applications/ClaudeChan.app']
    gui = guesses.find((p) => {
      try {
        return fs.existsSync(p)
      } catch {
        return false
      }
    }) || ''
  }
  if (!gui) {
    const pick = await vscode.window.showWarningMessage('没有找到桌面端程序，请手动指定。', '选择路径')
    if (pick !== '选择路径') return
    const f = await vscode.window.showOpenDialog({ canSelectMany: false, openLabel: '选择 ClaudeChan 可执行文件' })
    if (!f || !f.length) return
    gui = f[0].fsPath
    await vscode.workspace.getConfiguration(CONFIG).update('guiPath', gui, vscode.ConfigurationTarget.Global)
  }
  const args = target ? [target] : []
  cp.spawn(quote(gui), args.map(quote), { shell: true, detached: true, stdio: 'ignore' }).unref()
}

async function pickCli() {
  const f = await vscode.window.showOpenDialog({
    canSelectMany: false,
    openLabel: '选择 ClaudeChan CLI',
    filters: isWin() ? { 可执行: ['bat', 'cmd', 'exe'] } : { 可执行: ['sh', ''] },
  })
  if (!f || !f.length) return
  await vscode.workspace.getConfiguration(CONFIG).update('cliPath', f[0].fsPath, vscode.ConfigurationTarget.Global)
  vscode.window.showInformationMessage('已设置 CLI 路径：' + f[0].fsPath)
  refreshStatus()
}

// ==================== 状态栏 ====================

function refreshStatus() {
  const found = candidatePaths().find((p) => {
    try {
      return !!p && fs.existsSync(p)
    } catch {
      return false
    }
  })
  if (found) {
    statusItem.text = '$(shield) ClaudeChan'
    statusItem.tooltip = `ClaudeChan CLI 就绪\n${found}\n点击运行安全审计`
    statusItem.command = 'claudechan.audit'
    statusItem.color = undefined
  } else {
    statusItem.text = '$(warning) ClaudeChan 未配置'
    statusItem.tooltip = '没有找到 CLI，点击选择路径'
    statusItem.command = 'claudechan.pickCli'
    statusItem.color = new vscode.ThemeColor('statusBarItem.warningForeground')
  }
  statusItem.show()
}

// ==================== 激活 ====================

export function activate(context: vscode.ExtensionContext) {
  output = vscode.window.createOutputChannel('ClaudeChan')
  statusItem = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Left, 90)
  diagCollection = vscode.languages.createDiagnosticCollection('claudechan')
  context.subscriptions.push(output, statusItem, diagCollection)

  const reg = (id: string, fn: (uri?: vscode.Uri) => unknown) =>
    context.subscriptions.push(
      vscode.commands.registerCommand(id, async (uri?: vscode.Uri) => {
        try {
          await fn(uri)
        } catch (e) {
          const msg = e instanceof Error ? e.message : String(e)
          output.appendLine(`[error] ${id}: ${msg}`)
          vscode.window.showErrorMessage(`ClaudeChan 执行失败：${msg}`)
        }
      }),
    )

  reg('claudechan.audit', audit)
  reg('claudechan.auditCurrent', auditCurrent)
  reg('claudechan.decompile', decompile)
  reg('claudechan.explain', explain)
  reg('claudechan.search', search)
  reg('claudechan.openGui', openGui)
  reg('claudechan.pickCli', pickCli)

  refreshStatus()
  context.subscriptions.push(
    vscode.workspace.onDidChangeConfiguration((e) => {
      if (e.affectsConfiguration(CONFIG)) refreshStatus()
    }),
  )

  // 可选：打开包文件时自动审计
  context.subscriptions.push(
    vscode.workspace.onDidOpenTextDocument((doc) => {
      if (!cfg('autoAuditOnOpen', false)) return
      if (doc.uri.scheme === 'file' && PACK_EXT.test(doc.uri.fsPath)) void audit(doc.uri)
    }),
  )
}

export function deactivate() {
  diagCollection?.dispose()
  diagCollection = undefined
}
