/**
 * Main —— 程序入口与启动参数解析
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler;

import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.ui.MainFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Font;
import java.io.File;

public class Main {

    /** 启动参数（用持有类承载，便于解析与反编译重建） */
    static final class Opts {
        String open;
        String shot;
        String select;
        String export;
        String where;
        String refs;
        String theme;
        String switchTheme;
        String mapping;
        String findText;
        boolean newDlg;
        String mappingTestFile;
        String mappingTestTrace;
        String mappingLookupClass;
        String mappingLookupWord;
        String lookup;
        String axml;
        String apkInfo;
        String apkDialog;
        String probe;
        String diffA;
        String diffB;
        String gradleDir;
        boolean depsDlg;
        int themeClick = -1;
        int tab = -1;
        boolean demo;
        boolean dark;
        boolean splash;
        boolean nofx;
        boolean replaceDlg;
        boolean histDlg;
        boolean retraceDlg;
        boolean menuShot;
        boolean comboShot;
        // v3.8.0 wxr：--serve 模式（Vue 前端用，只起 HTTP 桥接服务不开 Swing）
        boolean serve;
        int servePort;
        int menuIndex = 2;
        boolean exitAfterShot;
    }

    private static Opts parse(String[] args) {
        Opts o = new Opts();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if ("--open".equals(a) && i + 1 < args.length) o.open = args[++i];
            else if ("--screenshot".equals(a) && i + 1 < args.length) o.shot = args[++i];
            else if ("--select".equals(a) && i + 1 < args.length) o.select = args[++i];
            else if ("--export".equals(a) && i + 1 < args.length) o.export = args[++i];
            else if ("--diag".equals(a) && i + 1 < args.length) o.where = args[++i];
            else if ("--refs".equals(a) && i + 1 < args.length) o.refs = args[++i];
            else if ("--lookup".equals(a) && i + 1 < args.length) o.lookup = args[++i];
            else if ("--axml".equals(a) && i + 1 < args.length) o.axml = args[++i];
            else if ("--apk-info".equals(a) && i + 1 < args.length) o.apkInfo = args[++i];
            else if ("--apkinfo-dlg".equals(a) && i + 1 < args.length) o.apkDialog = args[++i];
            else if ("--probe".equals(a) && i + 1 < args.length) o.probe = args[++i];
            else if ("--diff-dlg".equals(a) && i + 2 < args.length) {
                o.diffA = args[++i];
                o.diffB = args[++i];
            }
            else if ("--deps-dlg".equals(a)) o.depsDlg = true;
            else if ("--gradle-export".equals(a) && i + 1 < args.length) o.gradleDir = args[++i];
            else if ("--click-theme".equals(a) && i + 1 < args.length) {
                try { o.themeClick = Integer.parseInt(args[++i]); } catch (Exception ignored) { }
            }
            else if ("--theme".equals(a) && i + 1 < args.length) o.theme = args[++i];
            else if ("--switch-theme".equals(a) && i + 1 < args.length) o.switchTheme = args[++i];
            else if ("--mapping".equals(a) && i + 1 < args.length) o.mapping = args[++i];
            else if ("--find".equals(a) && i + 1 < args.length) o.findText = args[++i];
            else if ("--newdlg".equals(a)) o.newDlg = true;
            else if ("--mapping-test".equals(a) && i + 2 < args.length) {
                o.mappingTestFile = args[++i];
                o.mappingTestTrace = args[++i];
            }
            else if ("--mapping-lookup".equals(a) && i + 3 < args.length) {
                o.mappingTestFile = args[++i];
                o.mappingLookupClass = args[++i];
                o.mappingLookupWord = args[++i];
            }
            else if ("--tab".equals(a) && i + 1 < args.length) {
                try { o.tab = Integer.parseInt(args[++i]); } catch (Exception ignored) { }
            }
            else if ("--demo".equals(a)) o.demo = true;
            else if ("--dark".equals(a)) o.dark = true;
            else if ("--splash".equals(a)) o.splash = true;
            else if ("--nofx".equals(a)) o.nofx = true;
            else if ("--replacedlg".equals(a)) o.replaceDlg = true;
            else if ("--histdlg".equals(a)) o.histDlg = true;
            else if ("--retracedlg".equals(a)) o.retraceDlg = true;
            else if ("--menu-shot".equals(a)) o.menuShot = true;
            else if ("--combo-shot".equals(a)) o.comboShot = true;
            else if ("--menu-index".equals(a) && i + 1 < args.length) {
                try { o.menuIndex = Integer.parseInt(args[++i]); } catch (Exception ignored) { }
            }
            else if ("--exit-after-shot".equals(a)) o.exitAfterShot = true;
            else if ("--serve".equals(a)) o.serve = true;
            else if (a.startsWith("--port=")) {
                try { o.servePort = Integer.parseInt(a.substring(7).trim()); } catch (Exception ignored) { }
            }
            else {
                String low = a.toLowerCase();
                if (low.endsWith(".class") || low.endsWith(".jar") || low.endsWith(".war")
                        || low.endsWith(".ear") || low.endsWith(".zip")
                        || low.endsWith(".apk") || low.endsWith(".dex")) o.open = a;
            }
        }
        return o;
    }

    public static void main(String[] args) {
        if (cn.wxr.decompiler.core.Cli.handles(args)) {
            System.exit(cn.wxr.decompiler.core.Cli.run(args));
        }
        final Opts opts = parse(args);
        // v3.8.0 wxr：--serve 模式 —— 只起 HTTP 桥接服务，不进 Swing
        if (opts.serve) {
            runServe(opts);
            return;
        }
        final boolean isolated = opts.where != null || opts.mappingTestFile != null
                || opts.mappingLookupWord != null || opts.shot != null
                || opts.axml != null || opts.apkInfo != null || opts.apkDialog != null
                || opts.probe != null || opts.diffA != null || opts.depsDlg
                || opts.gradleDir != null || opts.themeClick >= 0 || opts.findText != null || opts.newDlg;
        if (!isolated && !cn.wxr.decompiler.core.SingleInstance.acquire()) {
            boolean sent = false;
            if (opts.open != null) {
                cn.wxr.decompiler.core.SingleInstance.sendToPrimary(new File(opts.open));
                sent = true;
            } else {
                for (String a : args) {
                    File f = new File(a);
                    if (f.isFile()) {
                        cn.wxr.decompiler.core.SingleInstance.sendToPrimary(f);
                        sent = true;
                    }
                }
            }
            if (!sent) cn.wxr.decompiler.core.SingleInstance.sendToPrimary(null);
            System.exit(0);
        }
        if (opts.where != null) {
            try {
                cn.wxr.decompiler.core.Config c = cn.wxr.decompiler.core.Config.get();
                StringBuilder sb = new StringBuilder();
                sb.append("appDir=").append(c.appDir).append('\n');
                sb.append("engineJava=").append(c.engineJava).append('\n');
                sb.append("fernflowerJar=").append(c.fernflowerJar).append('\n');
                sb.append("cfrJar=").append(c.cfrJar).append('\n');
                sb.append("dex2jarJar=").append(c.dex2jarJar).append('\n');
                sb.append("java.home=").append(System.getProperty("java.home")).append('\n');
                sb.append("codeSource=").append(Main.class.getProtectionDomain().getCodeSource().getLocation()).append('\n');
                java.io.FileOutputStream fos = new java.io.FileOutputStream(opts.where);
                fos.write(sb.toString().getBytes("UTF-8"));
                fos.close();
            } catch (Exception ignored) {
            }
            System.exit(0);
        }
        if (opts.dark) {
            cn.wxr.decompiler.core.Config.get().codeDark = true;
            cn.wxr.decompiler.core.Config.get().theme = "coral-dark";
        }
        if (opts.theme != null) {
            if (opts.theme.startsWith("@")) {
                try {
                    cn.wxr.decompiler.ui.ThemeManager.Palette tp =
                            cn.wxr.decompiler.ui.ThemeManager.fromIdeaTheme(new File(opts.theme.substring(1)));
                    cn.wxr.decompiler.ui.ThemeManager.setOverride(tp);
                    cn.wxr.decompiler.core.Config.get().codeDark = tp.dark;
                } catch (Exception e) {
                    System.err.println(I18n.t("Main.s581") + e.getMessage());
                    System.exit(2);
                }
            } else {
                cn.wxr.decompiler.core.Config.get().theme = opts.theme;
                cn.wxr.decompiler.core.Config.get().codeDark =
                        cn.wxr.decompiler.ui.ThemeManager.resolve(opts.theme).dark;
            }
        }
        for (String a : args) {
            if ("--list-themes".equals(a)) {
                for (cn.wxr.decompiler.ui.ThemeManager.Palette p : cn.wxr.decompiler.ui.ThemeManager.allThemes())
                    System.out.println(p.id + "\t" + p.name + (p.dark ? "\tdark" : "\tlight"));
                System.exit(0);
            }
        }
        if (opts.probe != null) {
            try {
                File f = new File(opts.probe);
                long t0 = System.currentTimeMillis();
                cn.wxr.decompiler.core.Project p =
                        cn.wxr.decompiler.core.Project.open(f, null);
                long t1 = System.currentTimeMillis();
                String txt = null;
                String rel = p.relFiles().isEmpty() ? null : p.relFiles().get(0);
                if (rel != null) txt = cn.wxr.decompiler.core.TextLoader.readText(
                        p.fileInUnpacked(rel), 2L * 1024 * 1024);
                long t2 = System.currentTimeMillis();
                System.out.println("PROBE file=" + f.getName() + " openMs=" + (t1 - t0)
                        + " textMs=" + (t2 - t1) + " text="
                        + (txt == null ? "BINARY" : "len" + txt.length()));
                System.exit(0);
            } catch (Exception e) {
                System.err.println("PROBE_FAIL " + e.getMessage());
                System.exit(2);
            }
        }
        if (opts.apkInfo != null) {
            cn.wxr.decompiler.core.ApkInfo info =
                    cn.wxr.decompiler.core.ApkInfo.parse(new File(opts.apkInfo));
            System.out.print(info.brief());
            System.exit(info.error.isEmpty() ? 0 : 2);
        }
        if (opts.axml != null) {
            cn.wxr.decompiler.core.ApkInfo info =
                    cn.wxr.decompiler.core.ApkInfo.parse(new File(opts.axml));
            if (!info.error.isEmpty()) {
                System.err.println("AXML_FAIL " + info.error);
                System.exit(2);
            }
            System.out.println(info.manifestXml);
            System.exit(0);
        }
        if (opts.mappingLookupWord != null) {
            try {
                cn.wxr.decompiler.core.MappingFile mf =
                        cn.wxr.decompiler.core.MappingFile.parse(new File(opts.mappingTestFile));
                String ctx = "-".equals(opts.mappingLookupClass) ? null : opts.mappingLookupClass;
                System.out.println(mf.describeLookup(opts.mappingLookupWord, ctx));
                System.exit(0);
            } catch (Exception e) {
                System.err.println("MAPPING_LOOKUP_FAIL " + e.getMessage());
                System.exit(2);
            }
        }
        if (opts.mappingTestFile != null) {
            try {
                cn.wxr.decompiler.core.MappingFile mf =
                        cn.wxr.decompiler.core.MappingFile.parse(new File(opts.mappingTestFile));
                byte[] raw = java.nio.file.Files.readAllBytes(new File(opts.mappingTestTrace).toPath());
                String trace = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
                System.out.println(mf.retrace(trace));
                System.out.println("MAPPING_TEST_OK classes=" + mf.classCount
                        + " methods=" + mf.methodCount + " fields=" + mf.fieldCount);
                System.exit(0);
            } catch (Exception e) {
                System.err.println("MAPPING_TEST_FAIL " + e.getMessage());
                System.exit(2);
            }
        }
        setupUi();
        final Runnable showApp = new Runnable() {
            public void run() {
                final MainFrame frame = new MainFrame();
                frame.setVisible(true);
                // v3.7.0 wxr 2026-12-04：启动后台检查更新（低风险版，只检查/只提示，不碰本地文件）
                // 截图/诊断等自动化场景跳过，避免弹窗干扰截图
                if (opts.shot == null && opts.switchTheme == null && !opts.menuShot
                        && opts.findText == null && !opts.newDlg && !opts.comboShot) {
                    frame.checkUpdateAsync(false);
                }
                if (!isolated) {
                    cn.wxr.decompiler.core.SingleInstance.startListener(
                            new cn.wxr.decompiler.core.SingleInstance.RequestHandler() {
                                public void onRequest(final File file) {
                                    SwingUtilities.invokeLater(new Runnable() {
                                        public void run() {
                                            if (file != null) frame.openInput(file);
                                            frame.activateWindow();
                                        }
                                    });
                                }
                            });
                }
                if (opts.tab >= 0) frame.selectLeftTab(opts.tab);
                if (opts.open != null) frame.openInput(new File(opts.open));
                if (opts.retraceDlg) frame.openRetraceAfterOpen(opts.mapping);
                else if (opts.mapping != null) frame.loadMappingAfterOpen(new File(opts.mapping));
                if (opts.apkDialog != null) frame.openApkInfoAfterOpen(new File(opts.apkDialog));
                if (opts.select != null) frame.selectByName(opts.select);
                else if (opts.demo) frame.selectFirstClass();
                if (opts.lookup != null) frame.lookupAfterOpen(opts.lookup);
                if (opts.diffA != null) frame.openDiffDialogAfterOpen(new File(opts.diffA), new File(opts.diffB));
                if (opts.depsDlg) frame.openDepsDialogAfterOpen();
                if (opts.gradleDir != null) frame.exportGradleAfterOpen(new File(opts.gradleDir), true);
                if (opts.export != null) frame.exportToDirAfterOpen(new File(opts.export), true);
                if (opts.refs != null) frame.refsAfterOpen(opts.refs);
                if (opts.replaceDlg) frame.openReplaceAfterOpen();
                if (opts.histDlg) frame.openHistoryAfterOpen();
                if (opts.shot != null && opts.switchTheme == null && !opts.menuShot
                        && opts.findText == null && !opts.newDlg) frame.captureScreenshot(opts.shot, opts.exitAfterShot);
                if (opts.findText != null) frame.findBarForShot(opts.findText, opts.shot, opts.exitAfterShot);
                if (opts.newDlg) frame.newFileDialogForShot(opts.shot, opts.exitAfterShot);
                if (opts.menuShot) frame.openViewMenuForShot(opts.menuIndex, opts.shot, opts.exitAfterShot);
                if (opts.comboShot) frame.openComboForShot(opts.shot, opts.exitAfterShot);
                if (opts.themeClick >= 0) frame.clickThemeMenuForShot(opts.themeClick, opts.shot, opts.exitAfterShot);
                if (opts.switchTheme != null) frame.switchThemeAfterOpen(opts.switchTheme, opts.shot, opts.exitAfterShot);
            }
        };
        boolean useSplash = opts.splash || (args.length == 0 && !opts.nofx && !java.awt.GraphicsEnvironment.isHeadless());
        if (useSplash) cn.wxr.decompiler.ui.Splash.show(showApp);
        else SwingUtilities.invokeLater(showApp);
    }

    /**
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

    private static void setupUi() {
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        cn.wxr.decompiler.ui.ThemeManager.applyStartup();
        Font base = new Font("Microsoft YaHei UI", Font.PLAIN, 13);
        for (Object k : UIManager.getLookAndFeelDefaults().keySet()) {
            if (k != null && k.toString().toLowerCase().endsWith("font")) UIManager.put(k, base);
        }
    }
}
