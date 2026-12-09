package cn.wxr.decompiler.core;

import java.util.ArrayList;
import java.util.List;

/**
 * AxmlDecoderTest —— Android 二进制 XML 解码冒烟测试（v3.17.2）
 *
 * 为什么补这个测试：APK 的 AndroidManifest.xml 是二进制 XML，解码错一位就会
 * 得到错乱的包名/权限列表，而"签名/权限/导出组件"这些安全结论全靠它。
 * 这个类 252 行、大量位移运算，此前零测试。
 *
 * 覆盖重点：
 *  - 字符串池 → 元素名 / 属性名 / 属性值 的正确还原
 *  - android 命名空间属性必须还原成 `android:xxx`
 *  - 属性值类型：字符串 / 十进制整数 / 布尔
 *  - 嵌套层级与 children 顺序
 *  - toXml 输出：XML 声明、根节点 xmlns、特殊字符转义
 *  - 非法输入（null / 过短 / 魔数不对）必须抛 IOException
 */
public final class AxmlDecoderTest {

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

    private static void throwsIo(String name, byte[] input) {
        boolean threw = false;
        try {
            AxmlDecoder.decode(input);
        } catch (java.io.IOException e) {
            threw = true;
        } catch (Exception e) {
            threw = false;
        }
        check(name, threw);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== AxmlDecoderTest ==");

        byte[] raw = AxmlFixture.build(AxmlFixture.sampleManifest());
        check("生成字节流非空", raw.length > 100);

        // ---------- 1) 解码结构 ----------
        AxmlDecoder.Element root = AxmlDecoder.decode(raw);
        eq("根元素名", root.name, "manifest");
        eq("根属性 package", root.attr("package"), "com.demo.app");
        eq("android 命名空间整数", root.attr("android:versionCode"), "7");
        eq("android 命名空间字符串", root.attr("android:versionName"), "1.2.3");
        eq("不存在的属性为 null", root.attr("android:nope"), null);

        eq("子元素数量", root.children.size(), 5);

        AxmlDecoder.Element sdk = root.children.get(0);
        eq("第 1 个子元素", sdk.name, "uses-sdk");
        eq("minSdkVersion", sdk.attr("android:minSdkVersion"), "21");
        eq("targetSdkVersion", sdk.attr("android:targetSdkVersion"), "33");

        AxmlDecoder.Element perm1 = root.children.get(1);
        eq("uses-permission 名", perm1.attr("android:name"), "android.permission.INTERNET");
        AxmlDecoder.Element perm2 = root.children.get(2);
        eq("第二个权限", perm2.attr("android:name"), "android.permission.CAMERA");

        AxmlDecoder.Element feat = root.children.get(3);
        eq("uses-feature", feat.attr("android:name"), "android.hardware.camera");
        eq("布尔 false", feat.attr("android:required"), "false");

        // ---------- 2) 三层嵌套 ----------
        AxmlDecoder.Element app = root.children.get(4);
        eq("application 名", app.name, "application");
        eq("application label", app.attr("android:label"), "Demo App");
        eq("application 子元素数", app.children.size(), 3);

        AxmlDecoder.Element act = app.children.get(0);
        eq("activity 名", act.name, "activity");
        eq("activity android:name", act.attr("android:name"), ".MainActivity");
        eq("布尔 true", act.attr("android:exported"), "true");
        eq("activity permission", act.attr("android:permission"), "com.demo.PERM");

        AxmlDecoder.Element svc = app.children.get(1);
        eq("service 名", svc.name, "service");
        eq("service exported false", svc.attr("android:exported"), "false");

        AxmlDecoder.Element alias = app.children.get(2);
        eq("activity-alias 名", alias.name, "activity-alias");

        // ---------- 3) toXml ----------
        String xml = AxmlDecoder.toXml(root);
        check("含 XML 声明", xml.startsWith("<?xml version=\"1.0\" encoding=\"utf-8\"?>"));
        check("根节点带 xmlns:android", xml.contains("xmlns:android=\"" + AxmlDecoder.ANDROID_NS + "\""));
        check("含 package 属性", xml.contains("package=\"com.demo.app\""));
        check("含 activity 标签", xml.contains("<activity"));
        check("自闭合空元素", xml.contains("<uses-sdk") && xml.contains("/>"));
        check("含结束标签", xml.contains("</manifest>"));
        // 缩进：子元素比根多两个空格
        check("层级缩进", xml.contains("\n  <uses-sdk") || xml.contains("\n  <uses-sdk"));

        // ---------- 4) 转义 ----------
        AxmlDecoder.Element esc = new AxmlDecoder.Element("x");
        esc.attrs.add(new AxmlDecoder.Attr("a", "1<2&3\"4>5"));
        String escXml = AxmlDecoder.toXml(esc);
        check("转义 <", escXml.contains("&lt;"));
        check("转义 &", escXml.contains("&amp;"));
        check("转义 引号", escXml.contains("&quot;"));
        check("转义 >", escXml.contains("&gt;"));

        // ---------- 5) 非法输入 ----------
        throwsIo("null 抛 IOException", null);
        throwsIo("过短抛 IOException", new byte[]{0x03, 0x00});
        throwsIo("魔数不对抛 IOException", new byte[]{0x09, 0x00, 0x08, 0x00, 0x10, 0x00, 0x00, 0x00, 1, 2, 3, 4});
        // 头正确但没有元素 → 找不到根元素
        throwsIo("无根元素抛 IOException", new byte[]{0x03, 0x00, 0x08, 0x00, 0x08, 0x00, 0x00, 0x00});

        // ---------- 6) 空属性元素（属性数 0） ----------
        byte[] empty = AxmlFixture.build(new AxmlFixture.E("root"));
        AxmlDecoder.Element er = AxmlDecoder.decode(empty);
        eq("空属性根名", er.name, "root");
        eq("空属性数", er.attrs.size(), 0);
        eq("空属性子元素数", er.children.size(), 0);

        System.out.println("  通过 " + passed + " 项，失败 " + failures.size() + " 项");
        if (!failures.isEmpty()) {
            System.out.println("  失败项: " + failures);
            System.exit(1);
        }
        System.out.println("  [PASS] AxmlDecoderTest");
    }
}
