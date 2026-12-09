/**
 * SecurityAudit —— 一键安全审计引擎（v3.17.0）
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-09
 *
 * 【定位】
 * AiTools.securityHints 给的是"线索清单"（给人看的文本），本类是它的结构化升级：
 * 每条命中都带 规则 ID / 严重度 / 证据（类 + 脱敏片段）/ 修复建议，
 * 并汇总成可评分的报告，供 GUI 面板、CLI（--audit）、MCP/AI 工具、IDE 插件共用。
 *
 * 【扫描维度】
 *   凭据泄露   私钥块 / AWS / Google / GitHub Token / JWT / JDBC 口令 / key=value
 *   命令执行   Runtime.exec / ProcessBuilder.start
 *   反序列化   ObjectInputStream.readObject
 *   动态加载   DexClassLoader / URLClassLoader / ClassLoader.defineClass
 *   反射       Class.forName / Method.invoke / setAccessible
 *   弱加密     DES / ECB / MD5 / SHA-1
 *   明文传输   http:// 非本机地址
 *   路径穿越   ../ 拼接
 *   WebView    addJavascriptInterface / setJavaScriptEnabled
 *   存储       MODE_WORLD_READABLE / 外部存储
 *   已知风险库 fastjson / log4j 1.x / commons-collections / xstream / shiro
 *
 * 【重要】静态扫描只代表"值得人工复核"，不等于确认漏洞；报告里对密钥一律脱敏。
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SecurityAudit {

    private SecurityAudit() {
    }

    /** 单条证据：来自哪个类、命中了什么（密钥已脱敏）。 */
    public static final class Evidence {
        public final String cls;
        public final String snippet;

        Evidence(String cls, String snippet) {
            this.cls = cls;
            this.snippet = snippet;
        }
    }

    /** 一条规则命中（同类证据聚合）。 */
    public static final class Finding {
        public final String rule;
        public final String severity;   // critical / high / medium / low / info
        public final String category;   // secret / exec / deser / dynload / reflect / crypto / network / traversal / webview / storage / library
        public final String title;
        public final String detail;
        public final String remediation;
        public final int weight;        // 扣分权重
        public int count;
        public final List<Evidence> evidence = new ArrayList<Evidence>();

        Finding(String rule, String severity, String category, String title, String detail,
                String remediation, int weight) {
            this.rule = rule;
            this.severity = severity;
            this.category = category;
            this.title = title;
            this.detail = detail;
            this.remediation = remediation;
            this.weight = weight;
        }

        void hit(String cls, String snippet) {
            count++;
            if (evidence.size() < 12) evidence.add(new Evidence(cls, snippet));
        }
    }

    /** 第三方库清单项。 */
    public static final class Library {
        public final String name;
        public final String prefix;
        public int classes;

        Library(String name, String prefix, int classes) {
            this.name = name;
            this.prefix = prefix;
            this.classes = classes;
        }
    }

    /** 审计报告。 */
    public static final class Report {
        public String target = "";
        public long generatedAt;
        public int classes;
        public int strings;
        public long durationMs;
        public int score = 100;
        public String grade = "A";
        public final Map<String, Integer> summary = new LinkedHashMap<String, Integer>();
        public final List<Finding> findings = new ArrayList<Finding>();
        public final List<Library> libraries = new ArrayList<Library>();
        public final List<String> warnings = new ArrayList<String>();

        /** 转成可直接被 LocalApiServer 序列化的 Map。 */
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("ok", true);
            m.put("target", target);
            m.put("generatedAt", generatedAt);
            m.put("durationMs", durationMs);
            Map<String, Object> st = new LinkedHashMap<String, Object>();
            st.put("classes", classes);
            st.put("strings", strings);
            m.put("stats", st);
            m.put("score", score);
            m.put("grade", grade);
            m.put("summary", new LinkedHashMap<String, Object>(summary));
            List<Object> fs = new ArrayList<Object>();
            for (Finding f : findings) {
                Map<String, Object> fm = new LinkedHashMap<String, Object>();
                fm.put("rule", f.rule);
                fm.put("severity", f.severity);
                fm.put("category", f.category);
                fm.put("title", f.title);
                fm.put("detail", f.detail);
                fm.put("remediation", f.remediation);
                fm.put("count", f.count);
                List<Object> evs = new ArrayList<Object>();
                for (Evidence e : f.evidence) {
                    Map<String, Object> em = new LinkedHashMap<String, Object>();
                    em.put("cls", e.cls);
                    em.put("snippet", e.snippet);
                    evs.add(em);
                }
                fm.put("evidence", evs);
                fs.add(fm);
            }
            m.put("findings", fs);
            List<Object> ls = new ArrayList<Object>();
            for (Library l : libraries) {
                Map<String, Object> lm = new LinkedHashMap<String, Object>();
                lm.put("name", l.name);
                lm.put("prefix", l.prefix);
                lm.put("classes", l.classes);
                ls.add(lm);
            }
            m.put("libraries", ls);
            m.put("warnings", new ArrayList<Object>(warnings));
            return m;
        }

        /** 导出 Markdown 报告（GUI「导出报告」/ CLI --audit --md 用）。 */
        public String toMarkdown() {
            StringBuilder sb = new StringBuilder();
            sb.append("# 安全审计报告 · ").append(target).append("\n\n");
            sb.append("- 生成时间：").append(java.time.LocalDateTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append('\n');
            sb.append("- 风险评分：**").append(score).append(" / 100**（等级 ").append(grade).append("）\n");
            sb.append("- 扫描范围：").append(classes).append(" 个类 / ").append(strings).append(" 条字符串常量\n");
            sb.append("- 耗时：").append(durationMs).append(" ms\n\n");
            sb.append("| 严重度 | 数量 |\n|---|---:|\n");
            for (String k : Arrays.asList("critical", "high", "medium", "low", "info")) {
                sb.append("| ").append(labelOf(k)).append(" | ").append(nvl(summary.get(k))).append(" |\n");
            }
            sb.append('\n');
            if (findings.isEmpty()) {
                sb.append("## 结论\n\n未发现需要关注的问题。\n");
            } else {
                sb.append("## 发现明细\n\n");
                int i = 1;
                for (Finding f : findings) {
                    sb.append("### ").append(i++).append(". [").append(labelOf(f.severity)).append("] ")
                            .append(f.title).append("（").append(f.count).append(" 处）\n\n");
                    sb.append(f.detail).append("\n\n");
                    if (!f.evidence.isEmpty()) {
                        sb.append("证据：\n\n```\n");
                        for (Evidence e : f.evidence) sb.append(e.cls).append("  →  ").append(e.snippet).append('\n');
                        if (f.count > f.evidence.size()) sb.append("… 另有 ").append(f.count - f.evidence.size()).append(" 处\n");
                        sb.append("```\n\n");
                    }
                    sb.append("**修复建议**：").append(f.remediation).append("\n\n");
                }
            }
            if (!libraries.isEmpty()) {
                sb.append("## 第三方依赖\n\n| 库 | 包前缀 | 类数 |\n|---|---|---:|\n");
                for (Library l : libraries) {
                    sb.append("| ").append(l.name).append(" | `").append(l.prefix).append("` | ").append(l.classes).append(" |\n");
                }
                sb.append('\n');
            }
            if (!warnings.isEmpty()) {
                sb.append("## 扫描告警\n\n");
                for (String w : warnings) sb.append("- ").append(w).append('\n');
                sb.append('\n');
            }
            sb.append("---\n\n> 静态扫描仅用于定位「值得人工复核」的位置，不构成漏洞确认；"
                    + "报告中敏感值均已脱敏。\n");
            return sb.toString();
        }
    }

    private static int nvl(Integer v) {
        return v == null ? 0 : v.intValue();
    }

    private static String labelOf(String sev) {
        if ("critical".equals(sev)) return "严重";
        if ("high".equals(sev)) return "高危";
        if ("medium".equals(sev)) return "中危";
        if ("low".equals(sev)) return "低危";
        return "提示";
    }

    // ================= 规则定义 =================

    private static final Pattern P_PRIVATE_KEY =
            Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----");
    private static final Pattern P_AWS_KEY =
            Pattern.compile("\\b(?:AKIA|ASIA)[0-9A-Z]{16}\\b");
    private static final Pattern P_GOOGLE_KEY =
            Pattern.compile("AIza[0-9A-Za-z_\\-]{35}");
    private static final Pattern P_GITHUB_TOKEN =
            Pattern.compile("gh[pousr]_[A-Za-z0-9]{36,}");
    private static final Pattern P_JWT =
            Pattern.compile("eyJ[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}");
    private static final Pattern P_JDBC_PW =
            Pattern.compile("(?i)jdbc:[a-z0-9]+://[^\"'\\s]*(?:password|pwd)\\s*=\\s*[^&\"'\\s]+");
    private static final Pattern P_KEY_ASSIGN =
            Pattern.compile("(?i)(?:api[_-]?key|secret|token|passwd|password|pwd|access[_-]?key"
                    + "|private[_-]?key|client[_-]?secret)\\s*[=:]\\s*[^\\s\"']{6,}");
    private static final Pattern P_HTTP_PLAIN =
            Pattern.compile("^http://", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_LOCAL_HOST =
            Pattern.compile("(?i)^http://(localhost|127\\.0\\.0\\.1|0\\.0\\.0\\.0|\\[::1\\])");
    private static final Pattern P_IPV4 =
            Pattern.compile("\\b(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\b");
    private static final Pattern P_TRAVERSAL =
            Pattern.compile("\\.\\./|\\.\\.\\\\");

    /** 已知高风险库：前缀 → {显示名, 说明, 修复建议}。 */
    private static final String[][] RISKY_LIBS = {
            {"com/alibaba/fastjson", "fastjson",
                    "fastjson 1.x 存在多个反序列化 RCE（autoType）。",
                    "升级到 fastjson 1.2.83+ 或 fastjson2，并开启 safeMode；确认 autoType 未开放。"},
            {"org/apache/log4j", "Log4j 1.x",
                    "Log4j 1.x 已停止维护，存在 JMSAppender 反序列化等问题。",
                    "迁移到 log4j2（2.17.1+）或 logback，并移除 log4j 1.x 依赖。"},
            {"org/apache/commons/collections", "Commons Collections",
                    "3.2.1 及更早版本的 InvokerTransformer 可被利用构造反序列化链。",
                    "升级到 3.2.2+ 或 4.x，或在反序列化入口启用白名单过滤。"},
            {"com/thoughtworks/xstream", "XStream",
                    "XStream 历史版本反序列化漏洞较多。",
                    "升级到 1.4.20+ 并配置 allowTypes 白名单。"},
            {"org/apache/shiro", "Apache Shiro",
                    "Shiro 默认 rememberMe 密钥曾导致反序列化 RCE。",
                    "升级到最新版，并替换默认 rememberMe 密钥。"},
            {"org/yaml/snakeyaml", "SnakeYAML",
                    "旧版本 SnakeYAML 的 Constructor 可触发任意类实例化。",
                    "升级到 2.0+，使用 SafeConstructor 解析不可信 YAML。"},
    };

    /** 常见第三方库识别（包前缀 → 名称），用于依赖清单。 */
    private static final String[][] KNOWN_LIBS = {
            {"okhttp3/", "OkHttp"}, {"retrofit2/", "Retrofit"}, {"com/squareup/", "Square"},
            {"com/google/gson", "Gson"}, {"com/fasterxml/jackson", "Jackson"},
            {"com/alibaba/fastjson", "fastjson"}, {"org/json", "org.json"},
            {"org/apache/commons", "Apache Commons"}, {"org/springframework", "Spring"},
            {"io/netty", "Netty"}, {"androidx/", "AndroidX"}, {"android/support", "Android Support"},
            {"com/google/android/material", "Material Components"},
            {"kotlin/", "Kotlin stdlib"}, {"org/bouncycastle", "BouncyCastle"},
            {"org/slf4j", "SLF4J"}, {"ch/qos/logback", "Logback"}, {"org/apache/log4j", "Log4j 1.x"},
            {"com/google/protobuf", "Protobuf"}, {"io/reactivex", "RxJava"},
            {"org/apache/http", "Apache HttpClient"}, {"com/bumptech/glide", "Glide"},
            {"com/facebook", "Facebook SDK"}, {"com/tencent", "Tencent SDK"},
            {"com/alipay", "Alipay SDK"}, {"com/umeng", "Umeng SDK"},
            {"org/jetbrains", "JetBrains Annotations"}, {"com/intellij", "IntelliJ Platform"},
            {"org/objectweb/asm", "ASM"}, {"net/bytebuddy", "ByteBuddy"},
    };

    // ================= 主流程 =================

    /** 审计入口：传入 jar / war / apk / 目录 / 单个 class。 */
    public static Report run(File input) throws Exception {
        long t0 = System.currentTimeMillis();
        Report r = new Report();
        r.target = input == null ? "" : input.getName();
        r.generatedAt = System.currentTimeMillis();

        Project p = Project.open(input, null);
        try {
            // 规则表：按固定顺序建立，保证输出稳定
            Map<String, Finding> rules = new LinkedHashMap<String, Finding>();
            rules.put("SECRET_PRIVATE_KEY", new Finding("SECRET_PRIVATE_KEY", "critical", "secret",
                    "硬编码私钥", "字节码字符串常量中出现 PEM 私钥块，任何拿到包的人都能直接使用。",
                    "把私钥移出代码，改用密钥管理服务或运行时注入；并立即轮换该密钥。", 30));
            rules.put("SECRET_CLOUD_KEY", new Finding("SECRET_CLOUD_KEY", "critical", "secret",
                    "云服务密钥硬编码", "命中 AWS / Google / GitHub 等云平台密钥特征。",
                    "吊销并轮换该凭据，改为环境变量或密钥托管；检查是否已随包外泄。", 28));
            rules.put("SECRET_JWT", new Finding("SECRET_JWT", "high", "secret",
                    "硬编码 JWT", "字符串常量中出现 JWT 结构，可能是长期有效的令牌。",
                    "改为运行时获取短期令牌；如为测试令牌，确认不会进入生产包。", 16));
            rules.put("SECRET_JDBC", new Finding("SECRET_JDBC", "critical", "secret",
                    "数据库连接串含口令", "JDBC URL 中直接拼接了 password/pwd 参数。",
                    "改用连接池配置或密钥管理；限制该数据库账号权限并轮换口令。", 26));
            rules.put("SECRET_ASSIGN", new Finding("SECRET_ASSIGN", "high", "secret",
                    "疑似口令/密钥赋值", "出现 password=、apiKey= 等赋值形式的字面量。",
                    "确认是否为真实凭据；真实凭据请外置并轮换，误报可在规则里加白名单。", 14));
            rules.put("EXEC_COMMAND", new Finding("EXEC_COMMAND", "high", "exec",
                    "命令执行调用", "使用 Runtime.exec / ProcessBuilder.start，若参数可控则可被命令注入。",
                    "避免拼接外部输入；使用参数数组形式并对白名单校验。", 14));
            rules.put("DESER_OBJECT", new Finding("DESER_OBJECT", "high", "deser",
                    "Java 原生反序列化", "使用 ObjectInputStream.readObject，可被构造 gadget 链利用。",
                    "改用 JSON 等安全协议；必须反序列化时启用 ObjectInputFilter 白名单。", 14));
            rules.put("DYN_LOAD", new Finding("DYN_LOAD", "high", "dynload",
                    "动态加载代码", "使用 DexClassLoader / URLClassLoader / defineClass，可能加载外部字节码。",
                    "确认加载来源可信并校验签名；避免从可写目录或网络直接加载。", 12));
            rules.put("WEBVIEW_JS", new Finding("WEBVIEW_JS", "high", "webview",
                    "WebView 暴露 JS 接口", "addJavascriptInterface 在旧版 Android 上可被页面脚本调用任意方法。",
                    "仅对可信页面启用，配合 @JavascriptInterface 与 minSdk>=17；优先用 WebMessage。", 14));
            rules.put("CRYPTO_WEAK", new Finding("CRYPTO_WEAK", "medium", "crypto",
                    "弱加密算法", "使用 DES / ECB / MD5 / SHA-1 等已不推荐的算法。",
                    "改用 AES-GCM 与 SHA-256；口令散列用 bcrypt/scrypt/Argon2。", 8));
            rules.put("NET_HTTP", new Finding("NET_HTTP", "medium", "network",
                    "明文 HTTP 传输", "存在非本机 http:// 地址，数据可能被中间人窃听或篡改。",
                    "改用 HTTPS 并校验证书；必要时配置 networkSecurityConfig 禁止明文。", 6));
            rules.put("PATH_TRAVERSAL", new Finding("PATH_TRAVERSAL", "medium", "traversal",
                    "路径穿越特征", "字符串中出现 ../ 拼接，若用于文件操作可能导致越权读写。",
                    "对路径做规范化并校验是否落在允许根目录内。", 6));
            rules.put("REFLECT", new Finding("REFLECT", "low", "reflect",
                    "反射调用", "使用 Class.forName / Method.invoke，混淆与加固场景常见，也可能是插件机制。",
                    "确认反射目标来自可信来源；对类名做白名单校验。", 3));
            rules.put("NET_IP", new Finding("NET_IP", "low", "network",
                    "硬编码 IP 地址", "代码中写死 IPv4 地址，环境迁移或内网探测时值得关注。",
                    "改为域名或配置项；内网地址请确认是否应随包发布。", 3));
            rules.put("STORAGE_PUBLIC", new Finding("STORAGE_PUBLIC", "medium", "storage",
                    "不安全存储位置", "使用外部存储或全局可读模式，其他应用可能读取数据。",
                    "改用应用私有目录，敏感数据加密后再落盘。", 8));

            Set<String> libPrefixHits = new LinkedHashSet<String>();
            Map<String, Integer> libCount = new LinkedHashMap<String, Integer>();

            for (String rel : p.classRels()) {
                byte[] b = AiTools.classBytes(p, rel);
                if (b == null) continue;
                ClassSummary cs = ClassSummary.parse(b);
                BytecodeRefs br = BytecodeRefs.parse(b);
                String jn = cs != null ? Descriptors.javaName(cs.name) : rel;
                r.classes++;
                if (cs != null) {
                    for (String s : cs.strings) {
                        r.strings++;
                        scanString(s, jn, rules);
                    }
                    scanCrypto(cs, jn, rules);
                }
                if (br != null) scanRefs(br, jn, rules, libPrefixHits, libCount);
            }

            // 已知高风险库
            for (String[] risky : RISKY_LIBS) {
                if (!libPrefixHits.contains(risky[0])) continue;
                Finding f = new Finding("RISKY_LIB_" + risky[1].toUpperCase().replace(' ', '_').replace('.', '_'),
                        "high", "library", "已知高风险依赖：" + risky[1], risky[2], risky[3], 12);
                f.hit("（依赖引用）", risky[1] + " 包被 " + libCount.get(risky[0]) + " 个类引用");
                r.findings.add(f);
            }

            // 汇总：只保留有命中的规则，按严重度排序
            for (Finding f : rules.values()) if (f.count > 0) r.findings.add(f);
            sortFindings(r.findings);

            // 统计 + 评分
            for (String sev : Arrays.asList("critical", "high", "medium", "low", "info")) {
                int n = 0;
                for (Finding f : r.findings) if (sev.equals(f.severity)) n += f.count;
                r.summary.put(sev, n);
            }
            r.score = score(r.findings);
            r.grade = grade(r.score);

            // 依赖清单（按类数降序）
            for (String[] lib : KNOWN_LIBS) {
                Integer c = libCount.get(lib[0]);
                if (c != null && c > 0) r.libraries.add(new Library(lib[1], lib[0], c.intValue()));
            }
            java.util.Collections.sort(r.libraries, new java.util.Comparator<Library>() {
                public int compare(Library a, Library b) {
                    return b.classes - a.classes;
                }
            });

            if (p.classRels().isEmpty()) {
                r.warnings.add("未找到 class 文件：目标可能不是 Java 包，或需要先解包。");
            }
        } finally {
            r.durationMs = System.currentTimeMillis() - t0;
        }
        return r;
    }

    // ================= 字符串规则 =================

    private static void scanString(String s, String jn, Map<String, Finding> rules) {
        if (s == null || s.isEmpty()) return;

        if (P_PRIVATE_KEY.matcher(s).find()) {
            rules.get("SECRET_PRIVATE_KEY").hit(jn, "-----BEGIN … PRIVATE KEY-----（已隐藏）");
        }
        if (P_AWS_KEY.matcher(s).find()) {
            rules.get("SECRET_CLOUD_KEY").hit(jn, "AWS AccessKeyId: " + mask(s));
        }
        if (P_GOOGLE_KEY.matcher(s).find()) {
            rules.get("SECRET_CLOUD_KEY").hit(jn, "Google API Key: " + mask(s));
        }
        if (P_GITHUB_TOKEN.matcher(s).find()) {
            rules.get("SECRET_CLOUD_KEY").hit(jn, "GitHub Token: " + mask(s));
        }
        if (s.length() > 24 && P_JWT.matcher(s).find()) {
            rules.get("SECRET_JWT").hit(jn, "JWT: " + mask(s));
        }
        if (P_JDBC_PW.matcher(s).find()) {
            rules.get("SECRET_JDBC").hit(jn, maskUrl(s));
        } else if (P_KEY_ASSIGN.matcher(s).find() && s.length() <= 300) {
            rules.get("SECRET_ASSIGN").hit(jn, maskAssign(s));
        }
        if (P_HTTP_PLAIN.matcher(s).find() && !P_LOCAL_HOST.matcher(s).find()) {
            rules.get("NET_HTTP").hit(jn, clip(s, 110));
        }
        if (s.indexOf("../") >= 0 || s.indexOf("..\\") >= 0) {
            if (P_TRAVERSAL.matcher(s).find()) rules.get("PATH_TRAVERSAL").hit(jn, clip(s, 90));
        }
        // 硬编码 IP：内网网段做子串匹配（JDBC/URL 里嵌的也算），
        // 公网地址只在「整条字符串就是一个 IP」时报告，避免把版本号 1.2.3.4 全报出来。
        if (s.length() <= 300) {
            Matcher m = P_IPV4.matcher(s);
            while (m.find()) {
                String ip = m.group();
                if (ip.startsWith("0.") || ip.startsWith("127.") || ip.startsWith("255.")) continue;
                boolean whole = s.trim().equals(ip);
                if (isPrivateIp(ip) || whole) {
                    rules.get("NET_IP").hit(jn, ip);
                    break;
                }
            }
        }
    }

    /** 内网 / 保留网段：10/8、172.16/12、192.168/16。 */
    private static boolean isPrivateIp(String ip) {
        String[] p = ip.split("\\.");
        if (p.length != 4) return false;
        int a;
        int b;
        try {
            a = Integer.parseInt(p[0]);
            b = Integer.parseInt(p[1]);
        } catch (NumberFormatException e) {
            return false;
        }
        if (a == 10) return true;
        if (a == 192 && b == 168) return true;
        return a == 172 && b >= 16 && b <= 31;
    }

    // ================= 字节码引用规则 =================

    private static void scanRefs(BytecodeRefs br, String jn, Map<String, Finding> rules,
                                 Set<String> libPrefixHits, Map<String, Integer> libCount) {
        for (String r : br.methodRefs) {
            if (r.contains("Runtime#exec") || r.contains("ProcessBuilder#start")) {
                rules.get("EXEC_COMMAND").hit(jn, r);
            }
            if (r.contains("ObjectInputStream#readObject") || r.contains("ObjectInputStream#readUnshared")) {
                rules.get("DESER_OBJECT").hit(jn, r);
            }
            if (r.contains("ClassLoader#loadClass") || r.contains("ClassLoader#defineClass")
                    || r.contains("DexClassLoader") || r.contains("PathClassLoader")
                    || r.contains("URLClassLoader")) {
                rules.get("DYN_LOAD").hit(jn, r);
            }
            if (r.contains("Class#forName") || r.contains("Method#invoke") || r.contains("Field#set")
                    || r.contains("AccessibleObject#setAccessible")) {
                rules.get("REFLECT").hit(jn, r);
            }
            if (r.contains("addJavascriptInterface") || r.contains("setJavaScriptEnabled")
                    || r.contains("WebSettings#setAllowFileAccess")) {
                rules.get("WEBVIEW_JS").hit(jn, r);
            }
            if (r.contains("Environment#getExternalStorageDirectory")
                    || r.contains("MODE_WORLD_READABLE") || r.contains("MODE_WORLD_WRITEABLE")) {
                rules.get("STORAGE_PUBLIC").hit(jn, r);
            }
        }
        for (String s : br.classRefs) {
            // 依赖清单
            for (String[] lib : KNOWN_LIBS) {
                if (s.startsWith(lib[0])) {
                    libPrefixHits.add(lib[0]);
                    Integer c = libCount.get(lib[0]);
                    libCount.put(lib[0], c == null ? 1 : c + 1);
                    break;
                }
            }
        }
    }

    /**
     * 弱加密单独扫一遍字符串：DES / ECB / MD5 / SHA-1 通常是 Cipher.getInstance 的参数，
     * 放在字符串层判定比看引用更准。
     */
    private static void scanCrypto(ClassSummary cs, String jn, Map<String, Finding> rules) {
        if (cs == null) return;
        for (String s : cs.strings) {
            if (s == null) continue;
            String u = s.toUpperCase();
            if (u.equals("DES") || u.equals("DESEDE") || u.contains("/ECB/") || u.equals("MD5")
                    || u.equals("SHA-1") || u.equals("SHA1") || u.equals("RC4")) {
                rules.get("CRYPTO_WEAK").hit(jn, s);
                return;
            }
        }
    }

    // ================= 评分 =================

    private static void sortFindings(List<Finding> fs) {
        final List<String> order = Arrays.asList("critical", "high", "medium", "low", "info");
        java.util.Collections.sort(fs, new java.util.Comparator<Finding>() {
            public int compare(Finding a, Finding b) {
                int ia = order.indexOf(a.severity);
                int ib = order.indexOf(b.severity);
                if (ia != ib) return ia - ib;
                return b.count - a.count;
            }
        });
    }

    /** 扣分制：每类规则按权重扣分，同类多处命中额外加扣，最低 0 分。 */
    private static int score(List<Finding> fs) {
        int s = 100;
        for (Finding f : fs) {
            int extra = Math.min(8, f.count / 3);
            s -= (f.weight + extra);
        }
        return Math.max(0, Math.min(100, s));
    }

    private static String grade(int score) {
        if (score >= 90) return "A";
        if (score >= 80) return "B";
        if (score >= 70) return "C";
        if (score >= 60) return "D";
        return "E";
    }

    // ================= 脱敏与截断 =================

    /** 密钥脱敏：保留前 4 位与总长度，中间打码。 */
    static String mask(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() <= 8) return "****（长度 " + t.length() + "）";
        return t.substring(0, 4) + "****" + "（长度 " + t.length() + "）";
    }

    /** URL 里的口令段打码：jdbc:mysql://h/db?password=xxx → password=****。 */
    static String maskUrl(String s) {
        String out = s.replaceAll("(?i)((?:password|pwd)\\s*=\\s*)[^&\\s\"']+", "$1****");
        return clip(out, 140);
    }

    /** key=value 形式：只保留键名。 */
    static String maskAssign(String s) {
        String out = s.replaceAll("(?i)((?:api[_-]?key|secret|token|passwd|password|pwd|access[_-]?key"
                + "|private[_-]?key|client[_-]?secret)\\s*[=:]\\s*)[^\\s\"']+", "$1****");
        return clip(out, 140);
    }

    static String clip(String s, int max) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\r', ' ');
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }
}
