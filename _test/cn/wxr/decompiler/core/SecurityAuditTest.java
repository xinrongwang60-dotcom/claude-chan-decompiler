/**
 * SecurityAuditTest —— 一键安全审计引擎回归
 *
 * 开发者：wxr
 * 联系邮箱：2807660832@qq.com
 * 更新时间：2026-12-09（v3.17.0）
 *
 * 【为什么需要这个测试】
 *   审计引擎的价值全在"该报的报、不该泄的不泄"。
 *   夹具 _test/fixtures/audit-demo.jar 里故意放了私钥、AWS Key、JDBC 口令、
 *   明文 HTTP、路径穿越、DES/MD5、命令执行、反射、动态加载、反序列化，
 *   任何一条规则失效或脱敏失效，用户拿到的报告就是错的或危险的。
 *
 * 【覆盖】
 *   1) 12 类规则全部能命中
 *   2) 报告里绝不出现明文口令/密钥（脱敏必须生效）
 *   3) 评分与等级随严重度下降
 *   4) Markdown 报告结构完整、JSON 可序列化
 *   5) 空目标不崩（无 class 的包给出告警而不是异常）
 */
package cn.wxr.decompiler.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class SecurityAuditTest {

    static int pass = 0;
    static int fail = 0;

    static void check(String name, boolean ok, String why) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name);
        } else {
            fail++;
            System.out.println("  FAIL  " + name + " :: " + why);
        }
    }

    static SecurityAudit.Finding find(SecurityAudit.Report r, String rule) {
        for (SecurityAudit.Finding f : r.findings) if (rule.equals(f.rule)) return f;
        return null;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== SecurityAuditTest ===");

        // ---------- 1) 脱敏工具（纯函数） ----------
        String masked = SecurityAudit.mask("AKIAIOSFODNN7EXAMPLE");
        check("mask 保留前 4 位并隐藏其余", masked.startsWith("AKIA") && !masked.contains("IOSFODNN7EXAMPLE"),
                "实际=" + masked);
        String mu = SecurityAudit.maskUrl("jdbc:mysql://h/db?password=Sup3rS3cret&useSSL=false");
        check("maskUrl 打码 password 值", mu.contains("password=****") && !mu.contains("Sup3rS3cret"),
                "实际=" + mu);
        String ma = SecurityAudit.maskAssign("api_key=abcdef1234567890");
        check("maskAssign 只保留键名", ma.contains("****") && !ma.contains("abcdef1234567890"),
                "实际=" + ma);

        // ---------- 2) 夹具审计 ----------
        File jar = new File("_test/fixtures/audit-demo.jar");
        if (!jar.isFile()) {
            check("夹具 audit-demo.jar 存在", false, "路径=" + jar.getAbsolutePath());
            System.out.println("RESULT pass=" + pass + " fail=" + fail);
            System.exit(1);
        }
        SecurityAudit.Report r = SecurityAudit.run(jar);
        check("扫描到 class", r.classes >= 2, "classes=" + r.classes);
        check("扫描到字符串常量", r.strings > 5, "strings=" + r.strings);

        String[][] expects = {
                {"SECRET_PRIVATE_KEY", "私钥"},
                {"SECRET_CLOUD_KEY", "云密钥"},
                {"SECRET_JDBC", "JDBC 口令"},
                {"SECRET_ASSIGN", "key=value"},
                {"EXEC_COMMAND", "命令执行"},
                {"DESER_OBJECT", "反序列化"},
                {"DYN_LOAD", "动态加载"},
                {"REFLECT", "反射"},
                {"CRYPTO_WEAK", "弱加密"},
                {"NET_HTTP", "明文 HTTP"},
                {"PATH_TRAVERSAL", "路径穿越"},
                {"NET_IP", "硬编码 IP"},
        };
        for (String[] e : expects) {
            SecurityAudit.Finding f = find(r, e[0]);
            check("命中规则 " + e[0] + "（" + e[1] + "）", f != null && f.count > 0,
                    f == null ? "未命中" : "count=0");
        }

        // ---------- 3) 严重度与评分 ----------
        SecurityAudit.Finding pk = find(r, "SECRET_PRIVATE_KEY");
        check("私钥判为 critical", pk != null && "critical".equals(pk.severity),
                pk == null ? "null" : pk.severity);
        check("存在多条高危时评分应显著下降", r.score < 60, "score=" + r.score);
        check("等级为 D 或 E", "D".equals(r.grade) || "E".equals(r.grade), "grade=" + r.grade);
        check("findings 按严重度排序（critical 在最前）",
                !r.findings.isEmpty() && "critical".equals(r.findings.get(0).severity),
                r.findings.isEmpty() ? "空" : r.findings.get(0).severity);

        // ---------- 4) 脱敏必须生效（关键安全断言） ----------
        String md = r.toMarkdown();
        boolean leaked = md.contains("Sup3rS3cret") || md.contains("IOSFODNN7EXAMPLE")
                || md.contains("abcdef1234567890") || md.contains("MIIEowIBAAKCAQEA");
        check("报告不泄露任何明文密钥/口令", !leaked, "报告中出现明文敏感值");
        boolean allMasked = true;
        for (SecurityAudit.Finding f : r.findings) {
            for (SecurityAudit.Evidence ev : f.evidence) {
                if (ev.snippet != null && (ev.snippet.contains("Sup3rS3cret")
                        || ev.snippet.contains("IOSFODNN7EXAMPLE"))) allMasked = false;
            }
        }
        check("证据片段同样脱敏", allMasked, "证据含明文");

        // ---------- 5) 报告结构 ----------
        check("Markdown 有标题与评分", md.contains("安全审计报告") && md.contains("风险评分"),
                "缺少标题/评分段");
        check("Markdown 有修复建议", md.contains("修复建议"), "缺少修复建议");
        List<String> rules = new ArrayList<String>();
        for (SecurityAudit.Finding f : r.findings) rules.add(f.rule);
        check("规则不重复（聚合而非逐条堆）", rules.size() == new java.util.HashSet<String>(rules).size(),
                "存在重复规则");
        String json = Json.write(r.toMap());
        check("toMap 可被 Json 序列化", json.contains("\"findings\"") && json.contains("\"score\""),
                "序列化异常");
        check("JSON 同样不含明文密钥", !json.contains("Sup3rS3cret"), "JSON 泄露");

        // ---------- 6) 空目标健壮性 ----------
        File tmp = File.createTempFile("empty-audit", ".jar");
        tmp.deleteOnExit();
        java.util.jar.JarOutputStream jos = new java.util.jar.JarOutputStream(
                new java.io.FileOutputStream(tmp));
        jos.close();
        SecurityAudit.Report empty = SecurityAudit.run(tmp);
        check("空包不抛异常且给出告警", empty.warnings.size() > 0, "warnings=" + empty.warnings.size());
        check("空包评分 100 / 等级 A", empty.score == 100 && "A".equals(empty.grade),
                empty.score + "/" + empty.grade);

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
