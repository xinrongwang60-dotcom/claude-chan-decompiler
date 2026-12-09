/**
 * Actions —— 插件动作入口
 *
 * 开发者：wxr
 * 更新时间：2026-12-09（v3.17.0）
 *
 * 三个动作都遵循同一套流程：确定目标 → 后台线程跑 CLI → 回主线程展示。
 * 不在 EDT 上做 IO，避免大包反编译时整个 IDE 卡住。
 */
package com.wxr.claudechan

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.vfs.LocalFileSystem
import java.io.File

private val PACK_EXT = Regex("\\.(jar|war|ear|aar|apk|dex|zip|class)$", RegexOption.IGNORE_CASE)

/** 取当前选中的包文件；没有就弹选择框。 */
private fun pickTarget(e: AnActionEvent): String? {
    val vf = e.getData(CommonDataKeys.VIRTUAL_FILE)
    if (vf != null && !vf.isDirectory && PACK_EXT.containsMatchIn(vf.name)) {
        return vf.path
    }
    val project = e.project ?: return null
    val chosen = FileChooser.chooseFile(
        FileChooserDescriptorFactory.createSingleFileDescriptor(),
        project,
        null
    ) ?: return null
    return chosen.path
}

/** 后台执行，完成后回主线程。 */
private fun <T : Any> background(task: () -> T, done: (T) -> Unit) {
    val app = ApplicationManager.getApplication()
    app.executeOnPooledThread(Runnable {
        val result: T? = try {
            task()
        } catch (ex: Exception) {
            app.invokeLater(Runnable {
                Messages.showErrorDialog("ClaudeChan 执行失败：${ex.message}", "ClaudeChan")
            })
            null
        }
        if (result != null) {
            app.invokeLater(Runnable { done(result) })
        }
    })
}

/** 一键安全审计。 */
class AuditAction : AnAction("ClaudeChan: 一键安全审计", "14 类规则扫描并给出评分与修复建议", null) {
    override fun actionPerformed(e: AnActionEvent) {
        val target = pickTarget(e) ?: return
        val project = e.project
        background({
            val r = ClaudeChanCli.run(listOf("--audit", target))
            if (!r.ok && !r.out.trimStart().startsWith("{")) {
                throw IllegalStateException(r.err.ifBlank { "退出码 ${r.code}" })
            }
            AuditParser.parse(r.out)
        }) { report ->
            AuditDialog(report, project).show()
            val cfg = ClaudeChanConfig.getInstance().state
            val rank = mapOf("critical" to 0, "high" to 1, "medium" to 2, "low" to 3, "info" to 4)
            val threshold = rank[cfg.notifyOn] ?: 1
            val hits = report.findings.filter { (rank[it.severity] ?: 9) <= threshold }.sumOf { it.count }
            if (hits > 0 && project != null) {
                Messages.showWarningDialog(
                    project,
                    "「${report.target}」评分 ${report.score}/100（${report.grade}），命中 $hits 处 ${cfg.notifyOn} 及以上问题。",
                    "ClaudeChan 安全审计"
                )
            }
        }
    }

    override fun update(e: AnActionEvent) {
        val vf = e.getData(CommonDataKeys.VIRTUAL_FILE)
        e.presentation.isEnabled = vf == null || (!vf.isDirectory && PACK_EXT.containsMatchIn(vf.name))
    }
}

/** 反编译到指定目录。 */
class DecompileAction : AnAction("ClaudeChan: 反编译到目录", "整包反编译为 .java 源码", null) {
    override fun actionPerformed(e: AnActionEvent) {
        val target = pickTarget(e) ?: return
        val project = e.project ?: return
        val base = File(target).name.replace(Regex("\\.[^.]+$"), "")
        val defaultOut = File(File(target).parentFile ?: File("."), "$base-src").absolutePath
        val out = Messages.showInputDialog(project, "反编译输出目录：", "ClaudeChan 反编译", null, defaultOut, null)
            ?: return
        background({
            val r = ClaudeChanCli.run(listOf("--decompile", target, "-o", out))
            if (!r.ok) throw IllegalStateException(r.err.ifBlank { r.out.take(800) })
            out
        }) { dir ->
            LocalFileSystem.getInstance().refreshAndFindFileByPath(dir)
            Messages.showInfoMessage(project, "反编译完成：$dir", "ClaudeChan")
        }
    }

    override fun update(e: AnActionEvent) {
        val vf = e.getData(CommonDataKeys.VIRTUAL_FILE)
        e.presentation.isEnabled = vf != null && !vf.isDirectory && PACK_EXT.containsMatchIn(vf.name)
    }
}

/** 用桌面端打开当前包（需要时让用户指定 GUI 路径）。 */
class OpenInGuiAction : AnAction("ClaudeChan: 在桌面端打开", "交给 ClaudeChan 桌面端处理该包", null) {
    override fun actionPerformed(e: AnActionEvent) {
        val target = pickTarget(e) ?: return
        val project = e.project
        var gui = ClaudeChanCli.resolveGui()
        if (gui == null) {
            val picked = FileChooser.chooseFile(
                FileChooserDescriptorFactory.createSingleFileDescriptor(),
                project,
                null
            ) ?: return
            gui = picked.path
            ClaudeChanConfig.getInstance().state.guiPath = gui
        }
        ClaudeChanCli.launchGui(gui, target)
    }
}
