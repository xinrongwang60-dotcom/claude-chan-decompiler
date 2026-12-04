# -*- coding: utf-8 -*-
# wxr 2026-12-04 v3.6.0：给全部源码类补统一开发者注释头（开发者 wxr / 联系邮箱 / 时间 / 功能）
# 幂等：已有邮箱的文件跳过；不改动 Splash/登录动画相关逻辑，只在注释里加联系方式
import io, os, glob, re

BASE = r'D:\wxr-tools\decompiler-cn\src'
MAIL = '2807660832@qq.com'
DATE = '2026-12-04'

# 类名 -> 功能一句话（用于注释头）
FUNC = {
    'Main': '程序入口与启动参数解析',
    'Config': '全局配置与版本常量',
    'EngineOptions': '反编译引擎参数预设与指纹',
    'HexText': '十六进制协议文本识别与转换',
    'SingleInstance': '单实例文件锁与窗口激活请求',
    'TextLoader': '文本文件智能编码探测读取',
    'FormatDetect': '多格式识别（扩展名 + magic bytes）',
    'Project': '归档解包、懒反编译与全文搜索',
    'HistoryStore': '文件历史备份与滚动清理',
    'I18n': '12 语言国际化加载与回退',
    'UserData': '用户数据持久化',
    'AiBridge': 'AI 工具桥协议与调用',
    'AiTools': 'AI 可调用工具集定义',
    'AiChatStore': 'AI 会话本地缓存',
    'Cli': '命令行 AI 友好接口',
    'FernflowerEngine': 'Fernflower 反编译引擎封装',
    'CfrEngine': 'CFR 反编译引擎封装',
    'JadxEngine': 'jadx 反编译引擎封装',
    'BatchParallel': '多引擎批量并行调度',
    'MainFrame': '主窗口：菜单/树/标签/状态栏/工具栏',
    'CodeView': '代码显示区（RSyntaxTextArea 高亮/折叠/查找）',
    'Syntax': '多语言语法模式识别与配色映射',
    'ModernUI': '现代扁平主题与全局字号缩放',
    'ThemeManager': '主题色板管理（昼/夜/导入）',
    'SettingsDialog': '设置中心（外观/字号/历史/编辑器/AI）',
    'EngineDialog': '引擎路径与参数设置对话框',
    'FindReplaceDialog': 'Notepad++ 风格查找替换对话框',
    'AiChatPanel': 'AI 助手停靠面板',
    'Splash': '启动动画（勿改视觉）',
    'ModernMenuUI': '菜单扁平化渲染',
    'ModernComboBoxUI': '下拉框扁平化渲染',
}

changed = 0
for p in sorted(glob.glob(BASE + r'\**\*.java', recursive=True)):
    s = io.open(p, encoding='utf-8').read()
    if MAIL in s[:800]:
        continue
    cls = os.path.splitext(os.path.basename(p))[0]
    func = FUNC.get(cls, '反编译工坊功能组件')
    header = ('/**\n'
              ' * %s —— %s\n'
              ' *\n'
              ' * 开发者：wxr\n'
              ' * 联系邮箱：%s\n'
              ' * 更新时间：%s（v3.6.0）\n'
              ' */\n' % (cls, func, MAIL, DATE))
    # 插在 package 行之前
    idx = s.find('package ')
    assert idx >= 0, p
    s = s[:idx] + header + s[idx:]
    io.open(p, 'w', encoding='utf-8', newline='\n').write(s)
    changed += 1

print('headers added to', changed, 'files')
