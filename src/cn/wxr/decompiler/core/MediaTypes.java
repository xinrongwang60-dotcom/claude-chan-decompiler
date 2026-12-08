/**
 * MediaTypes —— 图片 / 音频 / 视频格式识别（只读预览用，零第三方依赖）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-08（v3.9.0）
 *
 * 用途：Vue 端拖入 png/mp4/mp3 等文件时，后端给出统一的 kind 与 MIME；
 *       /api/media/file 按这里的白名单流式输出，避免任意文件被当媒体读走。
 */
package cn.wxr.decompiler.core;

import java.util.Locale;

public final class MediaTypes {

    public static final String IMAGE = "image";
    public static final String AUDIO = "audio";
    public static final String VIDEO = "video";
    /** v3.10.1：PDF 走同一套 Range 流式通道，前端用 pdf.js 分页渲染。 */
    public static final String PDF = "pdf";

    private MediaTypes() {
    }

    /** 返回 image / audio / video / pdf；非媒体返回 null。 */
    public static String kindOf(String name) {
        String e = ext(name);
        if (e.isEmpty()) return null;
        if (isOne(e, "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "svg", "avif", "apng")) return IMAGE;
        if (isOne(e, "mp3", "wav", "wave", "ogg", "oga", "m4a", "aac", "flac", "opus", "weba")) return AUDIO;
        if (isOne(e, "mp4", "m4v", "webm", "ogv", "mov", "mkv", "avi", "wmv", "flv")) return VIDEO;
        if (e.equals("pdf")) return PDF;
        return null;
    }

    /** 浏览器可直接使用的 MIME；未知但已列入白名单的扩展名给 application/octet-stream。 */
    public static String mimeOf(String name) {
        String e = ext(name);
        if (isOne(e, "png", "apng")) return "image/png";
        if (isOne(e, "jpg", "jpeg")) return "image/jpeg";
        if (e.equals("gif")) return "image/gif";
        if (e.equals("webp")) return "image/webp";
        if (e.equals("bmp")) return "image/bmp";
        if (e.equals("ico")) return "image/x-icon";
        if (e.equals("svg")) return "image/svg+xml";
        if (e.equals("avif")) return "image/avif";
        if (e.equals("mp3")) return "audio/mpeg";
        if (isOne(e, "wav", "wave")) return "audio/wav";
        if (isOne(e, "ogg", "oga", "opus")) return "audio/ogg";
        if (e.equals("m4a")) return "audio/mp4";
        if (e.equals("aac")) return "audio/aac";
        if (e.equals("flac")) return "audio/flac";
        if (e.equals("weba")) return "audio/webm";
        if (isOne(e, "mp4", "m4v")) return "video/mp4";
        if (e.equals("webm")) return "video/webm";
        if (e.equals("ogv")) return "video/ogg";
        if (e.equals("mov")) return "video/quicktime";
        if (e.equals("mkv")) return "video/x-matroska";
        if (e.equals("avi")) return "video/x-msvideo";
        if (e.equals("wmv")) return "video/x-ms-wmv";
        if (e.equals("flv")) return "video/x-flv";
        if (e.equals("pdf")) return "application/pdf";
        return "application/octet-stream";
    }

    /** 是否是本类支持的媒体文件。 */
    public static boolean isMedia(String name) {
        return kindOf(name) != null;
    }

    private static boolean isOne(String e, String... list) {
        for (String s : list) if (e.equals(s)) return true;
        return false;
    }

    private static String ext(String name) {
        if (name == null) return "";
        String n = name.toLowerCase(Locale.ROOT);
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) n = n.substring(slash + 1);
        int i = n.lastIndexOf('.');
        return i < 0 || i == n.length() - 1 ? "" : n.substring(i + 1);
    }
}
