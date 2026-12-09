package cn.wxr.decompiler.core;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * ApkInfoTest —— APK 元信息解析冒烟测试（v3.17.2）
 *
 * 为什么补这个测试：ApkInfo 是"这个 APK 要什么权限、有哪些导出组件"的唯一来源，
 * 安全审计与 Gradle 导出都依赖它。它还要在畸形输入下不崩（真实样本里
 * AndroidManifest 缺字段、resources.arsc 损坏都很常见）。
 *
 * 测试用 AxmlFixture 现场生成二进制 Manifest，再塞进临时 zip 当 APK，
 * 因此不依赖仓库里的二进制样本。
 *
 * 覆盖重点：
 *  - package / versionCode / versionName / minSdk / targetSdk / label
 *  - 权限去重、uses-feature 的"（可选）"标注
 *  - 四种组件分类与 activity-alias 归一为 activity
 *  - 组件名 normalize：".X" 与 "X" 补包名，全限定名原样
 *  - resources.arsc 存在 / 缺失 / 损坏三种分支
 *  - 非 zip、缺 Manifest 等错误必须落到 error 字段而不是抛异常
 */
public final class ApkInfoTest {

    private static int passed = 0;
    private static final List<String> failures = new ArrayList<String>();

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else failures.add(name);
    }

    private static void eq(String name, Object actual, Object expected) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("    [x] " + name + " 期望=" + expected + " 实际=" + actual);
        check(name, ok);
    }

    /** 造一个临时 APK（zip）；manifest 为 null 表示不放 AndroidManifest.xml。 */
    private static File makeApk(String name, byte[] manifest, byte[] arsc) throws Exception {
        File f = new File(System.getProperty("java.io.tmpdir"), name);
        ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f));
        try {
            if (manifest != null) {
                z.putNextEntry(new ZipEntry("AndroidManifest.xml"));
                z.write(manifest);
                z.closeEntry();
            }
            if (arsc != null) {
                z.putNextEntry(new ZipEntry("resources.arsc"));
                z.write(arsc);
                z.closeEntry();
            }
            z.putNextEntry(new ZipEntry("classes.dex"));
            z.write(new byte[]{(byte) 0x64, (byte) 0x65, (byte) 0x78, 0x0a, 0x30, 0x33, 0x35, 0x00});
            z.closeEntry();
        } finally {
            z.close();
        }
        f.deleteOnExit();
        return f;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== ApkInfoTest ==");

        byte[] manifest = AxmlFixture.build(AxmlFixture.sampleManifest());

        // ---------- 1) 正常 APK（带 resources.arsc） ----------
        ApkInfo info = ApkInfo.parse(makeApk("cc-apk-ok.apk", manifest, AxmlFixture.minimalArsc()));
        eq("无错误", info.error, "");
        eq("包名", info.packageName, "com.demo.app");
        eq("versionCode", info.versionCode, "7");
        eq("versionName", info.versionName, "1.2.3");
        eq("minSdk", info.minSdk, "21");
        eq("targetSdk", info.targetSdk, "33");
        eq("appLabel", info.appLabel, "Demo App");

        check("manifestXml 非空", info.manifestXml != null && info.manifestXml.contains("<manifest"));
        check("arscSummary 走解析分支", info.arscSummary != null && info.arscSummary.contains("资源表"));

        // 权限：两条不同，去重后仍为 2
        eq("权限数", info.permissions.size(), 2);
        eq("权限 1", info.permissions.get(0), "android.permission.INTERNET");
        eq("权限 2", info.permissions.get(1), "android.permission.CAMERA");

        // uses-feature：required=false 要标注"（可选）"
        eq("feature 数", info.features.size(), 1);
        eq("可选 feature 标注", info.features.get(0), "android.hardware.camera（可选）");

        // 组件分类
        eq("组件总数", info.components.size(), 3);
        List<ApkInfo.Component> acts = info.components("activity");
        eq("activity 数（含 alias）", acts.size(), 2);
        eq("service 数", info.components("service").size(), 1);
        eq("receiver 数", info.components("receiver").size(), 0);
        eq("provider 数", info.components("provider").size(), 0);

        // normalize：".MainActivity" 补成包名全限定
        ApkInfo.Component mainAct = acts.get(0);
        eq("activity 名 normalize", mainAct.name, "com.demo.app.MainActivity");
        eq("activity exported", mainAct.exported, "true");
        eq("activity permission", mainAct.permission, "com.demo.PERM");

        // activity-alias 归一为 activity
        eq("alias 归为 activity", acts.get(1).type, "activity");
        // "Alias" 没有点 → 补包名
        eq("alias 名 normalize", acts.get(1).name, "com.demo.app.Alias");

        ApkInfo.Component svc = info.components("service").get(0);
        eq("service 全限定名原样", svc.name, "com.demo.SyncService");
        eq("service exported false", svc.exported, "false");

        // brief / summary 不能抛异常且要包含关键信息
        check("brief 含包名", info.brief() != null && info.brief().contains("com.demo.app"));
        check("summary 含包名", info.summary() != null && info.summary().contains("com.demo.app"));

        // ---------- 2) 缺 resources.arsc ----------
        ApkInfo noArsc = ApkInfo.parse(makeApk("cc-apk-noarsc.apk", manifest, null));
        eq("缺 arsc 不报错", noArsc.error, "");
        eq("缺 arsc 提示", noArsc.arscSummary, "APK 内没有 resources.arsc");
        eq("缺 arsc 仍能取包名", noArsc.packageName, "com.demo.app");

        // ---------- 3) resources.arsc 损坏 ----------
        ApkInfo badArsc = ApkInfo.parse(makeApk("cc-apk-badarsc.apk", manifest, new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}));
        eq("损坏 arsc 不抛异常", badArsc.error, "");
        check("损坏 arsc 落到提示", badArsc.arscSummary.contains("资源表解析失败"));
        eq("损坏 arsc 仍能取包名", badArsc.packageName, "com.demo.app");

        // ---------- 4) 缺 AndroidManifest.xml ----------
        ApkInfo noMf = ApkInfo.parse(makeApk("cc-apk-nomanifest.apk", null, null));
        check("缺 Manifest 落到 error", noMf.error.contains("AndroidManifest.xml"));
        eq("缺 Manifest 包名为空", noMf.packageName, "");

        // ---------- 5) 根本不是 zip ----------
        File notZip = new File(System.getProperty("java.io.tmpdir"), "cc-apk-notzip.apk");
        FileOutputStream fo = new FileOutputStream(notZip);
        try {
            fo.write("this is not a zip at all".getBytes("UTF-8"));
        } finally {
            fo.close();
        }
        notZip.deleteOnExit();
        ApkInfo bad = ApkInfo.parse(notZip);
        check("非 zip 落到 error", bad.error != null && !bad.error.isEmpty());
        eq("非 zip 组件为空", bad.components.size(), 0);
        eq("非 zip 权限为空", bad.permissions.size(), 0);

        // ---------- 6) 不存在的文件 ----------
        ApkInfo missing = ApkInfo.parse(new File(System.getProperty("java.io.tmpdir"), "cc-apk-missing-xyz.apk"));
        check("不存在文件落到 error", missing.error != null && !missing.error.isEmpty());

        System.out.println("  通过 " + passed + " 项，失败 " + failures.size() + " 项");
        if (!failures.isEmpty()) {
            System.out.println("  失败项: " + failures);
            System.exit(1);
        }
        System.out.println("  [PASS] ApkInfoTest");
    }
}
