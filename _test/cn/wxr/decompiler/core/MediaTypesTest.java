package cn.wxr.decompiler.core;

import java.util.ArrayList;
import java.util.List;

/**
 * MediaTypesTest —— MediaTypes 冒烟测试（v3.17.2）
 *
 * 为什么补这个测试：MediaTypes 决定 /api/media/file 的 MIME 与前端用哪个查看器，
 * 一旦 kindOf/mimeOf 分支出错，用户会看到"图片打不开 / 视频变成下载"，
 * 而这条链路此前完全没有测试。
 *
 * 覆盖重点（都是真踩过的坑）：
 *  - 大小写与带路径的文件名（浏览器/拖放给的是完整路径）
 *  - 无扩展名 / 以点结尾 / null 不能崩
 *  - jpg 与 jpeg、wav 与 wave、ogg/oga/opus 多别名归一到同一 MIME
 *  - pdf 单独归类（走 Range 流式 + pdf.js，不属于 image）
 *  - 非媒体文件 kindOf 必须返回 null（白名单语义，防止任意文件被当媒体读走）
 */
public final class MediaTypesTest {

    private static int passed = 0;
    private static final List<String> failures = new ArrayList<String>();

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failures.add(name);
        }
    }

    private static void eq(String name, Object actual, Object expected) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        if (!ok) System.out.println("    [x] " + name + " 期望=" + expected + " 实际=" + actual);
        check(name, ok);
    }

    public static void main(String[] args) {
        System.out.println("== MediaTypesTest ==");

        // ---------- kindOf：四类基本归组 ----------
        eq("png -> image", MediaTypes.kindOf("a.png"), MediaTypes.IMAGE);
        eq("JPG 大写 -> image", MediaTypes.kindOf("PHOTO.JPG"), MediaTypes.IMAGE);
        eq("jpeg -> image", MediaTypes.kindOf("x.jpeg"), MediaTypes.IMAGE);
        eq("svg -> image", MediaTypes.kindOf("icon.svg"), MediaTypes.IMAGE);
        eq("avif -> image", MediaTypes.kindOf("new.avif"), MediaTypes.IMAGE);

        eq("mp3 -> audio", MediaTypes.kindOf("song.mp3"), MediaTypes.AUDIO);
        eq("flac -> audio", MediaTypes.kindOf("lossless.flac"), MediaTypes.AUDIO);
        eq("opus -> audio", MediaTypes.kindOf("voice.opus"), MediaTypes.AUDIO);
        eq("weba -> audio", MediaTypes.kindOf("rec.weba"), MediaTypes.AUDIO);

        eq("mp4 -> video", MediaTypes.kindOf("clip.mp4"), MediaTypes.VIDEO);
        eq("mkv -> video", MediaTypes.kindOf("movie.mkv"), MediaTypes.VIDEO);
        eq("flv -> video", MediaTypes.kindOf("old.flv"), MediaTypes.VIDEO);

        // pdf 必须独立，不能混进 image（否则前端会用 <img> 渲染导致白屏）
        eq("pdf -> pdf", MediaTypes.kindOf("manual.pdf"), MediaTypes.PDF);

        // ---------- 非媒体必须是 null（白名单语义） ----------
        eq("jar -> null", MediaTypes.kindOf("app.jar"), null);
        eq("java -> null", MediaTypes.kindOf("Foo.java"), null);
        eq("exe -> null", MediaTypes.kindOf("tool.exe"), null);
        eq("无扩展名 -> null", MediaTypes.kindOf("README"), null);
        eq("以点结尾 -> null", MediaTypes.kindOf("weird."), null);
        eq("null -> null", MediaTypes.kindOf(null), null);
        eq("空串 -> null", MediaTypes.kindOf(""), null);

        // ---------- 路径前缀（拖放/上传给的是完整路径） ----------
        eq("Windows 路径", MediaTypes.kindOf("C:\\Users\\a b\\图 1.png"), MediaTypes.IMAGE);
        eq("POSIX 路径", MediaTypes.kindOf("/tmp/x/y/片 段.mp4"), MediaTypes.VIDEO);
        // 目录名里带点，不能被当成扩展名
        eq("目录含点", MediaTypes.kindOf("/a.b.c/readme"), null);
        eq("目录含点+媒体", MediaTypes.kindOf("/a.b.c/pic.PNG"), MediaTypes.IMAGE);

        // ---------- mimeOf ----------
        eq("png mime", MediaTypes.mimeOf("a.png"), "image/png");
        eq("apng 归一到 png mime", MediaTypes.mimeOf("a.apng"), "image/png");
        eq("jpg mime", MediaTypes.mimeOf("a.jpg"), "image/jpeg");
        eq("jpeg mime 同 jpg", MediaTypes.mimeOf("a.jpeg"), "image/jpeg");
        eq("svg mime", MediaTypes.mimeOf("a.svg"), "image/svg+xml");
        eq("ico mime", MediaTypes.mimeOf("a.ico"), "image/x-icon");
        eq("mp3 mime", MediaTypes.mimeOf("a.mp3"), "audio/mpeg");
        eq("wav mime", MediaTypes.mimeOf("a.wav"), "audio/wav");
        eq("wave 同 wav", MediaTypes.mimeOf("a.wave"), "audio/wav");
        eq("ogg mime", MediaTypes.mimeOf("a.ogg"), "audio/ogg");
        eq("oga 同 ogg", MediaTypes.mimeOf("a.oga"), "audio/ogg");
        eq("opus 同 ogg", MediaTypes.mimeOf("a.opus"), "audio/ogg");
        eq("m4a mime", MediaTypes.mimeOf("a.m4a"), "audio/mp4");
        eq("mp4 mime", MediaTypes.mimeOf("a.mp4"), "video/mp4");
        eq("m4v 同 mp4", MediaTypes.mimeOf("a.m4v"), "video/mp4");
        eq("webm mime", MediaTypes.mimeOf("a.webm"), "video/webm");
        eq("mkv mime", MediaTypes.mimeOf("a.mkv"), "video/x-matroska");
        eq("pdf mime", MediaTypes.mimeOf("a.pdf"), "application/pdf");
        // 非媒体给兜底类型，不能返回 null（否则 HTTP 层可能不写 Content-Type）
        eq("未知兜底", MediaTypes.mimeOf("a.jar"), "application/octet-stream");
        eq("null 兜底", MediaTypes.mimeOf(null), "application/octet-stream");

        // ---------- isMedia ----------
        check("isMedia png", MediaTypes.isMedia("a.png"));
        check("isMedia pdf", MediaTypes.isMedia("a.pdf"));
        check("!isMedia jar", !MediaTypes.isMedia("a.jar"));
        check("!isMedia null", !MediaTypes.isMedia(null));

        // ---------- 常量值稳定（HTTP 层与前端按字符串匹配） ----------
        eq("IMAGE 常量", MediaTypes.IMAGE, "image");
        eq("AUDIO 常量", MediaTypes.AUDIO, "audio");
        eq("VIDEO 常量", MediaTypes.VIDEO, "video");
        eq("PDF 常量", MediaTypes.PDF, "pdf");

        System.out.println("  通过 " + passed + " 项，失败 " + failures.size() + " 项");
        if (!failures.isEmpty()) {
            System.out.println("  失败项: " + failures);
            System.exit(1);
        }
        System.out.println("  [PASS] MediaTypesTest");
    }
}
