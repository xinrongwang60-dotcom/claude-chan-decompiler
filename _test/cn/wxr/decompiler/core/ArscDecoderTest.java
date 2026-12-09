package cn.wxr.decompiler.core;

import java.util.ArrayList;
import java.util.List;

/**
 * ArscDecoderTest —— Android resources.arsc 摘要解析冒烟测试（v3.17.2）
 *
 * 为什么补这个测试：ArscDecoder 的输出直接进安全审计报告与 APK 详情面板。
 * 它必须做到"坏数据不崩、好数据说得清"——真实 APK 里被加固/裁剪过的
 * resources.arsc 非常常见。
 *
 * 覆盖重点：
 *  - 最小合法资源表（只有文件头）能给出包数量
 *  - 空 / 过短 / 魔数不对 必须抛 IOException（让上层落到"解析失败"提示）
 *  - 声明了包数量但没有任何包块时，要明确说"未解析到资源包"而不是空字符串
 */
public final class ArscDecoderTest {

    private static int passed = 0;
    private static final List<String> failures = new ArrayList<String>();

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else failures.add(name);
    }

    private static void throwsIo(String name, byte[] input) {
        boolean threw = false;
        try {
            ArscDecoder.summarize(input);
        } catch (java.io.IOException e) {
            threw = true;
        } catch (Exception e) {
            threw = false;
        }
        check(name, threw);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== ArscDecoderTest ==");

        // ---------- 1) 最小合法资源表 ----------
        String s = ArscDecoder.summarize(AxmlFixture.minimalArsc());
        check("非空输出", s != null && !s.isEmpty());
        check("含包数量", s.contains("包数量"));
        check("包数量为 0", s.contains("0"));
        check("明确说未解析到资源包", s.contains("未解析到资源包"));

        // ---------- 2) 非法输入必须抛 IOException ----------
        throwsIo("null 抛异常", null);
        throwsIo("空数组抛异常", new byte[0]);
        throwsIo("过短抛异常", new byte[]{0x02, 0x00, 0x0C});
        // 魔数不是 0x0002
        byte[] wrongMagic = new byte[16];
        wrongMagic[0] = 0x03;
        wrongMagic[1] = 0x00;
        wrongMagic[2] = 0x0C;
        throwsIo("魔数不对抛异常", wrongMagic);

        // ---------- 3) 截断的表（size 声明大于实际）不能崩 ----------
        byte[] truncated = new byte[20];
        truncated[0] = 0x02;
        truncated[1] = 0x00;
        truncated[2] = 0x0C;
        truncated[3] = 0x00;
        // 声明 size=999，实际只有 20 字节
        truncated[4] = (byte) 0xE7;
        truncated[5] = 0x03;
        String st = ArscDecoder.summarize(truncated);
        check("截断表不抛异常", st != null);
        check("截断表仍给结论", st.contains("包数量"));

        // ---------- 4) 包数量 > 0 但没有包块 ----------
        byte[] declared = AxmlFixture.minimalArsc();
        // 把 packageCount 改成 3
        declared[8] = 3;
        String sd = ArscDecoder.summarize(declared);
        check("声明 3 个包", sd.contains("3"));
        check("无包块时仍提示未解析到资源包", sd.contains("未解析到资源包"));

        System.out.println("  通过 " + passed + " 项，失败 " + failures.size() + " 项");
        if (!failures.isEmpty()) {
            System.out.println("  失败项: " + failures);
            System.exit(1);
        }
        System.out.println("  [PASS] ArscDecoderTest");
    }
}
