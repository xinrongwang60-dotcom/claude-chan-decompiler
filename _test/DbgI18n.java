import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.I18n;

public class DbgI18n {
    public static void main(String[] a) throws Exception {
        Config.get().uiLanguage = "zh";
        I18n.reload();
        System.out.println("lang=" + I18n.lang());
        System.out.println("appDir=" + Config.get().appDir);
        System.out.println("s390=[" + I18n.t("CodeView.s390") + "]");
        System.out.println("s387=[" + I18n.t("CodeView.s387") + "]");
        System.out.println("joined=[" + I18n.t("CodeView.s390") + 2 + I18n.t("CodeView.s387") + "]");
        System.out.println("eq=" + (I18n.t("CodeView.s390") + 2 + I18n.t("CodeView.s387")).equals("替换 2 处"));
    }
}
