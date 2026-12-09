/**
 * HardeningDetect —— 反编译工坊功能组件
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-04（v3.6.0）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * APK/JAR 加固厂商识别：按 lib/*.so 与 assets 特征文件匹配。
 * 只做识别与建议，不做自动脱壳（脱壳需运行时 dump，超出静态工具边界）。
 */
public final class HardeningDetect {
    private HardeningDetect() {
    }

    public static final class Report {
        public String vendor;
        public String name;
        public final List<String> indicators = new ArrayList<String>();
        public String advice;

        Report(String vendor, String name, String advice) {
            this.vendor = vendor;
            this.name = name;
            this.advice = advice;
        }
    }

    private static final String[][] MARKERS = {
            // {vendor, 中文名, 特征（小写，匹配文件名 contains），建议}
            {"360", "360 加固保", "libjiagu",
                    "需 360 加固保官方脱壳或运行时 dump（FDex2/BlackDex 类工具）后再解包"},
            {"legu", "腾讯乐固（Legu）", "libshella",
                    "需腾讯云官方工具或运行时 dump 后再解包"},
            {"legu", "腾讯乐固（Legu）", "libtup",
                    "需腾讯云官方工具或运行时 dump 后再解包"},
            {"legu", "腾讯乐固（Legu）", "libtos",
                    "需腾讯云官方工具或运行时 dump 后再解包"},
            {"ijiami", "梆梆加固（IJiami）", "ijiami",
                    "需梆梆官方脱壳或运行时 dump 后再解包"},
            {"ijiami", "梆梆加固（IJiami）", "libexecmain",
                    "需梆梆官方脱壳或运行时 dump 后再解包"},
            {"ijiami", "爱加密（Ijiami）", "libexec",
                    "需爱加密官方脱壳或运行时 dump 后再解包"},
            {"baidu", "百度加固", "libbaiduprotect",
                    "需百度加固官方脱壳或运行时 dump 后再解包"},
            {"alibaba", "阿里聚安全", "libmobisec",
                    "需阿里聚安全官方脱壳或运行时 dump 后再解包"},
            {"alibaba", "阿里聚安全", "libsgmain",
                    "需阿里聚安全官方脱壳或运行时 dump 后再解包"},
            {"naga", "娜迦（Nagain）", "libchaosvmp",
                    "需娜迦官方脱壳或运行时 dump 后再解包"},
            {"naga", "娜迦（Nagain）", "libddi",
                    "需娜迦官方脱壳或运行时 dump 后再解包"},
            {"tongfudun", "通付盾", "libegis",
                    "需通付盾官方脱壳或运行时 dump 后再解包"},
            {"kiwi", "几维安全（Kiwi）", "libkwsgmain",
                    "需几维官方脱壳或运行时 dump 后再解包"},
            {"dingxiang", "顶象安全", "libdexhelper",
                    "需顶象官方脱壳或运行时 dump 后再解包"},
            {"appguard", "AppGuard（韩国）", "libappguard",
                    "需 AppGuard 官方脱壳或运行时 dump 后再解包"},
            {"yidun", "网易易盾", "libnesec",
                    "需易盾官方脱壳或运行时 dump 后再解包"},
    };

    /** 识别解包后的工程：扫 relFiles 文件名 */
    public static Report detect(Project p) {
        if (p.singleFile)
            return new Report("", "", "普通单文件，无加固概念。");
        List<String> rels = p.relFiles();
        Report best = new Report("", "", "");
        for (String rel : rels) {
            matchEntry(rel, best);
        }
        if (best.vendor.isEmpty()) {
            return new Report("", "", "未识别到已知加固特征。若 APK 仍无法反编译出源码，可能是 dex 加密/抽取类加固，建议运行时 dump。");
        }
        return best;
    }

    /** 直接扫 zip/apk 文件条目识别（不经 Project，供 APK 信息对话框使用） */
    public static Report detectZip(File f) {
        Report best = new Report("", "", "");
        java.util.zip.ZipFile zf = null;
        try {
            zf = new java.util.zip.ZipFile(f);
            java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                java.util.zip.ZipEntry e = en.nextElement();
                matchEntry(e.getName(), best);
            }
        } catch (Exception ignored) {
        } finally {
            if (zf != null) try { zf.close(); } catch (Exception ignored) { /* 关闭失败无需处理 */ }
        }
        if (best.vendor.isEmpty()) {
            return new Report("", "", "未识别到已知加固特征。若 APK 仍无法反编译出源码，可能是 dex 加密/抽取类加固，建议运行时 dump。");
        }
        return best;
    }

    private static void matchEntry(String rel, Report best) {
        String low = rel.toLowerCase(java.util.Locale.ROOT);
        boolean inScope = low.startsWith("lib/") || low.startsWith("assets/")
                || low.startsWith("root/lib/") || low.startsWith("root/assets/");
        if (!inScope) return;
        for (String[] m : MARKERS) {
            if (low.contains(m[2])) {
                if (best.vendor.isEmpty()) {
                    best.vendor = m[0];
                    best.name = m[1];
                    best.advice = m[3];
                }
                if (!best.indicators.contains(rel)) best.indicators.add(rel);
            }
        }
    }
}
