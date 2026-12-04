/**
 * ApkInfo —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 汇总 APK 的 manifest / 签名 / 资源表信息，供 CLI 与 APK 信息对话框使用 */
public final class ApkInfo {

    public static final class Component {
        public final String type;
        public final String name;
        public final String exported;
        public final String permission;

        Component(String type, String name, String exported, String permission) {
            this.type = type;
            this.name = name;
            this.exported = exported;
            this.permission = permission;
        }
    }

    public final File apk;
    public String packageName = "";
    public String versionName = "";
    public String versionCode = "";
    public String minSdk = "";
    public String targetSdk = "";
    public String appLabel = "";
    public final List<String> permissions = new ArrayList<String>();
    public final List<String> features = new ArrayList<String>();
    public final List<Component> components = new ArrayList<Component>();
    public final ApkSignature.Result signature;
    public String arscSummary = "";
    public String manifestXml = "";
    public String error = "";

    private ApkInfo(File apk) {
        this.apk = apk;
        this.signature = ApkSignature.read(apk);
    }

    public static ApkInfo parse(File apk) {
        ApkInfo info = new ApkInfo(apk);
        try {
            info.doParse();
        } catch (Exception e) {
            info.error = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        return info;
    }

    private void doParse() throws IOException {
        ZipFile zip = new ZipFile(apk);
        try {
            ZipEntry me = zip.getEntry("AndroidManifest.xml");
            if (me == null) throw new IOException("APK 内没有 AndroidManifest.xml");
            InputStream in = zip.getInputStream(me);
            byte[] mf;
            try {
                mf = readAll(in, 32 * 1024 * 1024);
            } finally {
                in.close();
            }
            AxmlDecoder.Element root = AxmlDecoder.decode(mf);
            manifestXml = AxmlDecoder.toXml(root);
            packageName = nz(root.attr("package"));
            versionCode = nz(root.attr("android:versionCode"));
            versionName = nz(root.attr("android:versionName"));
            for (AxmlDecoder.Element c : root.children) {
                String tag = c.name;
                if ("uses-sdk".equals(tag)) {
                    minSdk = nz(c.attr("android:minSdkVersion"));
                    targetSdk = nz(c.attr("android:targetSdkVersion"));
                } else if ("uses-permission".equals(tag) || "uses-permission-sdk-23".equals(tag)) {
                    String p = c.attr("android:name");
                    if (p != null && !p.isEmpty() && !permissions.contains(p)) permissions.add(p);
                } else if ("uses-feature".equals(tag)) {
                    String f = c.attr("android:name");
                    String req = c.attr("android:required");
                    if (f != null && !f.isEmpty()) features.add(f + ("false".equals(req) ? "（可选）" : ""));
                } else if ("application".equals(tag)) {
                    appLabel = nz(c.attr("android:label"));
                    for (AxmlDecoder.Element cc : c.children) {
                        String t = cc.name;
                        if ("activity".equals(t) || "activity-alias".equals(t)
                                || "service".equals(t) || "receiver".equals(t)
                                || "provider".equals(t)) {
                            components.add(new Component(
                                    "activity-alias".equals(t) ? "activity" : t,
                                    normalize(cc.attr("android:name")),
                                    nz(cc.attr("android:exported")),
                                    nz(cc.attr("android:permission"))));
                        }
                    }
                }
            }
            ZipEntry arsc = zip.getEntry("resources.arsc");
            if (arsc != null) {
                InputStream ai = zip.getInputStream(arsc);
                try {
                    byte[] ad = readAll(ai, 64 * 1024 * 1024);
                    arscSummary = ArscDecoder.summarize(ad);
                } catch (Exception e) {
                    arscSummary = "资源表解析失败: " + e.getMessage();
                } finally {
                    ai.close();
                }
            } else {
                arscSummary = "APK 内没有 resources.arsc";
            }
        } finally {
            zip.close();
        }
    }

    private String normalize(String name) {
        if (name == null || name.isEmpty()) return "";
        if (name.startsWith(".")) return packageName + name;
        if (name.indexOf('.') < 0) return packageName + "." + name;
        return name;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    public List<Component> components(String type) {
        List<Component> r = new ArrayList<Component>();
        for (Component c : components)
            if (c.type.equals(type)) r.add(c);
        return r;
    }

    /** 给命令行用的 ASCII 键值摘要 */
    public String brief() {
        StringBuilder b = new StringBuilder();
        b.append("APK ").append(apk.getAbsolutePath()).append('\n');
        if (!error.isEmpty()) {
            b.append("ERROR ").append(error).append('\n');
            return b.toString();
        }
        b.append("PACKAGE ").append(packageName).append('\n');
        b.append("VERSION_CODE ").append(versionCode).append('\n');
        b.append("VERSION_NAME ").append(versionName).append('\n');
        b.append("MIN_SDK ").append(minSdk).append('\n');
        b.append("TARGET_SDK ").append(targetSdk).append('\n');
        b.append("PERMISSIONS ").append(permissions.size()).append('\n');
        b.append("ACTIVITIES ").append(components("activity").size()).append('\n');
        b.append("SERVICES ").append(components("service").size()).append('\n');
        b.append("RECEIVERS ").append(components("receiver").size()).append('\n');
        b.append("PROVIDERS ").append(components("provider").size()).append('\n');
        b.append("FEATURES ").append(features.size()).append('\n');
        b.append("SIGN_V1 ").append(signature.v1).append('\n');
        b.append("SIGN_V2 ").append(signature.v2).append('\n');
        b.append("SIGN_V3 ").append(signature.v3).append('\n');
        b.append("CERTS ").append(signature.certs.size()).append('\n');
        return b.toString();
    }

    /** 给对话框/日志用的中文摘要 */
    public String summary() {
        StringBuilder b = new StringBuilder();
        b.append("APK：").append(apk.getAbsolutePath()).append('\n');
        if (!error.isEmpty()) {
            b.append("解析失败：").append(error).append('\n');
            return b.toString();
        }
        b.append("包名：").append(packageName).append('\n');
        b.append("版本：").append(versionName.isEmpty() ? "?" : versionName)
                .append("（versionCode ").append(versionCode.isEmpty() ? "?" : versionCode).append("）\n");
        b.append("SDK：min ").append(minSdk.isEmpty() ? "?" : minSdk)
                .append(" / target ").append(targetSdk.isEmpty() ? "?" : targetSdk).append('\n');
        if (!appLabel.isEmpty()) b.append("应用名：").append(appLabel).append('\n');
        b.append("签名：").append(signature.schemes())
                .append("，证书 ").append(signature.certs.size()).append(" 张\n\n");

        b.append("权限（").append(permissions.size()).append("）：\n");
        for (String p : permissions) b.append("  ").append(p).append('\n');
        if (permissions.isEmpty()) b.append("  （无）\n");

        appendComponents(b, "activity", "Activity");
        appendComponents(b, "service", "Service");
        appendComponents(b, "receiver", "Receiver");
        appendComponents(b, "provider", "Provider");

        if (!features.isEmpty()) {
            b.append("\nuses-feature（").append(features.size()).append("）：\n");
            for (String f : features) b.append("  ").append(f).append('\n');
        }
        b.append('\n').append(arscSummary);
        return b.toString();
    }

    private void appendComponents(StringBuilder b, String type, String label) {
        List<Component> list = components(type);
        b.append('\n').append(label).append("（").append(list.size()).append("）：\n");
        if (list.isEmpty()) {
            b.append("  （无）\n");
            return;
        }
        for (Component c : list) {
            b.append("  ").append(c.name);
            if (!c.exported.isEmpty()) b.append("  exported=").append(c.exported);
            if (!c.permission.isEmpty()) b.append("  permission=").append(c.permission);
            b.append('\n');
        }
    }

    public String signatureText() {
        StringBuilder b = new StringBuilder();
        b.append("签名方案：").append(signature.schemes()).append("\n\n");
        if (signature.certs.isEmpty()) {
            b.append("未解析到 v1 证书（可能只有 v2/v3 签名，或未签名）。\n");
            return b.toString();
        }
        int i = 1;
        for (ApkSignature.CertInfo c : signature.certs) {
            b.append("证书 ").append(i++).append("：\n");
            b.append("  Subject：").append(c.subject).append('\n');
            b.append("  Issuer ：").append(c.issuer).append('\n');
            b.append("  Serial ：").append(c.serial).append('\n');
            b.append("  有效期 ：").append(c.notBefore).append(" ~ ").append(c.notAfter).append('\n');
            b.append("  SHA-1  ：").append(c.sha1).append('\n');
            b.append("  SHA-256：").append(c.sha256).append("\n\n");
        }
        return b.toString();
    }

    public static byte[] readAll(File f, int max) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            return readAll(in, max);
        } finally {
            in.close();
        }
    }

    public static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        int total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) throw new IOException("文件超过上限 " + max + " 字节");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
