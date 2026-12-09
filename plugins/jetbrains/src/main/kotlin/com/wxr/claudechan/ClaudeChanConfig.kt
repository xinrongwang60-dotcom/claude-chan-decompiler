/**
 * ClaudeChanConfig —— 插件设置（CLI / GUI 路径）
 *
 * 开发者：wxr
 * 更新时间：2026-12-09（v3.17.0）
 */
package com.wxr.claudechan

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

@State(name = "ClaudeChanSettings", storages = [Storage("claudechan.xml")])
class ClaudeChanConfig : PersistentStateComponent<ClaudeChanConfig.State> {

    data class State(
        var cliPath: String = "",
        var guiPath: String = "",
        /** 审计结果达到该级别时弹通知（off / critical / high / medium） */
        var notifyOn: String = "high"
    )

    private var myState = State()

    override fun getState(): State = myState

    override fun loadState(state: State) {
        myState = state
    }

    companion object {
        fun getInstance(): ClaudeChanConfig =
            ApplicationManager.getApplication().getService(ClaudeChanConfig::class.java)
    }
}
