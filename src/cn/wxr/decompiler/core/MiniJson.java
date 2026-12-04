/**
 * MiniJson —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 极简 JSON 解析器：只读 IDEA 主题文件用，兼容行注释与块注释。 */
public final class MiniJson {
    private final String s;
    private int i;

    private MiniJson(String s) {
        this.s = s;
    }

    public static Object parse(String text) {
        if (text == null) throw new IllegalArgumentException("内容为空");
        if (!text.isEmpty() && text.charAt(0) == '﻿') text = text.substring(1);
        MiniJson p = new MiniJson(text);
        p.ws();
        Object v = p.value();
        p.ws();
        if (p.i < p.s.length()) throw p.err("JSON 尾部有多余内容");
        return v;
    }

    private Object value() {
        if (i >= s.length()) throw err("意外结束");
        char ch = s.charAt(i);
        switch (ch) {
            case '{':
                return object();
            case '[':
                return array();
            case '"':
                return string();
            case 't':
                expect("true");
                return Boolean.TRUE;
            case 'f':
                expect("false");
                return Boolean.FALSE;
            case 'n':
                expect("null");
                return null;
            default:
                if (ch == '-' || (ch >= '0' && ch <= '9')) return number();
                throw err("无法识别字符 '" + ch + "'");
        }
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        i++; // {
        ws();
        if (i < s.length() && s.charAt(i) == '}') {
            i++;
            return m;
        }
        while (true) {
            ws();
            if (i >= s.length() || s.charAt(i) != '"') throw err("对象键必须是字符串");
            String k = string();
            ws();
            if (i >= s.length() || s.charAt(i) != ':') throw err("缺少 ':'");
            i++;
            ws();
            m.put(k, value());
            ws();
            if (i >= s.length()) throw err("对象未结束");
            char ch = s.charAt(i++);
            if (ch == '}') return m;
            if (ch != ',') throw err("对象缺少 ','");
        }
    }

    private List<Object> array() {
        List<Object> a = new ArrayList<Object>();
        i++; // [
        ws();
        if (i < s.length() && s.charAt(i) == ']') {
            i++;
            return a;
        }
        while (true) {
            ws();
            a.add(value());
            ws();
            if (i >= s.length()) throw err("数组未结束");
            char ch = s.charAt(i++);
            if (ch == ']') return a;
            if (ch != ',') throw err("数组缺少 ','");
        }
    }

    private String string() {
        i++; // "
        StringBuilder b = new StringBuilder();
        while (i < s.length()) {
            char ch = s.charAt(i++);
            if (ch == '"') return b.toString();
            if (ch == '\\') {
                if (i >= s.length()) throw err("转义未结束");
                char e = s.charAt(i++);
                switch (e) {
                    case '"': b.append('"'); break;
                    case '\\': b.append('\\'); break;
                    case '/': b.append('/'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'u':
                        if (i + 4 > s.length()) throw err("\\u 转义不完整");
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                        break;
                    default:
                        throw err("未知转义 \\" + e);
                }
            } else {
                b.append(ch);
            }
        }
        throw err("字符串未结束");
    }

    private Number number() {
        int st = i;
        if (s.charAt(i) == '-') i++;
        while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
        boolean frac = false;
        if (i < s.length() && s.charAt(i) == '.') {
            frac = true;
            i++;
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
        }
        if (i < s.length() && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
            frac = true;
            i++;
            if (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
        }
        String t = s.substring(st, i);
        try {
            return frac ? (Number) Double.valueOf(t) : (Number) Long.valueOf(t);
        } catch (NumberFormatException e) {
            throw err("数字格式错误: " + t);
        }
    }

    private void expect(String lit) {
        if (!s.startsWith(lit, i)) throw err("期望 " + lit);
        i += lit.length();
    }

    private void ws() {
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
                i++;
            } else if (ch == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                while (i < s.length() && s.charAt(i) != '\n') i++;
            } else if (ch == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') {
                int end = s.indexOf("*/", i + 2);
                if (end < 0) throw err("块注释未结束");
                i = end + 2;
            } else {
                return;
            }
        }
    }

    private IllegalArgumentException err(String msg) {
        int line = 1, col = 1;
        for (int k = 0; k < i && k < s.length(); k++) {
            if (s.charAt(k) == '\n') {
                line++;
                col = 1;
            } else {
                col++;
            }
        }
        return new IllegalArgumentException(msg + "（第 " + line + " 行第 " + col + " 列）");
    }
}
