/**
 * DexTool —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** apk / dex 转换：调用从 Bytecode Viewer 抽取的 dex2jar 内核，产出普通 jar 后再走解包 + 反编译 */
public final class DexTool {
    private DexTool() {
    }

    public static boolean isDexLike(String lowerName) {
        return lowerName.endsWith(".apk") || lowerName.endsWith(".dex");
    }

    /** 把 apk 或 dex 转为 jar（dex2jar 的 -o 输出）；失败抛 IOException 带引擎输出尾部 */
    public static void dexToJar(File input, File outJar) throws IOException {
        Config c = Config.get();
        File dexJar = c.dex2jarJar;
        if (dexJar == null || !dexJar.isFile())
            throw new IOException("未找到 dex2jar 内核 dex2jar-bcv.jar（应放在程序 lib 目录）");
        File java = c.engineJava;
        if (java == null || !java.isFile())
            throw new IOException("未找到可用的 Java（请在【引擎-引擎设置】中指定）");
        if (outJar.exists() && !outJar.delete())
            throw new IOException("无法覆盖输出文件: " + outJar);
        List<String> cmd = new ArrayList<String>();
        cmd.add(java.getAbsolutePath());
        cmd.add("-Dfile.encoding=UTF-8");
        cmd.add("-cp");
        cmd.add(dexJar.getAbsolutePath());
        cmd.add("com.googlecode.dex2jar.tools.Dex2jarCmd");
        cmd.add("-f");
        cmd.add("-o");
        cmd.add(outJar.getAbsolutePath());
        cmd.add(input.getAbsolutePath());
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        StringBuilder tail = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = r.readLine()) != null) {
                tail.append(line).append('\n');
                if (tail.length() > 4000) tail.delete(0, tail.length() - 4000);
            }
        } finally {
            r.close();
        }
        int code;
        try {
            code = p.waitFor();
        } catch (InterruptedException e) {
            p.destroy();
            Thread.currentThread().interrupt();
            throw new IOException("dex2jar 被中断");
        }
        if (code != 0 || !outJar.isFile())
            throw new IOException("dex2jar 转换失败（退出码 " + code + "）\n" + tail);
    }
}
