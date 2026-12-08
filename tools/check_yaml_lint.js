/**
 * check_yaml_lint.js —— YAML 缩进识别与语法诊断回归（v3.10.4）
 * 由 tools/selfcheck.py 的静态门禁调用；不依赖 runner，只需本机 node。
 */
const fs = require('fs')
const path = require('path')
const ts = require(path.join(__dirname, '..', 'web', 'node_modules', 'typescript'))

const src = fs.readFileSync(path.join(__dirname, '..', 'web', 'src', 'utils', 'yamlLint.ts'), 'utf8')
const js = ts.transpileModule(src, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
}).outputText
const mod = { exports: {} }
new Function('exports', 'module', js)(mod.exports, mod)
const { detectIndent, lintYaml } = mod.exports

let pass = 0
let fail = 0
function check(name, ok, detail) {
  if (ok) { pass++; return }
  fail++
  console.log('FAIL ' + name + (detail ? ': ' + detail : ''))
}
function has(ds, text, severity) {
  return ds.some((d) => d.message.includes(text) && (!severity || d.severity === severity))
}

const two = detectIndent('a:\n  b: 1\n    c: 2\n')
check('识别 2 空格缩进', two.width === 2 && two.style === 'space', JSON.stringify(two))
const four = detectIndent('a:\n    b: 1\n')
check('识别 4 空格缩进', four.width === 4 && four.style === 'space', JSON.stringify(four))
const tabbed = detectIndent('\tb: 1\n')
check('识别 Tab 缩进', tabbed.style === 'tab', JSON.stringify(tabbed))

const tabDiag = lintYaml('\tkey: value\n')
check('Tab 缩进报错', has(tabDiag, 'Tab 缩进', 'error'), JSON.stringify(tabDiag))

const noSpace = lintYaml('key:value\n')
check('冒号缺空格提醒', has(noSpace, '冒号后建议留一个空格', 'warning'), JSON.stringify(noSpace))

const odd = lintYaml('a:\n   b: 1\n', 2)
check('非倍数缩进提醒', has(odd, '缩进应为 2 的倍数', 'warning'), JSON.stringify(odd))

const dup = lintYaml('name: one\nname: two\n')
check('重复 key 提醒', has(dup, '重复的键', 'warning'), JSON.stringify(dup))

const quote = lintYaml('title: "未闭合\n')
check('引号未闭合报错', has(quote, '双引号未闭合', 'error'), JSON.stringify(quote))

const flow = lintYaml('list: [1, 2\n')
check('流式括号未闭合提醒', has(flow, '未闭合', 'warning'), JSON.stringify(flow))

const valid = lintYaml('server:\n  port: 8080\nfeatures:\n  - sniff\n  - highlight\n')
check('合法 YAML 零错误', valid.filter((d) => d.severity === 'error' || d.severity === 'warning').length === 0,
  JSON.stringify(valid))

console.log('yamlLint: ' + pass + ' passed, ' + fail + ' failed')
if (fail > 0) process.exit(1)
