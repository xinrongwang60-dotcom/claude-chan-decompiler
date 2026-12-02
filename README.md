# Claude 大小姐反编译工坊

中文 Java 反编译桌面工具（Swing，JDK8 可运行）：打开 class / jar / war / ear / zip / apk / dex，浏览包结构、反编译源码、全文搜索/查找引用、查找替换与改动历史、多主题。

## 功能

- 双反编译引擎：Fernflower（IDEA java-decompiler.jar，需 Java 21+）、CFR（JDK8+）
- apk/dex：dex2jar 转 class 后反编译，APK 资源同时可浏览
- 中文文件名 / GBK / UTF-16 编码兼容
- 全文搜索：正则、忽略大小写、模糊关键字、模糊文件名、按类/方法/字段/字符串/注释过滤
- 查找引用、按包/类导出源码、大纲导航
- 查找替换（Ctrl+H）：预览 diff、自动快照、历史还原
- 界面：自绘菜单/下拉、4 套主题、导入 IntelliJ IDEA `.theme.json` 配色
- 单 exe 启动器（Launch4j stub），源码可二次改造

## 构建

要求：JDK8（`D:\jdk8\jdk8u512-b09` 或改 `build.bat` 里的路径）、Python 3 + Pillow（仅 exe 打包/图标）。

```bat
build.bat          :: 编译并打包 dist\ClaudeChan.jar
build-exe.bat      :: 需要原版 jd-gui.exe 作为 Launch4j 引导器，产出 dist\ClaudeChan.exe
```

运行时依赖（本仓库**不包含**，放到 `lib\`）：

- `lib\cfr-bcv.jar` — CFR 反编译器
- `lib\dex2jar-bcv.jar` — dex2jar（从 Bytecode Viewer 提取）
- Fernflower 内核由 `引擎设置` 指向本机 IDEA 的 `java-decompiler.jar`

导入 IDEA 主题、图标生成脚本见 `tools\` 与 `使用说明.md`。

## 目录

```
src\cn\wxr\decompiler\   core / engine / ui 源码
tools\                   exe 打包、图标生成、IDEA 主题解析辅助脚本
build.bat / build-exe.bat
使用说明.md              完整使用文档
任务-反编译工具.md        开发进度记录
```

第三方内核与打包产物不在此仓库：见 `.gitignore`。重新分发第三方 jar / exe 前请自行确认其许可证。
