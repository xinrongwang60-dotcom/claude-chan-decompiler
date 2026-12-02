# Claude 大小姐反编译工坊

面向 Java / Android 的中文反编译桌面工具，Swing 界面，开箱即用。

![启动界面](docs/images/splash.png)

![桌面图标](docs/images/desktop-icon.png)

## 功能

- 支持格式：class / jar / war / ear / zip / apk / dex / 文件夹 / 任意普通文件
- 文本格式：java / xml / json / yml / properties / sql / js / css / html / md / bat / sh / log 等自动识别与语法高亮
- 源码/文本可直接编辑：Ctrl+S 保存、另存为、撤销/重做、未保存标记与关闭提示
- 新建文件（Ctrl+N）：多种类型模板，Java 自动推断 package；jar/apk 写入解包缓存
- 当前文件查找替换条（Ctrl+F / Ctrl+H），F3 跳转、Ctrl+G 跳行；全局替换 Ctrl+Shift+H
- 二进制文件十六进制预览；中文文件名 / GBK / UTF-16 编码兼容
- Fernflower / CFR / jadx 三引擎反编译（jadx 可选），JDK8 可运行
- 全文搜索：正则、忽略大小写、模糊关键字、模糊文件名、按类型过滤
- 查找引用、大纲导航、按包/类导出源码
- 查找替换：预览 diff、自动快照、改动历史一键还原
- ProGuard / R8 mapping.txt 反混淆：混淆堆栈还原、代码区查询原始类/方法/字段名
- APK 信息：AndroidManifest 权限/组件、解码 XML、v1/v2/v3 签名证书、resources.arsc 摘要
- 双版本对比：新增/删除类、方法/字段签名、字符串常量差异，可导出报告
- 依赖与调用图：包依赖、类引用、入口方法调用链，支持导出 DOT
- 导出 Gradle 工程骨架：普通 Java / Android，按 import 推断常见依赖
- 书签与搜索历史（跨会话）、备注、搜索结果保存
- 命令行批处理：`ClaudeChanCLI.bat --decompile` / `--diff` / `--deps` / `--gradle`
- 自绘菜单与下拉框，4 套主题，支持导入 IntelliJ IDEA 主题
- 单 exe 启动，支持拖拽打开；默认单实例，重复打开会在现有窗口载入

## 使用

- 双击 `ClaudeChan.exe` 启动
- 文件或文件夹直接拖进窗口
- 完整操作见 `使用说明.md`

本仓库仅包含源码。
