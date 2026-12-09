/**
 * AuditDialog —— 安全审计结果窗口
 *
 * 开发者：wxr
 * 更新时间：2026-12-09（v3.17.0）
 *
 * 【渲染取舍】
 * JEditorPane 只认 HTML 3.2，不认 flex/grid。所以版式全部用 table 实现，
 * 颜色用内联 style，保证在亮/暗主题下都看得清。
 *
 * 【为什么不用 DialogWrapperAction】
 * 它是 DialogWrapper 的内部类，不同平台版本的可访问性有差异。
 * 这里用普通 JButton 自建按钮行，只保留 DialogWrapper 的窗口能力，兼容面更宽。
 */
package com.wxr.claudechan

import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.Messages
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.datatransfer.StringSelection
import java.io.File
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JEditorPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.ScrollPaneConstants

/** 审计报告模型（与 CLI --audit 的 JSON 对齐）。 */
data class AuditReport(
    val target: String,
    val path: String,
    val score: Int,
    val grade: String,
    val classes: Int,
    val strings: Int,
    val durationMs: Long,
    val summary: Map<String, Int>,
    val findings: List<Finding>,
    val libraries: List<Pair<String, Int>>,
    val warnings: List<String>
)

data class Finding(
    val rule: String,
    val severity: String,
    val title: String,
    val detail: String,
    val remediation: String,
    val count: Int,
    val evidence: List<Pair<String, String>>
)

object AuditParser {

    fun parse(text: String): AuditReport {
        val root = MiniJson.obj(MiniJson.parse(text))
        val stats = MiniJson.obj(root["stats"])
        val summary = LinkedHashMap<String, Int>()
        val sm = MiniJson.obj(root["summary"])
        for (k in listOf("critical", "high", "medium", "low", "info")) {
            summary[k] = MiniJson.int(sm[k])
        }
        val findings = MiniJson.arr(root["findings"]).map { f ->
            val o = MiniJson.obj(f)
            val ev = MiniJson.arr(o["evidence"]).map { e ->
                val eo = MiniJson.obj(e)
                MiniJson.str(eo["cls"]) to MiniJson.str(eo["snippet"])
            }
            Finding(
                rule = MiniJson.str(o["rule"]),
                severity = MiniJson.str(o["severity"]),
                title = MiniJson.str(o["title"]),
                detail = MiniJson.str(o["detail"]),
                remediation = MiniJson.str(o["remediation"]),
                count = MiniJson.int(o["count"]),
                evidence = ev
            )
        }
        val libs = MiniJson.arr(root["libraries"]).map { l ->
            val lo = MiniJson.obj(l)
            MiniJson.str(lo["name"]) to MiniJson.int(lo["classes"])
        }
        val warns = MiniJson.arr(root["warnings"]).map { MiniJson.str(it) }
        return AuditReport(
            target = MiniJson.str(root["target"]),
            path = MiniJson.str(root["path"]),
            score = MiniJson.int(root["score"]),
            grade = MiniJson.str(root["grade"]),
            classes = MiniJson.int(stats["classes"]),
            strings = MiniJson.int(stats["strings"]),
            durationMs = MiniJson.int(root["durationMs"]).toLong(),
            summary = summary,
            findings = findings,
            libraries = libs,
            warnings = warns
        )
    }
}

class AuditDialog(
    private val report: AuditReport,
    private val myProject: Project?
) : DialogWrapper(myProject, true) {

    private val pane = JEditorPane()

    init {
        title = "安全审计 · ${report.target}"
        setOKButtonText("关闭")
        init()
        pane.contentType = "text/html"
        pane.isEditable = false
        pane.text = renderHtml(report)
        pane.caretPosition = 0
    }

    override fun createCenterPanel(): JComponent {
        val scroll = JScrollPane(pane)
        scroll.verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED

        val bar = JPanel(FlowLayout(FlowLayout.LEFT, 6, 4))
        bar.add(JButton("复制 Markdown").apply {
            addActionListener {
                CopyPasteManager.getInstance().setContents(StringSelection(renderMarkdown(report)))
                Messages.showInfoMessage(myProject, "审计报告已复制到剪贴板", "ClaudeChan")
            }
        })
        bar.add(JButton("导出报告").apply {
            addActionListener { exportReport() }
        })
        bar.add(JButton("重新扫描").apply {
            addActionListener { rescan() }
        })

        val panel = JPanel(BorderLayout())
        panel.add(bar, BorderLayout.NORTH)
        panel.add(scroll, BorderLayout.CENTER)
        panel.preferredSize = Dimension(900, 640)
        return panel
    }

    private fun exportReport() {
        val base = report.target.replace(Regex("\\.[^.]+$"), "")
        val defaultPath = File(File(System.getProperty("user.home")), "audit-$base.md").absolutePath
        val dest = Messages.showInputDialog(
            myProject,
            "报告保存路径：",
            "导出审计报告",
            Messages.getQuestionIcon(),
            defaultPath,
            null
        ) ?: return
        try {
            File(dest).writeText(renderMarkdown(report), Charsets.UTF_8)
            Messages.showInfoMessage(myProject, "已保存：$dest", "ClaudeChan")
        } catch (ex: Exception) {
            Messages.showErrorDialog(myProject, "保存失败：${ex.message}", "ClaudeChan")
        }
    }

    private fun rescan() {
        val target = report.path.ifBlank { report.target }
        val fresh = try {
            val r = ClaudeChanCli.run(listOf("--audit", target))
            AuditParser.parse(r.out)
        } catch (ex: Exception) {
            Messages.showErrorDialog(myProject, "重新扫描失败：${ex.message}", "ClaudeChan")
            return
        }
        pane.text = renderHtml(fresh)
        pane.caretPosition = 0
    }

    companion object {

        private fun sevColor(sev: String): String = when (sev) {
            "critical" -> "#c62828"
            "high" -> "#e65100"
            "medium" -> "#b8860b"
            "low" -> "#607d8b"
            else -> "#78909c"
        }

        fun sevLabel(sev: String): String = when (sev) {
            "critical" -> "严重"
            "high" -> "高危"
            "medium" -> "中危"
            "low" -> "低危"
            else -> "提示"
        }

        private fun esc(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        fun renderHtml(r: AuditReport): String {
            val gradeColor = when (r.grade) {
                "A", "B" -> "#2e7d32"
                "C" -> "#b8860b"
                else -> "#c62828"
            }
            val sb = StringBuilder()
            sb.append("<html><head><style>")
            sb.append("body{font-family:system-ui,'Microsoft YaHei',sans-serif;font-size:12px;padding:6px 10px;}")
            sb.append("h2{font-size:15px;margin:0 0 4px 0;} h3{font-size:13px;margin:14px 0 6px 0;}")
            sb.append(".sub{color:#888;font-size:11px;margin-bottom:10px;}")
            sb.append(".num{font-size:26px;font-weight:bold;} .lvl{color:#888;font-size:11px;}")
            sb.append(".cell{text-align:center;padding:6px 10px;} .cell b{font-size:17px;}")
            sb.append(".cell span{color:#888;font-size:10px;}")
            sb.append(".f{border-left:3px solid #999;padding:6px 10px;margin:6px 0;}")
            sb.append(".f code{font-family:Consolas,monospace;font-size:10px;color:#888;}")
            sb.append(".ev{background:#f5f5f5;padding:5px 8px;margin:4px 0;font-family:Consolas,monospace;font-size:10px;}")
            sb.append(".fix{background:#eef5ff;padding:5px 8px;margin:4px 0;}")
            sb.append(".tag{background:#e8e8e8;padding:0 5px;font-size:10px;}")
            sb.append("</style></head><body>")

            sb.append("<h2>安全审计 · ${esc(r.target)}</h2>")
            sb.append("<div class='sub'>${r.classes} 个类 · ${r.strings} 条字符串常量 · 耗时 ${r.durationMs} ms</div>")

            sb.append("<table cellpadding='0' cellspacing='0'><tr>")
            sb.append("<td class='cell' width='110'><div class='num' style='color:$gradeColor'>${r.score}</div>")
            sb.append("<div class='lvl'>等级 ${esc(r.grade)}</div></td>")
            for (k in listOf("critical", "high", "medium", "low", "info")) {
                sb.append("<td class='cell' width='70'><b style='color:${sevColor(k)}'>${r.summary[k] ?: 0}</b>")
                sb.append("<br/><span>${sevLabel(k)}</span></td>")
            }
            sb.append("</tr></table><hr/>")

            if (r.findings.isEmpty()) {
                sb.append("<p>未发现需要关注的问题。</p>")
            } else {
                sb.append("<h3>发现明细（按严重度排序）</h3>")
                for (f in r.findings) {
                    sb.append("<div class='f' style='border-left-color:${sevColor(f.severity)}'>")
                    sb.append("<b>${esc(f.title)}</b> <span class='tag'>×${f.count}</span> ")
                    sb.append("<code>${esc(f.rule)}</code>")
                    sb.append("<div>${esc(f.detail)}</div>")
                    if (f.evidence.isNotEmpty()) {
                        sb.append("<div class='ev'>")
                        for ((cls, snip) in f.evidence) {
                            sb.append("${esc(cls)} → ${esc(snip)}<br/>")
                        }
                        if (f.count > f.evidence.size) {
                            sb.append("… 另有 ${f.count - f.evidence.size} 处")
                        }
                        sb.append("</div>")
                    }
                    sb.append("<div class='fix'><b>修复建议</b> ${esc(f.remediation)}</div>")
                    sb.append("</div>")
                }
            }

            if (r.libraries.isNotEmpty()) {
                sb.append("<h3>第三方依赖（${r.libraries.size}）</h3><div>")
                for ((name, n) in r.libraries.take(20)) {
                    sb.append("<span class='tag'>${esc(name)} $n</span> ")
                }
                sb.append("</div>")
            }
            if (r.warnings.isNotEmpty()) {
                sb.append("<h3>扫描告警</h3><div class='sub'>${esc(r.warnings.joinToString("；"))}</div>")
            }
            sb.append("<hr/><div class='sub'>静态扫描仅用于定位「值得人工复核」的位置，敏感值已脱敏。</div>")
            sb.append("</body></html>")
            return sb.toString()
        }

        fun renderMarkdown(r: AuditReport): String {
            val sb = StringBuilder()
            sb.append("# 安全审计报告 · ${r.target}\n\n")
            sb.append("- 风险评分：**${r.score} / 100**（等级 ${r.grade}）\n")
            sb.append("- 扫描范围：${r.classes} 个类 / ${r.strings} 条字符串常量\n\n")
            for (f in r.findings) {
                sb.append("## [${sevLabel(f.severity)}] ${f.title}（${f.count} 处）\n\n")
                sb.append(f.detail).append("\n\n")
                for ((cls, snip) in f.evidence) sb.append("- `$cls` → `$snip`\n")
                sb.append("\n**修复建议**：${f.remediation}\n\n")
            }
            sb.append("> 静态扫描仅用于定位「值得人工复核」的位置，敏感值已脱敏。\n")
            return sb.toString()
        }
    }
}
