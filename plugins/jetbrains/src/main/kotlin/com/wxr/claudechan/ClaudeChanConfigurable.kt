/**
 * ClaudeChanConfigurable —— Settings → Tools → ClaudeChan
 *
 * 开发者：wxr
 * 更新时间：2026-12-09（v3.17.0）
 *
 * 只用 FormBuilder + 原生 Swing 控件，不依赖各版本间易变的 UI 工具类，
 * 保证 2023.3 到最新版都能编译。
 */
package com.wxr.claudechan

import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.ProjectManager
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JPanel

class ClaudeChanConfigurable : Configurable {

    private var panel: JPanel? = null
    private val cliField = JBTextField()
    private val guiField = JBTextField()
    private val notifyCombo = JComboBox(arrayOf("off", "critical", "high", "medium"))

    override fun getDisplayName(): String = "ClaudeChan"

    override fun createComponent(): JComponent {
        if (panel == null) {
            val cliRow = JPanel(java.awt.BorderLayout())
            cliRow.add(cliField, java.awt.BorderLayout.CENTER)
            cliRow.add(JButton("浏览…").apply {
                addActionListener {
                    pickFile("选择 ClaudeChan CLI")?.let { cliField.text = it }
                }
            }, java.awt.BorderLayout.EAST)

            val guiRow = JPanel(java.awt.BorderLayout())
            guiRow.add(guiField, java.awt.BorderLayout.CENTER)
            guiRow.add(JButton("浏览…").apply {
                addActionListener {
                    pickFile("选择 ClaudeChan 桌面端")?.let { guiField.text = it }
                }
            }, java.awt.BorderLayout.EAST)

            panel = FormBuilder.createFormBuilder()
                .addLabeledComponent("CLI 路径：", cliRow)
                .addLabeledComponent("桌面端路径：", guiRow)
                .addLabeledComponent("审计提醒级别：", notifyCombo)
                .addComponentFillVertically(JPanel(), 0)
                .panel
        }
        reset()
        return panel!!
    }

    private fun pickFile(title: String): String? {
        val project = ProjectManager.getInstance().openProjects.firstOrNull()
        val f = FileChooser.chooseFile(
            FileChooserDescriptorFactory.createSingleFileDescriptor(),
            project,
            null
        )
        return f?.path
    }

    override fun isModified(): Boolean {
        val s = ClaudeChanConfig.getInstance().state
        return cliField.text.trim() != s.cliPath ||
                guiField.text.trim() != s.guiPath ||
                (notifyCombo.selectedItem as? String ?: "high") != s.notifyOn
    }

    override fun apply() {
        val s = ClaudeChanConfig.getInstance().state
        s.cliPath = cliField.text.trim()
        s.guiPath = guiField.text.trim()
        s.notifyOn = (notifyCombo.selectedItem as? String) ?: "high"
    }

    override fun reset() {
        val s = ClaudeChanConfig.getInstance().state
        cliField.text = s.cliPath
        guiField.text = s.guiPath
        notifyCombo.selectedItem = s.notifyOn
    }
}
