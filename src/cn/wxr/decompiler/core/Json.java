/**
 * Json —— 反编译工坊功能组件（JSON 序列化）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.8.0）
 *
 * 说明：与 core/MiniJson.java（解析器）配套，提供零依赖的 JSON 序列化，
 * 供 v3.8.0 新增的 HTTP 桥接层（core/http/LocalApiServer.java）构造响应体。
 * 只支持本项目实际用到的类型：Map / List / 数组 / 字符串 / 数字 / 布尔 / null。
 */
package cn.wxr.decompiler.core;

import java.util.Collection;
import java.util.Map;

public final class Json {

    private Json() {
    }

    /** 把对象序列化为 JSON 文本。null 安全。 */
    public static String write(Object o) {
        StringBuilder b = new StringBuilder();
        writeTo(b, o);
        return b.toString();
    }

    private static void writeTo(StringBuilder b, Object o) {
        if (o == null) {
            b.append("null");
        } else if (o instanceof String) {
            escape(b, (String) o);
        } else if (o instanceof Boolean) {
            b.append(o.toString());
        } else if (o instanceof Number) {
            double d = ((Number) o).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) b.append("null");
            else b.append(o.toString());
        } else if (o instanceof Map) {
            b.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) {
                if (!first) b.append(',');
                first = false;
                escape(b, String.valueOf(e.getKey()));
                b.append(':');
                writeTo(b, e.getValue());
            }
            b.append('}');
        } else if (o instanceof Collection) {
            b.append('[');
            boolean first = true;
            for (Object x : (Collection<?>) o) {
                if (!first) b.append(',');
                first = false;
                writeTo(b, x);
            }
            b.append(']');
        } else if (o instanceof Object[]) {
            b.append('[');
            Object[] arr = (Object[]) o;
            for (int i = 0; i < arr.length; i++) {
                if (i > 0) b.append(',');
                writeTo(b, arr[i]);
            }
            b.append(']');
        } else {
            escape(b, String.valueOf(o));
        }
    }

    /** JSON 字符串转义：控制字符用反斜杠 u 形式编码，其余按 RFC 8259 处理。 */
    private static void escape(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
            }
        }
        b.append('"');
    }

    /**
     * 解析 JSON 文本为 Map/List/标量（委托 core/MiniJson）。
     * 调用方需自行做类型转换。
     */
    public static Object parse(String text) {
        return MiniJson.parse(text);
    }
}
