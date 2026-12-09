/**
 * ClaudeChanCli —— CLI 调用封装
 *
 * 开发者：wxr
 * 更新时间：2026-12-09（v3.17.0）
 *
 * 【为什么统一走 CLI】
 * 反编译与审计逻辑只维护一份（后端 core 层），GUI / CLI / MCP / IDE 四端共享，
 * 避免 IDE 插件里再实现一遍解析器导致行为漂移。
 */
package com.wxr.claudechan

import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

object ClaudeChanCli {

    private val isWin: Boolean =
        System.getProperty("os.name").orEmpty().lowercase().contains("win")

    data class Result(val code: Int, val out: String, val err: String) {
        val ok: Boolean get() = code == 0
    }

    /** 候选路径：配置优先，其次常见安装位置。 */
    fun candidates(): List<String> {
        val list = ArrayList<String>()
        val cfg = ClaudeChanConfig.getInstance().state.cliPath
        if (cfg.isNotBlank()) list.add(cfg)
        val home = System.getProperty("user.home").orEmpty()
        if (isWin) {
            list.add("$home\\AppData\\Local\\Programs\\ClaudeChan\\ClaudeChanCLI.bat")
            list.add("$home\\ClaudeChan\\ClaudeChanCLI.bat")
            list.add("C:\\Program Files\\ClaudeChan\\ClaudeChanCLI.bat")
        } else {
            list.add("/usr/local/bin/claudechan-cli")
            list.add("$home/.local/bin/claudechan-cli")
            list.add("/opt/ClaudeChan/ClaudeChanCLI.sh")
        }
        return list
    }

    fun resolve(): String? = candidates().firstOrNull { it.isNotBlank() && File(it).isFile }

    fun guiCandidates(): List<String> {
        val list = ArrayList<String>()
        val cfg = ClaudeChanConfig.getInstance().state.guiPath
        if (cfg.isNotBlank()) list.add(cfg)
        val home = System.getProperty("user.home").orEmpty()
        if (isWin) {
            list.add("$home\\AppData\\Local\\Programs\\ClaudeChan\\ClaudeChan.exe")
            list.add("$home\\AppData\\Local\\Programs\\claude-chan-decompiler\\ClaudeChan.exe")
            list.add("C:\\Program Files\\ClaudeChan\\ClaudeChan.exe")
        } else {
            list.add("/Applications/ClaudeChan.app")
            list.add("/opt/ClaudeChan/claudechan")
        }
        return list
    }

    fun resolveGui(): String? = guiCandidates().firstOrNull { it.isNotBlank() && File(it).exists() }

    /**
     * 执行一次 CLI 命令。
     * stderr 单独线程读取，避免缓冲区写满导致死锁。
     */
    fun run(args: List<String>, timeoutSec: Long = 900): Result {
        val cli = resolve()
            ?: throw IllegalStateException("未找到 ClaudeChan CLI，请在 Settings → Tools → ClaudeChan 里指定路径")

        val cmd = ArrayList<String>()
        if (isWin && cli.lowercase().endsWith(".bat")) {
            cmd.add("cmd.exe")
            cmd.add("/c")
            cmd.add(cli)
        } else {
            cmd.add(cli)
        }
        cmd.addAll(args)

        val pb = ProcessBuilder(cmd)
        pb.directory(File(System.getProperty("user.home")))
        pb.redirectErrorStream(false)
        val p = pb.start()

        val errBuf = StringBuilder()
        val errThread = Thread {
            try {
                p.errorStream.bufferedReader(Charsets.UTF_8).use { r ->
                    r.forEachLine { errBuf.append(it).append('\n') }
                }
            } catch (_: Exception) {
            }
        }
        errThread.isDaemon = true
        errThread.start()

        val out = try {
            p.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            ""
        }
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            throw TimeoutException("命令执行超时（${timeoutSec}s）")
        }
        errThread.join(2000)
        return Result(p.exitValue(), out, errBuf.toString())
    }

    /** 启动桌面端（不等待）。 */
    fun launchGui(path: String, target: String?) {
        val cmd = ArrayList<String>()
        val gui = resolveGui() ?: path
        if (isWin && gui.lowercase().endsWith(".bat")) {
            cmd.add("cmd.exe"); cmd.add("/c"); cmd.add(gui)
        } else {
            cmd.add(gui)
        }
        if (!target.isNullOrBlank()) cmd.add(target)
        try {
            val pb = ProcessBuilder(cmd)
            pb.redirectErrorStream(true)
            pb.start()
        } catch (_: Exception) {
        }
    }
}
