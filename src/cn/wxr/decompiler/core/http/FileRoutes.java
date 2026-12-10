/**
 * FileRoutes —— 文件相关路由（v3.17.2 拆分自 ApiRoutes）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-10（v3.17.2）
 */
package cn.wxr.decompiler.core.http;

import cn.wxr.decompiler.core.AiChatStore;
import cn.wxr.decompiler.core.AiService;
import cn.wxr.decompiler.core.ArchiveBrowser;
import cn.wxr.decompiler.core.Config;
import cn.wxr.decompiler.core.ContentSniff;
import cn.wxr.decompiler.core.EngineOptions;
import cn.wxr.decompiler.core.GradleExporter;
import cn.wxr.decompiler.core.HistoryStore;
import cn.wxr.decompiler.core.Log;
import cn.wxr.decompiler.core.I18n;
import cn.wxr.decompiler.core.Json;
import cn.wxr.decompiler.core.MediaTypes;
import cn.wxr.decompiler.core.NavIndex;
import cn.wxr.decompiler.core.OfficeEdit;
import cn.wxr.decompiler.core.OfficeText;
import cn.wxr.decompiler.core.OfficeValidator;
import cn.wxr.decompiler.core.Project;
import cn.wxr.decompiler.core.SecurityAudit;
import cn.wxr.decompiler.core.TextFile;
import cn.wxr.decompiler.core.TextLoader;
import cn.wxr.decompiler.core.UserData;
import cn.wxr.decompiler.engine.CfrEngine;
import cn.wxr.decompiler.engine.Engine;
import cn.wxr.decompiler.engine.EngineLog;
import cn.wxr.decompiler.engine.FernflowerEngine;
import cn.wxr.decompiler.engine.JadxEngine;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class FileRoutes extends Routes {

    FileRoutes(LocalApiServer server, ApiRoutes.Session session) {
        super(server, session);
    }

    void register() {
        server.get("/api/file/read", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                String rel = c.q("rel", "");
                if (rel.isEmpty()) throw new IllegalArgumentException("缺少 rel");
                rel = safeRel(rel);
                // wxr 2026-12-06：搜索/引用/导航返回的是反编译后的 .java 相对路径，
                // 但读取/反编译按 .class 组织；没有对应源文件时把 .java 映射回 .class，
                // 避免界面跳转报「找不到 class 文件: xxx.java」。
                if (rel.endsWith(".java")) {
                    File rawJava = p.fileInUnpacked(rel);
                    if (rawJava == null || !rawJava.isFile()) {
                        rel = rel.substring(0, rel.length() - 5) + ".class";
                    }
                }
                // wxr 2026-12-06：支持按指定编码读取（编码转换基础能力）
                String enc = c.q("encoding", null);
                java.nio.charset.Charset forced = null;
                if (enc != null && !enc.trim().isEmpty()) {
                    try {
                        forced = java.nio.charset.Charset.forName(enc.trim());
                    } catch (Exception e) {
                        throw new IllegalArgumentException("未知编码: " + enc);
                    }
                }
                StringBuilder msg = new StringBuilder();
                File java = p.javaFileFor(rel);
                boolean decompiled = false;
                if (java == null || !java.isFile()) {
                    java = p.ensureDecompiled(rel, msg);
                    decompiled = true;
                }
                if (java == null || !java.isFile()) {
                    File raw = p.fileInUnpacked(rel);
                    if (raw != null && raw.isFile()) {
                        String text = TextLoader.readText(raw, 8L * 1024 * 1024, forced);
                        Map<String, Object> r = LocalApiServer.map("ok", true);
                        r.put("rel", rel);
                        r.put("text", text);
                        r.put("binary", false);
                        r.put("encoding", forced != null ? enc.trim() : TextLoader.detectEncoding(raw));
                        r.put("size", raw.length());
                        r.put("note", msg.toString());
                        return r;
                    }
                    throw new IllegalStateException("无法读取: " + rel + (msg.length() > 0 ? " " + msg : ""));
                }
                String text = TextLoader.readText(java, 16L * 1024 * 1024, forced);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("rel", rel);
                r.put("text", text);
                r.put("binary", false);
                r.put("decompiled", decompiled);
                r.put("encoding", forced != null ? enc.trim() : TextLoader.detectEncoding(java));
                r.put("size", java.length());
                r.put("note", msg.toString());
                return r;
            }
        });

        server.post("/api/file/write", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                Map<String, Object> in = c.json();
                String rel = str(in.get("rel"));
                String text = in.get("text") == null ? "" : String.valueOf(in.get("text"));
                if (rel == null || rel.isEmpty()) throw new IllegalArgumentException("缺少 rel");
                rel = safeRel(rel);
                // wxr 2026-12-06：支持按指定编码写回（编码转换基础能力）
                String enc = str(in.get("encoding"));
                java.nio.charset.Charset cs = java.nio.charset.StandardCharsets.UTF_8;
                if (enc != null && !enc.trim().isEmpty()) {
                    try {
                        cs = java.nio.charset.Charset.forName(enc.trim());
                    } catch (Exception e) {
                        throw new IllegalArgumentException("未知编码: " + enc);
                    }
                }
                // wxr 2026-12-06：写回目标按文件类型区分——
                // .class 写反编译出的 .java；其他文件写回解包目录里的原文件。
                File target;
                if (rel.endsWith(".class")) {
                    target = p.javaFileFor(rel);
                } else {
                    File raw = p.fileInUnpacked(rel);
                    target = (raw != null && raw.isFile()) ? raw : p.javaFileFor(rel);
                }
                if (target == null) throw new IllegalArgumentException("未知文件: " + rel);
                requireInside(p, target, rel);
                // v3.12.0：工程内文件写回前也留版本，失败不影响保存
                // v3.17.2：但不能静默——备份失败时用户会在"想回滚"的那一刻才发现没有历史
                try {
                    HistoryStore.beforeWrite(target);
                } catch (Exception ex) {
                    Log.warn("history", "写回前备份失败（本次保存仍继续）: " + target + " (" + ex + ")");
                }
                java.io.OutputStream os = new java.io.FileOutputStream(target);
                try {
                    os.write(text.getBytes(cs));
                } finally {
                    os.close();
                }
                p.markEdited(rel);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("rel", rel);
                r.put("editedCount", p.editedRels().size());
                return r;
            }
        });

        // wxr 2026-12-06：另存为（把当前文件/反编译源码复制到指定路径）
        server.post("/api/file/save-as", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Project p = session.require();
                Map<String, Object> in = c.json();
                String rel = str(in.get("rel"));
                String dest = str(in.get("dest"));
                if (rel == null || rel.isEmpty()) throw new IllegalArgumentException("缺少 rel");
                rel = safeRel(rel);
                if (dest == null || dest.trim().isEmpty()) throw new IllegalArgumentException("缺少目标路径");
                StringBuilder msg = new StringBuilder();
                File src;
                if (rel.endsWith(".class")) {
                    src = p.ensureDecompiled(rel, msg);
                } else {
                    src = p.fileInUnpacked(rel);
                }
                if (src == null || !src.isFile()) {
                    throw new IllegalStateException("无法读取源文件: " + rel + (msg.length() > 0 ? " " + msg : ""));
                }
                File out = new File(dest.trim());
                File parent = out.getAbsoluteFile().getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IllegalStateException("无法创建目录: " + parent);
                }
                String enc = str(in.get("encoding"));
                java.io.OutputStream os = new java.io.FileOutputStream(out);
                try {
                    if (enc != null && !enc.trim().isEmpty()) {
                        java.nio.charset.Charset cs = java.nio.charset.Charset.forName(enc.trim());
                        String text = TextLoader.readText(src, 64L * 1024 * 1024);
                        os.write(text == null ? new byte[0] : text.getBytes(cs));
                    } else {
                        java.io.InputStream is = new java.io.FileInputStream(src);
                        try {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                        } finally {
                            is.close();
                        }
                    }
                } finally {
                    os.close();
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("dest", out.getAbsolutePath());
                return r;
            }
        });

        // v3.9.0 wxr：Notepad++ 式直接打开本地文件——Office/ODF/EPUB 抽文本，普通文本按编码读。
        // 与 CLI --office / --text 共用 core 实现，前端和 Agent 看到的结果一致。
        // v3.10.2 wxr：无扩展名 / 生僻扩展名文件先按内容嗅探，
        // 前端据此决定走文本编辑器还是反编译工程链路。只读头部 64KB。
        server.get("/api/file/sniff", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = c.q("path", null);
                File f;
                if (path != null && !path.trim().isEmpty()) {
                    f = new File(path.trim());
                } else {
                    // v3.13.0：工程树里的文件用 rel 嗅探真实类型（文件夹逐级浏览时能按类型打开）
                    String rel = c.q("rel", null);
                    if (rel == null || rel.trim().isEmpty()) throw new IllegalArgumentException("缺少 path / rel");
                    f = binaryFile(null, rel);
                }
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在");
                ContentSniff.Result r = ContentSniff.sniff(f);
                Map<String, Object> m = LocalApiServer.map("ok", true);
                m.put("path", f.getAbsolutePath());
                m.put("size", f.length());
                m.put("binary", r.binary);
                m.put("kind", r.kind);
                m.put("lang", r.lang);
                m.put("label", r.label);
                m.put("encoding", r.encoding);
                m.put("confidence", r.confidence);
                return m;
            }
        });

        // v3.13.1：文件磁盘指纹（mtime/size），供前端检测「文件在外部被改动」。
        server.get("/api/file/stat", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = binaryFile(c.q("path", null), c.q("rel", null));
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在");
                Map<String, Object> m = LocalApiServer.map("ok", true);
                m.put("path", f.getAbsolutePath());
                m.put("mtime", f.lastModified());
                m.put("size", f.length());
                return m;
            }
        });

        server.post("/api/document/read", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = str(c.json().get("path"));
                if (path == null || path.trim().isEmpty()) path = c.q("path", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                // 独立打开的文件也进「最近打开」，与普通工程保持一致
                UserData.addRecent(f.getAbsolutePath());
                // v3.12.0：打开即备份原版（幂等，只留一次），后端兜底不依赖前端调用
                try {
                    HistoryStore.ensureOrigin(f);
                } catch (Exception ex) {
                    Log.warn("history", "备份原版失败: " + f + " (" + ex + ")");
                }
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("size", f.length()); // 原始文件大小，前端右上角显示用
                if (OfficeText.isOffice(f)) {
                    r.put("text", OfficeText.extract(f));
                    r.put("binary", false);
                    r.put("encoding", "UTF-8");
                    r.put("kind", "office");
                    r.put("note", "Office 文档只读预览：文本由容器抽取，修改请回到原软件");
                } else {
                    // v3.11.1 wxr：硬兜底。PDF/class/压缩包/图片等二进制曾经会在这里被
                    // 当文本读出来变成满屏乱码。读到 TextFile 之前先按魔数判定，二进制一律不返回正文。
                    ContentSniff.Result fileSniff = ContentSniff.sniff(f);
                    if (fileSniff.binary || !"text".equals(fileSniff.kind)) {
                        r.put("text", "");
                        r.put("binary", true);
                        r.put("blocked", true);
                        r.put("kind", fileSniff.kind);
                        r.put("lang", fileSniff.lang);
                        r.put("label", fileSniff.label);
                        r.put("encoding", "binary");
                        r.put("confidence", fileSniff.confidence);
                        r.put("note", "二进制文件已阻止按文本读取，请走 PDF / 压缩包 / 反编译等对应预览链路");
                        return r;
                    }
                    String text = TextFile.read(f);
                    r.put("text", text);
                    r.put("binary", false);
                    r.put("encoding", fileSniff.encoding);
                    r.put("kind", "text");
                    ContentSniff.Result sn = ContentSniff.sniffText(text);
                    r.put("lang", sn.lang);
                    r.put("label", sn.label);
                    r.put("confidence", sn.confidence);
                    r.put("note", "直接读取本地文本（UTF-8/BOM/GBK 自动识别；按内容识别语言）");
                }
                return r;
            }
        });

        // v3.9.0 wxr：办公文档结构化分析——Word 段落/表格、Excel 工作表、PPT 幻灯片。
        // 前端据此渲染专用 Viewer，不再把整份文档塞进 Monaco。
        server.post("/api/document/analyze", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = str(c.json().get("path"));
                if (path == null || path.trim().isEmpty()) path = c.q("path", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                if (!OfficeText.isOffice(f))
                    throw new IllegalArgumentException("不是可结构化的办公文档: " + path);
                UserData.addRecent(f.getAbsolutePath());
                Map<String, Object> r = OfficeText.analyze(f);
                r.put("ok", true);
                r.put("size", f.length());
                r.put("name", f.getName());
                r.put("note", "办公文档只读结构化预览");
                return r;
            }
        });

        // v3.9.0 wxr：媒体元信息 + Range 流式输出。
        // <img>/<video>/<audio> 不能带 X-CC-Token 头，所以媒体 URL 用 query token（后端已允许）。
        server.get("/api/media/info", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = mediaFile(c.q("path", null));
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("name", f.getName());
                r.put("kind", MediaTypes.kindOf(f.getName()));
                r.put("mime", MediaTypes.mimeOf(f.getName()));
                r.put("size", f.length());
                return r;
            }
        });
        server.get("/api/media/file", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = mediaFile(c.q("path", null));
                return new MediaStream(f, MediaTypes.mimeOf(f.getName()));
            }
        });
        // v3.10.1 wxr：OOXML 内嵌部件（图片/图表/附件）流式输出，走与媒体相同的 Range 通道
        server.get("/api/office/part", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = c.q("path", null);
                String part = c.q("part", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                if (part == null || part.trim().isEmpty()) throw new IllegalArgumentException("缺少 part");
                File doc = new File(path.trim());
                if (!doc.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                if (!OfficeText.isOffice(doc))
                    throw new IllegalArgumentException("不是支持的办公文档: " + doc.getName());
                File extracted = ArchiveBrowser.extractPart(doc, part.trim());
                return new MediaStream(extracted, MediaTypes.mimeOf(part));
            }
        });

        // v3.13.0 wxr：原生二进制（dll/exe/so/dylib...）十六进制查看——
        // 之前这类文件被当文本读成空白编辑器。支持绝对路径或工程内 rel。
        server.get("/api/binary/info", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = binaryFile(c.q("path", null), c.q("rel", null));
                return cn.wxr.decompiler.core.BinaryDump.header(f).toJson();
            }
        });

        server.get("/api/binary/dump", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = binaryFile(c.q("path", null), c.q("rel", null));
                long offset = c.qi("offset", 0);
                int length = c.qi("length", 512);
                return cn.wxr.decompiler.core.BinaryDump.dump(f, offset, length).toJson();
            }
        });

        server.get("/api/binary/strings", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = binaryFile(c.q("path", null), c.q("rel", null));
                int minLen = c.qi("minLen", 5);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("strings", LocalApiServer.arr(new ArrayList<Object>(
                        cn.wxr.decompiler.core.BinaryDump.strings(f, minLen))));
                return r;
            }
        });

        // v3.10.0 wxr：压缩包树形浏览。chain = 已经进入的嵌套压缩包条目列表。
        server.post("/api/archive/tree", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                UserData.addRecent(f.getAbsolutePath());
                return ArchiveBrowser.list(f, chain);
            }
        });
        server.post("/api/archive/read", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                return ArchiveBrowser.readText(f, chain, str(in.get("entry")));
            }
        });
        /**
         * v3.20.0：直接反编译压缩包内的单个 .class 条目。
         * 以前必须「作为工程打开」才能看 class，用户反馈「jar 包里没法看」。
         */
        server.post("/api/archive/decompile", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                String entry = str(in.get("entry"));
                Engine eng = session.currentEngine();
                return decompileEntry(f, chain, entry, eng);
            }
        });
        server.post("/api/archive/analyze", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                String entry = str(in.get("entry"));
                File extracted = ArchiveBrowser.extract(f, chain, entry);
                Map<String, Object> r = OfficeText.analyze(extracted);
                r.put("ok", true);
                r.put("size", extracted.length());
                r.put("name", extracted.getName());
                return r;
            }
        });
        server.get("/api/archive/file", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                File f = archiveFile(c.q("path", null));
                List<String> chain = chainOf(Json.parse(c.q("chain", "[]")));
                String entry = c.q("entry", null);
                File extracted = ArchiveBrowser.extract(f, chain, entry);
                return new MediaStream(extracted, MediaTypes.mimeOf(entry));
            }
        });

        // v3.18.0 wxr：压缩包内文本条目**原地回写**。
        // 这是"打开 jar 改一行配置再存回去"的闭环，此前这条路是断的——
        // 压缩包浏览模式一律只读，用户只能解压到磁盘改完再重新打包。
        server.post("/api/archive/write", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                String entry = str(in.get("entry"));
                String text = in.get("text") == null ? "" : String.valueOf(in.get("text"));
                String enc = str(in.get("encoding"));
                // 改包是不可逆操作：先落一份原版到保险库（幂等，失败不挡写）
                try {
                    HistoryStore.beforeWrite(f);
                } catch (Exception ex) {
                    Log.warn("history", "回写压缩包前备份失败（本次保存仍继续）: " + f + " (" + ex + ")");
                }
                Map<String, Object> r = ArchiveBrowser.writeText(f, chain, entry, text, enc);
                r.put("path", f.getAbsolutePath());
                r.put("mtime", f.lastModified());
                return r;
            }
        });

        // v3.18.0 wxr：把包内条目导出到磁盘（二进制条目用外部工具改，或做备份）
        server.post("/api/archive/export", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                File f = archiveFile(str(in.get("path")));
                List<String> chain = chainOf(in.get("chain"));
                String entry = str(in.get("entry"));
                String dest = str(in.get("dest"));
                if (dest == null || dest.trim().isEmpty()) throw new IllegalArgumentException("缺少目标路径");
                File out = ArchiveBrowser.exportEntry(f, chain, entry, new File(dest.trim()));
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("dest", out.getAbsolutePath());
                r.put("size", out.length());
                return r;
            }
        });

        // v3.10.0 wxr：基础 XLSX 单元格编辑（值 / 公式），只改目标 sheet 与重算标记
        // v3.10.4 wxr：写回前后都用同一套结构校验器，供界面主动校验 / 结果展示。
        server.get("/api/document/validate", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                String path = c.q("path", null);
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                List<String> problems = OfficeValidator.validate(f);
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("path", f.getAbsolutePath());
                r.put("valid", problems.isEmpty());
                r.put("problems", LocalApiServer.arr(new ArrayList<Object>(problems)));
                return r;
            }
        });

        server.post("/api/document/edit-cell", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String path = str(in.get("path"));
                String sheet = str(in.get("sheet"));
                String ref = str(in.get("ref"));
                String value = str(in.get("value"));
                boolean formula = in.get("formula") == Boolean.TRUE
                        || "true".equalsIgnoreCase(str(in.get("formula")));
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                File f = new File(path.trim());
                if (!f.isFile()) throw new IllegalArgumentException("文件不存在: " + path);
                File backup = OfficeEdit.editCell(f, sheet, ref, value, formula);
                UserData.addRecent(f.getAbsolutePath());
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("path", f.getAbsolutePath());
                r.put("sheet", sheet);
                r.put("ref", ref);
                r.put("validated", true);
                r.put("backup", backup == null ? "" : backup.getAbsolutePath());
                return r;
            }
        });

        // 独立文件保存：办公文档只读；纯文本写回原路径（原编码由前端传入）
        server.post("/api/document/write", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> in = c.json();
                String path = str(in.get("path"));
                String text = str(in.get("text"));
                if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("缺少 path");
                if (text == null) throw new IllegalArgumentException("缺少 text");
                File f = new File(path.trim());
                if (OfficeText.isOffice(f))
                    throw new IllegalStateException("办公文档为只读预览，请用原软件修改后重新打开");
                java.nio.charset.Charset cs = java.nio.charset.Charset.forName(
                        str(in.get("encoding")) == null ? "UTF-8" : str(in.get("encoding")));
                // v3.12.0：写回前留「保存前」版本，失败不影响保存本身
                try {
                    HistoryStore.beforeWrite(f);
                } catch (Exception ex) {
                    Log.warn("history", "保存前备份失败（本次保存仍继续）: " + f + " (" + ex + ")");
                }
                java.nio.file.Files.write(f.toPath(), text.getBytes(cs));
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("path", f.getAbsolutePath());
                return r;
            }
        });

        // wxr 2026-12-06：最近打开（与 Swing 共用 UserData）
        server.get("/api/recent", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                Map<String, Object> r = LocalApiServer.map("ok", true);
                r.put("recents", LocalApiServer.arr(new ArrayList<Object>(UserData.recents())));
                return r;
            }
        });
        server.post("/api/recent/clear", new LocalApiServer.Handler() {
            public Object handle(LocalApiServer.Ctx c) throws Exception {
                UserData.clearRecents();
                return LocalApiServer.map("ok", true);
            }
        });
    }

    /**
     * v3.20.0：把包内单个 .class 条目变成 Java 源码，不要求用户先「作为工程打开」。
     *
     * 复用 ArchiveBrowser.extract() 的缓存路径（同一 archive+entry 命中同一临时文件），
     * 再把这一个 class 直接喂给引擎，绕开 Project 的工程相对路径匹配。
     * 对 jar / war / apk 里的嵌套 jar 同样有效——chain 负责逐级下钻。
     */
    static Map<String, Object> decompileEntry(File archive, List<String> chain, String entry, Engine engine)
            throws Exception {
        if (entry == null || entry.trim().isEmpty()) throw new IllegalArgumentException("缺少 entry");
        String name = entry.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".class"))
            throw new IllegalArgumentException("只支持 .class 条目反编译: " + name);

        File extracted = ArchiveBrowser.extract(archive, chain, entry);
        if (engine == null || !engine.available())
            throw new IllegalStateException(engine == null ? "未选择反编译引擎" : engine.unavailableReason());

        /*
         * 不能走 Project.open(extracted)：Project 会把单 class 解包到自己的 workDir，
         * 但 ensureDecompiled() 用的是工程相对路径（com/foo/Bar.class），
         * 这里只有裸的 Bar.class，collectGroup() 找不到 → 报「找不到 class 文件」。
         * 直接把这一个文件喂给引擎，拿到 .java 就走，路径问题从根上不存在。
         */
        File tmp = java.nio.file.Files.createTempDirectory("cc-archive-decompile-").toFile();
        File src = null;
        try {
            List<File> produced = engine.decompileFiles(
                    java.util.Collections.singletonList(extracted), new File(tmp, "out"), null);
            String want = name.substring(0, name.length() - 6) + ".java";
            if (produced != null) {
                for (File f : produced) {
                    if (f != null && f.isFile() && f.getName().equals(want)) {
                        src = f;
                        break;
                    }
                }
            }
            if (src == null) throw new IOException("引擎未产出 " + want + "（该类可能无法反编译）");
            byte[] got = java.nio.file.Files.readAllBytes(src.toPath());
            return result(got, entry, name, engine);
        } finally {
            // 源码已经读进内存，临时目录不必留（extracted 由 ArchiveBrowser 自己缓存）
            try {
                cn.wxr.decompiler.core.IoUtil.deleteDir(tmp);
            } catch (Exception ignored) {
                /* 临时目录清不掉不影响结果，系统重启后会随临时目录一起回收 */
            }
        }
    }

    private static Map<String, Object> result(byte[] raw, String entry, String name, Engine engine) {
        String source = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
        Map<String, Object> r = LocalApiServer.map("ok", true);
        r.put("source", source);
        r.put("entry", entry);
        r.put("name", name);
        r.put("engine", engine.name());
        r.put("size", raw.length);
        return r;
    }

}
