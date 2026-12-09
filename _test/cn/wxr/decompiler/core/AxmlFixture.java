package cn.wxr.decompiler.core;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AxmlFixture —— 在测试里现场生成 Android 二进制 XML（AXML）（v3.17.2）
 *
 * 为什么不放一个 .xml 样本进仓库：
 *  - 二进制样本一旦入库就没人看得懂，改不动也审不了；
 *  - 测试自己造数据，边界（空属性 / 多层级 / 特殊字符）随时可加；
 *  - 仓库不用为测试背体积。
 *
 * 生成的字节流严格按 AOSP 的 ResChunk 布局，AxmlDecoder 与 ApkInfo 都拿它当真实输入。
 *
 * 布局：
 *   [文件头 8B: type=0x0003, headerSize=8, size]
 *   [字符串池 0x0001]
 *   [StartElement 0x0102] × N   （嵌套按顺序压栈/出栈）
 *   [EndElement   0x0103] × N
 */
final class AxmlFixture {

    static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    /** 属性值类型（与 AOSP Res_value.dataType 一致） */
    static final int TYPE_STRING = 0x03;
    static final int TYPE_INT_DEC = 0x10;
    static final int TYPE_INT_BOOLEAN = 0x12;

    // ---------- 构建 DSL ----------

    /** 一个待写入的属性 */
    static final class A {
        final String name;
        final boolean androidNs;
        final int type;
        final String strValue;
        final int intValue;

        private A(String name, boolean androidNs, int type, String strValue, int intValue) {
            this.name = name;
            this.androidNs = androidNs;
            this.type = type;
            this.strValue = strValue;
            this.intValue = intValue;
        }

        static A str(String name, String v) {
            return new A(name, false, TYPE_STRING, v, 0);
        }

        static A androidStr(String name, String v) {
            return new A(name, true, TYPE_STRING, v, 0);
        }

        static A androidInt(String name, int v) {
            return new A(name, true, TYPE_INT_DEC, null, v);
        }

        static A androidBool(String name, boolean v) {
            // AOSP 约定：true = 0xFFFFFFFF，false = 0x00000000
            return new A(name, true, TYPE_INT_BOOLEAN, null, v ? -1 : 0);
        }
    }

    /** 一个元素节点 */
    static final class E {
        final String name;
        final List<A> attrs = new ArrayList<A>();
        final List<E> children = new ArrayList<E>();

        E(String name) {
            this.name = name;
        }

        E attr(A a) {
            attrs.add(a);
            return this;
        }

        E child(E c) {
            children.add(c);
            return this;
        }
    }

    private AxmlFixture() {
    }

    // ---------- 生成 ----------

    /** 把元素树编码成 AXML 字节流。 */
    static byte[] build(E root) {
        // 1) 收集所有字符串，保持插入顺序（便于断言索引稳定）
        final List<String> strings = new ArrayList<String>();
        final Map<String, Integer> index = new HashMap<String, Integer>();
        addStr(strings, index, ANDROID_NS);
        collect(root, strings, index);

        byte[] pool = stringPool(strings);

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        writeElements(root, body, index);

        int total = 8 + pool.length + body.size();
        byte[] out = new byte[total];
        // 文件头：RES_XML_TYPE=0x0003, headerSize=8, size=total
        u16(out, 0, 0x0003);
        u16(out, 2, 8);
        i32(out, 4, total);
        System.arraycopy(pool, 0, out, 8, pool.length);
        byte[] b = body.toByteArray();
        System.arraycopy(b, 0, out, 8 + pool.length, b.length);
        return out;
    }

    private static void collect(E e, List<String> strings, Map<String, Integer> index) {
        addStr(strings, index, e.name);
        for (A a : e.attrs) {
            addStr(strings, index, a.name);
            if (a.type == TYPE_STRING && a.strValue != null) addStr(strings, index, a.strValue);
        }
        for (E c : e.children) collect(c, strings, index);
    }

    private static int addStr(List<String> strings, Map<String, Integer> index, String s) {
        Integer i = index.get(s);
        if (i != null) return i;
        int n = strings.size();
        strings.add(s);
        index.put(s, n);
        return n;
    }

    /** UTF-16LE 字符串池（flags=0）。 */
    private static byte[] stringPool(List<String> strings) {
        int count = strings.size();
        int headerSize = 28;
        int offsetsSize = count * 4;

        // 先算数据区
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] offsets = new int[count];
        for (int i = 0; i < count; i++) {
            offsets[i] = data.size();
            String s = strings.get(i);
            int len = s.length();
            // 长度前缀（本测试的字符串都短于 0x7FFF，不写扩展形式）
            data.write(len & 0xFF);
            data.write((len >> 8) & 0xFF);
            for (int k = 0; k < len; k++) {
                char c = s.charAt(k);
                data.write(c & 0xFF);
                data.write((c >> 8) & 0xFF);
            }
            data.write(0);
            data.write(0); // 结束符
            // 4 字节对齐
            while ((data.size() & 3) != 0) data.write(0);
        }
        byte[] dataBytes = data.toByteArray();

        int stringsStart = headerSize + offsetsSize;
        int size = stringsStart + dataBytes.length;
        byte[] out = new byte[size];
        u16(out, 0, 0x0001);
        u16(out, 2, headerSize);
        i32(out, 4, size);
        i32(out, 8, count);
        i32(out, 12, 0);            // styleCount
        i32(out, 16, 0);            // flags：0 = UTF-16
        i32(out, 20, stringsStart);
        i32(out, 24, 0);            // stylesStart
        for (int i = 0; i < count; i++) i32(out, headerSize + i * 4, offsets[i]);
        System.arraycopy(dataBytes, 0, out, stringsStart, dataBytes.length);
        return out;
    }

    private static void writeElements(E e, ByteArrayOutputStream out, Map<String, Integer> index) {
        byte[] start = startElement(e, index);
        out.write(start, 0, start.length);
        for (E c : e.children) writeElements(c, out, index);
        byte[] end = endElement(e, index);
        out.write(end, 0, end.length);
    }

    private static byte[] startElement(E e, Map<String, Integer> index) {
        int n = e.attrs.size();
        int size = 16 + 20 + n * 20;
        byte[] b = new byte[size];
        u16(b, 0, 0x0102);
        u16(b, 2, 16);
        i32(b, 4, size);
        i32(b, 8, 0);          // lineNumber
        i32(b, 12, -1);        // comment
        // attrExt 从 16 开始
        i32(b, 16, -1);        // ns
        i32(b, 20, index.get(e.name));
        u16(b, 24, 20);        // attributeStart
        u16(b, 26, 20);        // attributeSize
        u16(b, 28, n);         // attributeCount
        u16(b, 30, 0);         // idIndex
        u16(b, 32, 0);         // classIndex
        u16(b, 34, 0);         // styleIndex
        int ap = 16 + 20;
        for (A a : e.attrs) {
            i32(b, ap, a.androidNs ? index.get(ANDROID_NS) : -1);
            i32(b, ap + 4, index.get(a.name));
            i32(b, ap + 8, a.type == TYPE_STRING ? index.get(a.strValue) : -1); // rawValue
            u16(b, ap + 12, 8);           // Res_value.size
            b[ap + 14] = 0;               // res0
            b[ap + 15] = (byte) a.type;   // dataType
            i32(b, ap + 16, a.type == TYPE_STRING ? index.get(a.strValue) : a.intValue);
            ap += 20;
        }
        return b;
    }

    private static byte[] endElement(E e, Map<String, Integer> index) {
        byte[] b = new byte[24];
        u16(b, 0, 0x0103);
        u16(b, 2, 16);
        i32(b, 4, 24);
        i32(b, 8, 0);
        i32(b, 12, -1);
        i32(b, 16, -1);                      // ns
        i32(b, 20, index.get(e.name));
        return b;
    }

    // ---------- 常用样本 ----------

    /**
     * 一份结构完整的 AndroidManifest：
     * manifest(package/versionCode/versionName) > uses-sdk, uses-permission, application > activity
     */
    static E sampleManifest() {
        E manifest = new E("manifest")
                .attr(A.str("package", "com.demo.app"))
                .attr(A.androidInt("versionCode", 7))
                .attr(A.androidStr("versionName", "1.2.3"));
        manifest.child(new E("uses-sdk")
                .attr(A.androidInt("minSdkVersion", 21))
                .attr(A.androidInt("targetSdkVersion", 33)));
        manifest.child(new E("uses-permission")
                .attr(A.androidStr("name", "android.permission.INTERNET")));
        manifest.child(new E("uses-permission")
                .attr(A.androidStr("name", "android.permission.CAMERA")));
        manifest.child(new E("uses-feature")
                .attr(A.androidStr("name", "android.hardware.camera"))
                .attr(A.androidBool("required", false)));
        manifest.child(new E("application")
                .attr(A.androidStr("label", "Demo App"))
                .child(new E("activity")
                        .attr(A.androidStr("name", ".MainActivity"))
                        .attr(A.androidBool("exported", true))
                        .attr(A.androidStr("permission", "com.demo.PERM")))
                .child(new E("service")
                        .attr(A.androidStr("name", "com.demo.SyncService"))
                        .attr(A.androidBool("exported", false)))
                .child(new E("activity-alias")
                        .attr(A.androidStr("name", "Alias"))
                        .attr(A.androidBool("exported", true))));
        return manifest;
    }

    /** 最小合法 resources.arsc：仅文件头，声明 0 个包。 */
    static byte[] minimalArsc() {
        byte[] b = new byte[12];
        u16(b, 0, 0x0002);
        u16(b, 2, 12);   // headerSize
        i32(b, 4, 12);   // size
        i32(b, 8, 0);    // packageCount
        return b;
    }

    // ---------- 小端写工具 ----------

    private static void u16(byte[] d, int p, int v) {
        d[p] = (byte) (v & 0xFF);
        d[p + 1] = (byte) ((v >> 8) & 0xFF);
    }

    private static void i32(byte[] d, int p, int v) {
        d[p] = (byte) (v & 0xFF);
        d[p + 1] = (byte) ((v >> 8) & 0xFF);
        d[p + 2] = (byte) ((v >> 16) & 0xFF);
        d[p + 3] = (byte) ((v >> 24) & 0xFF);
    }
}
