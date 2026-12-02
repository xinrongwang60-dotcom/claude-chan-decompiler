package cn.wxr.decompiler;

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
        int tab = -1;
        boolean demo;
        boolean dark;
        boolean splash;
        boolean nofx;
        boolean replaceDlg;
        boolean histDlg;
        boolean menuShot;
        boolean comboShot;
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
            else if ("--theme".equals(a) && i + 1 < args.length) o.theme = args[++i];
            else if ("--switch-theme".equals(a) && i + 1 < args.length) o.switchTheme = args[++i];
            else if ("--tab".equals(a) && i + 1 < args.length) {
                try { o.tab = Integer.parseInt(args[++i]); } catch (Exception ignored) { }
            }
            else if ("--demo".equals(a)) o.demo = true;
            else if ("--dark".equals(a)) o.dark = true;
            else if ("--splash".equals(a)) o.splash = true;
            else if ("--nofx".equals(a)) o.nofx = true;
            else if ("--replacedlg".equals(a)) o.replaceDlg = true;
            else if ("--histdlg".equals(a)) o.histDlg = true;
            else if ("--menu-shot".equals(a)) o.menuShot = true;
            else if ("--combo-shot".equals(a)) o.comboShot = true;
            else if ("--menu-index".equals(a) && i + 1 < args.length) {
                try { o.menuIndex = Integer.parseInt(args[++i]); } catch (Exception ignored) { }
            }
            else if ("--exit-after-shot".equals(a)) o.exitAfterShot = true;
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
        final Opts opts = parse(args);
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
                    System.err.println("主题加载失败: " + e.getMessage());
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
        setupUi();
        final Runnable showApp = new Runnable() {
            public void run() {
                MainFrame frame = new MainFrame();
                frame.setVisible(true);
                if (opts.tab >= 0) frame.selectLeftTab(opts.tab);
                if (opts.open != null) frame.openInput(new File(opts.open));
                if (opts.select != null) frame.selectByName(opts.select);
                else if (opts.demo) frame.selectFirstClass();
                if (opts.export != null) frame.exportToDirAfterOpen(new File(opts.export), true);
                if (opts.refs != null) frame.refsAfterOpen(opts.refs);
                if (opts.replaceDlg) frame.openReplaceAfterOpen();
                if (opts.histDlg) frame.openHistoryAfterOpen();
                if (opts.shot != null && opts.switchTheme == null && !opts.menuShot) frame.captureScreenshot(opts.shot, opts.exitAfterShot);
                if (opts.menuShot) frame.openViewMenuForShot(opts.menuIndex, opts.shot, opts.exitAfterShot);
                if (opts.comboShot) frame.openComboForShot(opts.shot, opts.exitAfterShot);
                if (opts.switchTheme != null) frame.switchThemeAfterOpen(opts.switchTheme, opts.shot, opts.exitAfterShot);
            }
        };
        boolean useSplash = opts.splash || (args.length == 0 && !opts.nofx && !java.awt.GraphicsEnvironment.isHeadless());
        if (useSplash) cn.wxr.decompiler.ui.Splash.show(showApp);
        else SwingUtilities.invokeLater(showApp);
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
