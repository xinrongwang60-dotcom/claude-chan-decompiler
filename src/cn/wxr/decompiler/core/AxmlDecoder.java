/**
 * AxmlDecoder —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Android 二进制 XML（AXML）解码：AndroidManifest.xml 等 */
public final class AxmlDecoder {

    public static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    public static final class Attr {
        public final String name;
        public final String value;

        Attr(String name, String value) {
            this.name = name;
            this.value = value;
        }
    }

    public static final class Element {
        public final String name;
        public final List<Attr> attrs = new ArrayList<Attr>();
        public final List<Element> children = new ArrayList<Element>();

        Element(String name) {
            this.name = name;
        }

        public String attr(String name) {
            for (Attr a : attrs)
                if (a.name.equals(name)) return a.value;
            return null;
        }
    }

    private static final Map<Integer, String> ATTR_NAMES = new HashMap<Integer, String>();

    static {
        ATTR_NAMES.put(0x01010000, "theme");
        ATTR_NAMES.put(0x01010001, "label");
        ATTR_NAMES.put(0x01010002, "icon");
        ATTR_NAMES.put(0x01010003, "name");
        ATTR_NAMES.put(0x01010004, "manageSpaceActivity");
        ATTR_NAMES.put(0x01010006, "permission");
        ATTR_NAMES.put(0x01010007, "readPermission");
        ATTR_NAMES.put(0x01010008, "writePermission");
        ATTR_NAMES.put(0x01010009, "protectionLevel");
        ATTR_NAMES.put(0x0101000a, "permissionGroup");
        ATTR_NAMES.put(0x0101000b, "sharedUserId");
        ATTR_NAMES.put(0x0101000c, "hasCode");
        ATTR_NAMES.put(0x0101000d, "enabled");
        ATTR_NAMES.put(0x0101000e, "debuggable");
        ATTR_NAMES.put(0x0101000f, "exported");
        ATTR_NAMES.put(0x01010010, "process");
        ATTR_NAMES.put(0x01010011, "taskAffinity");
        ATTR_NAMES.put(0x01010012, "multiprocess");
        ATTR_NAMES.put(0x01010017, "authorities");
        ATTR_NAMES.put(0x0101001c, "launchMode");
        ATTR_NAMES.put(0x0101001d, "screenOrientation");
        ATTR_NAMES.put(0x0101001e, "configChanges");
        ATTR_NAMES.put(0x0101001f, "description");
        ATTR_NAMES.put(0x01010020, "targetPackage");
        ATTR_NAMES.put(0x0101020c, "minSdkVersion");
        ATTR_NAMES.put(0x0101021b, "versionCode");
        ATTR_NAMES.put(0x0101021c, "versionName");
        ATTR_NAMES.put(0x01010270, "targetSdkVersion");
        ATTR_NAMES.put(0x01010271, "maxSdkVersion");
        ATTR_NAMES.put(0x01010280, "allowBackup");
        ATTR_NAMES.put(0x01010281, "glEsVersion");
        ATTR_NAMES.put(0x0101028e, "required");
        ATTR_NAMES.put(0x010102d3, "hardwareAccelerated");
        ATTR_NAMES.put(0x0101035a, "largeHeap");
        ATTR_NAMES.put(0x010103af, "supportsRtl");
        ATTR_NAMES.put(0x010104ea, "extractNativeLibs");
        ATTR_NAMES.put(0x010104ec, "usesCleartextTraffic");
        ATTR_NAMES.put(0x01010572, "compileSdkVersion");
    }

    private AxmlDecoder() {
    }

    public static Element decode(byte[] d) throws IOException {
        if (d == null || d.length < 8)
            throw new IOException("文件太小，不是 Android 二进制 XML");
        int fileType = ResStringPool.u16(d, 0);
        if (fileType != 0x0003)
            throw new IOException(String.format("不是 Android 二进制 XML（头 0x%04x）", fileType));
        int fileHeader = ResStringPool.u16(d, 2);
        int total = Math.min(d.length, ResStringPool.i32(d, 4));
        if (total < 8 || fileHeader < 8) total = d.length;

        ResStringPool pool = null;
        int[] resMap = null;
        Element root = null;
        Deque<Element> stack = new ArrayDeque<Element>();
        int pos = fileHeader;
        while (pos + 8 <= total) {
            int type = ResStringPool.u16(d, pos);
            int hs = ResStringPool.u16(d, pos + 2);
            int size = ResStringPool.i32(d, pos + 4);
            if (size < 8 || hs < 8 || hs > size || pos + size > total) break;
            if (type == 0x0001) {
                pool = ResStringPool.parse(d, pos);
            } else if (type == 0x0180) {
                int n = (size - hs) / 4;
                if (n > 0 && n < 100000) {
                    resMap = new int[n];
                    for (int i = 0; i < n; i++) resMap[i] = ResStringPool.i32(d, pos + hs + i * 4);
                }
            } else if (type == 0x0102) {
                Element e = parseStart(d, pos, hs, pool, resMap);
                if (!stack.isEmpty()) stack.peek().children.add(e);
                else if (root == null) root = e;
                stack.push(e);
            } else if (type == 0x0103) {
                if (!stack.isEmpty()) stack.pop();
            }
            pos += size;
        }
        if (root == null) throw new IOException("未找到 XML 根元素");
        return root;
    }

    private static Element parseStart(byte[] d, int pos, int hs, ResStringPool pool, int[] resMap) {
        int ext = pos + hs;
        if (ext + 20 > d.length) return new Element("?");
        int nameIdx = ResStringPool.i32(d, ext + 4);
        int attrStart = ResStringPool.u16(d, ext + 8);
        int attrSize = ResStringPool.u16(d, ext + 10);
        int attrCount = ResStringPool.u16(d, ext + 12);
        if (attrSize < 20) attrSize = 20;
        String elemName = pool == null ? null : pool.get(nameIdx);
        if (elemName == null || elemName.isEmpty()) elemName = "?";
        Element e = new Element(elemName);
        int ap = ext + attrStart;
        for (int i = 0; i < attrCount; i++) {
            if (ap + 20 > d.length) break;
            int nsIdx = ResStringPool.i32(d, ap);
            int nameI = ResStringPool.i32(d, ap + 4);
            int rawIdx = ResStringPool.i32(d, ap + 8);
            int dataType = d[ap + 15] & 0xFF;
            int data = ResStringPool.i32(d, ap + 16);
            String name = pool == null ? null : pool.get(nameI);
            int resId = resMap != null && nameI >= 0 && nameI < resMap.length ? resMap[nameI] : 0;
            if ((name == null || name.isEmpty()) && resId != 0)
                name = ATTR_NAMES.get(resId);
            if (name == null || name.isEmpty())
                name = resId != 0 ? String.format("0x%08x", resId)
                        : (nameI >= 0 ? "attr" + nameI : "?");
            String ns = pool == null || nsIdx < 0 ? null : pool.get(nsIdx);
            if (ns != null && ns.equals(ANDROID_NS)) name = "android:" + name;
            else if (ns != null && !ns.isEmpty()) name = nsPrefix(ns) + ":" + name;
            String value = typedValue(d, dataType, data, rawIdx, pool);
            e.attrs.add(new Attr(name, value));
            ap += attrSize;
        }
        return e;
    }

    private static String typedValue(byte[] d, int type, int data, int rawIdx, ResStringPool pool) {
        switch (type) {
            case 0x00:
                return "";
            case 0x01:
                return String.format("@0x%08x", data);
            case 0x02:
                return String.format("?0x%08x", data);
            case 0x03: {
                String s = pool == null ? null : pool.get(data);
                return s == null ? "" : s;
            }
            case 0x04:
                return Float.toString(Float.intBitsToFloat(data));
            case 0x10:
                return Integer.toString(data);
            case 0x11:
                return String.format("0x%08x", data);
            case 0x12:
                return data != 0 ? "true" : "false";
            case 0x1c:
            case 0x1d:
                return String.format("#%08x", data);
            default: {
                String raw = pool == null || rawIdx < 0 ? null : pool.get(rawIdx);
                if (raw != null && !raw.isEmpty()) return raw;
                return String.format("0x%08x", data);
            }
        }
    }

    private static String nsPrefix(String uri) {
        int i = uri.lastIndexOf('/');
        String p = i >= 0 ? uri.substring(i + 1) : uri;
        return p.isEmpty() ? "ns" : p;
    }

    public static String toXml(Element root) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        write(root, sb, 0, true);
        return sb.toString();
    }

    private static void write(Element e, StringBuilder sb, int depth, boolean root) {
        for (int i = 0; i < depth; i++) sb.append("  ");
        sb.append('<').append(e.name);
        if (root) sb.append(" xmlns:android=\"").append(ANDROID_NS).append('"');
        for (Attr a : e.attrs) {
            sb.append(' ').append(a.name).append("=\"").append(esc(a.value)).append('"');
        }
        if (e.children.isEmpty()) {
            sb.append("/>\n");
            return;
        }
        sb.append(">\n");
        for (Element c : e.children) write(c, sb, depth + 1, false);
        for (int i = 0; i < depth; i++) sb.append("  ");
        sb.append("</").append(e.name).append(">\n");
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '"': b.append("&quot;"); break;
                case '\n': b.append("&#10;"); break;
                case '\r': b.append("&#13;"); break;
                case '\t': b.append("&#9;"); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }
}
