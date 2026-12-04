# -*- coding: utf-8 -*-
r"""
v3.8.0 wxr 2026-12-04：给 Main.java 加 --serve 模式（Vue 前端用的纯后端启动）。

【用途】
Electron 主进程用内置 JRE 拉起 "java -jar ClaudeChan.jar --serve"，
不弹 Swing 界面，只起本地 HTTP 桥接服务，并在 stdout 打印一行：
    CC_API port=17860 token=xxxx
Electron 解析这行拿到基址与令牌。

【要点】
- --serve 模式绕过单实例锁（Electron 侧自己保证只起一个）
- 不进入 Swing 初始化（setupUi / Splash）
- 端口默认 0 = 自动探测；可用 --port=N 指定
- 启动后阻塞主线程，直到进程被杀
"""
import io
import os
import sys

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
P = os.path.join(BASE, 'src', 'cn', 'wxr', 'decompiler', 'Main.java')


def read(p):
    return io.open(p, encoding='utf-8').read()


def write(p, s):
    io.open(p, 'w', encoding='utf-8').write(s)


def rep(s, old, new, tag):
    if s.count(old) != 1:
        print('FAIL[%s] count=%d' % (tag, s.count(old)))
        sys.exit(2)
    print('OK ' + tag)
    return s.replace(old, new, 1)


s = read(P)

# 1) Opts 增加 serve/port/appDir 字段
s = rep(s,
"""        boolean menuShot;
        boolean comboShot;""",
"""        boolean menuShot;
        boolean comboShot;
        // v3.8.0 wxr：--serve 模式（Vue 前端用，只起 HTTP 桥接服务不开 Swing）
        boolean serve;
        int servePort;""",
'optFields')

# 2) 参数解析
s = rep(s,
"""            else if ("--exit-after-shot".equals(a)) o.exitAfterShot = true;""",
"""            else if ("--exit-after-shot".equals(a)) o.exitAfterShot = true;
            else if ("--serve".equals(a)) o.serve = true;
            else if (a.startsWith("--port=")) {
                try { o.servePort = Integer.parseInt(a.substring(7).trim()); } catch (Exception ignored) { }
            }""",
'optParse')

# 3) serve 模式提前返回（放在 Cli.handles 之后、Opts 解析之后）
s = rep(s,
"""        final Opts opts = parse(args);
        final boolean isolated =""",
"""        final Opts opts = parse(args);
        // v3.8.0 wxr：--serve 模式 —— 只起 HTTP 桥接服务，不进 Swing
        if (opts.serve) {
            runServe(opts);
            return;
        }
        final boolean isolated =""",
'serveBranch')

# 4) runServe 方法
s = rep(s,
"""    private static void setupUi() {""",
"""    /**
     * v3.8.0 wxr 2026-12-04：--serve 模式 —— 启动本地 HTTP 桥接服务（Vue 前端对接）。
     *
     * 启动成功后向 stdout 打印一行约定格式，供 Electron 主进程解析：
     *     CC_API port=<端口> token=<令牌>
     */
    private static void runServe(Opts opts) {
        cn.wxr.decompiler.core.http.LocalApiServer server =
                new cn.wxr.decompiler.core.http.LocalApiServer(opts.servePort);
        cn.wxr.decompiler.core.http.ApiRoutes routes =
                new cn.wxr.decompiler.core.http.ApiRoutes(server);
        routes.register();
        try {
            server.start();
        } catch (Exception e) {
            System.err.println("CC_API_FAIL " + e.getMessage());
            System.exit(2);
            return;
        }
        System.out.println("CC_API port=" + server.port() + " token=" + server.token());
        System.out.flush();
        // 阻塞主线程，保持服务存活
        Object lock = new Object();
        synchronized (lock) {
            try {
                lock.wait();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        server.stop();
    }

    private static void setupUi() {""",
'runServe')

write(P, s)
print('patched Main.java')
