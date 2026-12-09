/**
 * prettier.config.mjs —— 前端代码格式化约定（v3.17.2）
 *
 * 参数刻意贴着仓库既有风格取值，避免引入后产生一次几万行的纯格式 diff：
 *  - 不加分号：现有代码全部是无分号风格
 *  - 单引号：现有代码统一单引号
 *  - 2 空格缩进、LF 行尾（跨平台一致）
 *  - printWidth 120：模板里有不少长属性行，收太紧会大面积换行
 *
 * 与 ESLint 的分工：
 *   ESLint 管「对不对」——未使用变量、computed 误用、重复 case；
 *   Prettier 只管「好不好看」——换行、引号、缩进。
 * 两者职责不重叠，因此不需要 eslint-config-prettier 去关规则。
 *
 * @type {import('prettier').Config}
 */
export default {
  semi: false,
  singleQuote: true,
  printWidth: 120,
  tabWidth: 2,
  useTabs: false,
  trailingComma: 'all',
  arrowParens: 'always',
  endOfLine: 'lf',
  vueIndentScriptAndStyle: false,
  htmlWhitespaceSensitivity: 'ignore',
}
