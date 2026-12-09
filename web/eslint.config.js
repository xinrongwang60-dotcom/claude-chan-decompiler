/**
 * eslint.config.js —— 前端代码规范（v3.16.0，ESLint 9 flat config）
 *
 * 起步策略：以官方推荐规则为基线，重点拦「真会出问题」的项
 * （未定义变量、未使用变量、debugger、重复 case、错误的 await 等），
 * 不追求零警告，避免一引入就几百条报错导致没人用。
 */
import js from '@eslint/js'
import tseslint from 'typescript-eslint'
import pluginVue from 'eslint-plugin-vue'
import globals from 'globals'

export default [
  {
    ignores: [
      'dist/**',
      'release/**',
      'node_modules/**',
      'runtime/**',
      'runtime_jre/**',
      'electron/**',
      '*.config.ts',
    ],
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  ...pluginVue.configs['flat/recommended'],
  {
    files: ['**/*.{ts,vue}'],
    languageOptions: {
      globals: {
        ...globals.browser,
        ...globals.es2022,
      },
    },
    rules: {
      // 起步阶段放宽：大量历史代码未用显式类型，先不卡类型风格
      '@typescript-eslint/no-explicit-any': 'off',
      '@typescript-eslint/no-unused-vars': ['warn', { argsIgnorePattern: '^_', varsIgnorePattern: '^_' }],
      // 这些是真问题，保持 error
      'no-debugger': 'error',
      'no-duplicate-case': 'error',
      'no-unreachable': 'error',
      // TS 文件里类型标注（如 EventListener）由 vue-tsc 负责校验，
      // ESLint 的 no-undef 不认 TS 类型会误报，官方也建议 TS 项目关闭它。
      'no-undef': 'off',
      // Vue 多词组件名在既有代码里大量存在，先关掉
      'vue/multi-word-component-names': 'off',
      // 允许单文件组件里单行多属性
      'vue/max-attributes-per-line': 'off',
      'vue/singleline-html-element-content-newline': 'off',
      'vue/html-self-closing': 'off',
      'vue/html-indent': 'off',
      'vue/html-closing-bracket-newline': 'off',
      'vue/attributes-order': 'off',
      // 格式类规则太啰嗦（单行标签换行），起步阶段不强制
      'vue/multiline-html-element-content-newline': 'off',
      'vue/singleline-html-element-content-newline': 'off',
    },
  },
  {
    // .vue 的 <script lang="ts"> 需要 vue-eslint-parser 外层 + TS parser 内层
    files: ['**/*.vue'],
    languageOptions: {
      parserOptions: {
        parser: tseslint.parser,
        extraFileExtensions: ['.vue'],
        sourceType: 'module',
      },
    },
  },
]
