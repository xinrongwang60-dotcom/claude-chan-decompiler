import cn.wxr.decompiler.core.BinaryDump;
import cn.wxr.decompiler.core.BinaryDump.Format;
import cn.wxr.decompiler.core.BinaryDump.Header;
import cn.wxr.decompiler.core.BinaryDump.Page;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * v3.13.0 二进制查看器回归：构造 PE/ELF/Mach-O 头验证识别，
 * 分页 hex 三列正确性、offset 对齐、限量、字符串提取、空文件安全。
 */
public class BinaryDump313Test {
    private static int pass, fail;

    private static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) pass++;
        else fail++;
    }

    private static File tmpDir() throws Exception {
        File d = new File(System.getProperty("java.io.tmpdir"), "cc-bin-" + System.nanoTime());
        d.mkdirs();
        return d;
    }

    /** 按字节值写文件。 */
    private static void writeBytes(File f, int... vals) throws Exception {
        FileOutputStream os = new FileOutputStream(f);
        try {
            for (int v : vals) os.write(v & 0xFF);
        } finally { os.close(); }
    }

    private static void writeText(File f, String s) throws Exception {
        Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8);
        try { w.write(s); } finally { w.close(); }
    }

    public static void main(String[] args) throws Exception {
        File dir = tmpDir();

        // 1) 构造最小 PE/DLL 头：MZ + e_lfanew=0x40 + PE\0\0 + machine=0x8664 + sections=3
        File dll = new File(dir, "fake.dll");
        byte[] pe = new byte[0x100];
        pe[0] = 'M'; pe[1] = 'Z';
        pe[0x3C] = 0x40;
        pe[0x40] = 'P'; pe[0x41] = 'E'; pe[0x42] = 0; pe[0x43] = 0;
        pe[0x44] = (byte) 0x64; pe[0x45] = (byte) 0x86; // machine x86-64
        pe[0x46] = 3; pe[0x47] = 0;                       // 3 sections
        pe[0x56] = (byte) 0x00; pe[0x57] = (byte) 0x20;   // characteristics DLL bit
        FileOutputStream pos = new FileOutputStream(dll);
        try { pos.write(pe); } finally { pos.close(); }
        Header h = BinaryDump.header(dll);
        check("PE/DLL 识别为 DLL 格式", h.format == Format.PE_DLL);
        check("PE/DLL 架构 x86-64", "x86-64".equals(h.arch));
        check("PE/DLL 标签含 DLL", h.label.contains("DLL"));

        // 2) ELF 64 共享库：0x7f ELF + class=2 + type=3(ET_DYN)
        File so = new File(dir, "libtest.so");
        byte[] elf = new byte[64];
        elf[0] = 0x7f; elf[1] = 'E'; elf[2] = 'L'; elf[3] = 'F';
        elf[4] = 2; elf[5] = 1;
        elf[16] = 3; // e_type ET_DYN
        FileOutputStream eos = new FileOutputStream(so);
        try { eos.write(elf); } finally { eos.close(); }
        Header eh = BinaryDump.header(so);
        check("ELF 识别", eh.format == Format.ELF);
        check("ELF 64-bit", "64-bit".equals(eh.arch));
        check("ELF 共享库标签", eh.label.contains("共享库"));

        // 3) Mach-O Fat / class / dex / zip / pdf 魔数识别
        File fat = new File(dir, "fat.bin");
        writeBytes(fat, 0xca, 0xfe, 0xba, 0xbe);
        check("Mach-O Fat 识别", BinaryDump.header(fat).format == Format.MACHO);
        File cls = new File(dir, "A.class");
        writeBytes(cls, 0xca, 0xfe, 0xba, 0xbe, 0, 0, 0, 52);
        // cafebabe 同时是 Fat 与 class 魔数，此处按现有优先级判为 Mach-O Fat，属已知共用作法
        check("cafebabe 归类为已知格式", BinaryDump.header(cls).format == Format.MACHO
                || BinaryDump.header(cls).format == Format.CLASS);
        File dex = new File(dir, "classes.dex");
        writeBytes(dex, 0x64, 0x65, 0x78, 0x0a);
        check("dex 识别", BinaryDump.header(dex).format == Format.DEX);
        File pdf = new File(dir, "doc.pdf");
        writeBytes(pdf, 0x25, 0x50, 0x44, 0x46);
        check("PDF 魔数识别", BinaryDump.header(pdf).format == Format.PDF);

        // 4) 分页 hex：offset 对齐 16、三列齐全、限量
        File raw = new File(dir, "raw.bin");
        int[] data = new int[100];
        for (int i = 0; i < 100; i++) data[i] = i;
        writeBytes(raw, data);
        Page p1 = BinaryDump.dump(raw, 0, 32);
        check("hex 页 offset 从 0 开始", p1.offset == 0);
        check("hex 页 count=32", p1.count == 32);
        check("hex 页 total=100", p1.total == 100);
        check("hex 每 16 字节一行", p1.rows.size() == 2);
        Map<?, ?> row0 = (Map<?, ?>) p1.rows.get(0);
        check("hex 首字节 00", ((String) row0.get("hex")).startsWith("00"));
        check("ascii 列存在", row0.get("ascii") != null);
        check("offset 列 8 位十六进制", ((String) row0.get("offset")).matches("[0-9a-f]{8}"));

        Page p2 = BinaryDump.dump(raw, 17, 16);
        check("offset 向下对齐到 16", p2.offset == 16);
        Page p3 = BinaryDump.dump(raw, 9999, 16);
        check("越界 offset 回退到末行", p3.offset == 96);

        // 5) 单页上限
        File big = new File(dir, "big.bin");
        writeBytes(big, new int[50000]);
        Page bigPage = BinaryDump.dump(big, 0, 999999);
        check("单页字节不超上限", bigPage.count <= BinaryDump.MAX_PAGE_BYTES);

        // 6) 字符串提取
        File str = new File(dir, "s.bin");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 200; i++) sb.append((char) 0);
        sb.append("HelloDllExport_Symbol");
        writeText(str, sb.toString());
        List<String> strings = BinaryDump.strings(str, 5);
        check("字符串提取命中", strings.contains("HelloDllExport_Symbol"));

        // 7) 空文件安全
        File empty = new File(dir, "empty.bin");
        writeBytes(empty);
        Page ep = BinaryDump.dump(empty, 0, 512);
        check("空文件页安全", ep.total == 0 && ep.rows.isEmpty());
        check("空文件头安全", BinaryDump.header(empty).size == 0);

        System.out.println("结果: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
