import cn.wxr.decompiler.ui.ThemeManager;

import java.io.File;

public class ThemeCheck {
    public static void main(String[] args) throws Exception {
        for (ThemeManager.Palette p : ThemeManager.builtins()) print(p);
        if (args.length > 0) {
            ThemeManager.Palette p = ThemeManager.fromIdeaTheme(new File(args[0]));
            print(p);
            if (args.length > 1 && "save".equals(args[1])) {
                ThemeManager.saveCustom(p);
                System.out.println("saved to " + new File(ThemeManager.themeDir(), p.id + ".properties"));
                for (ThemeManager.Palette q : ThemeManager.allThemes()) print(q);
            }
        }
    }

    private static void print(ThemeManager.Palette p) {
        System.out.println(p.id + " | " + p.name + " | dark=" + p.dark
                + " | bg=" + ThemeManager.hex(p.bg)
                + " surface=" + ThemeManager.hex(p.surface)
                + " text=" + ThemeManager.hex(p.text)
                + " accent=" + ThemeManager.hex(p.accent)
                + " editor=" + ThemeManager.hex(p.editorBg));
    }
}
