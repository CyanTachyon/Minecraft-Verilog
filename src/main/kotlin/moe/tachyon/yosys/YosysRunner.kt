package moe.tachyon.yosys

import moe.tachyon.graph.CircuitGraph
import moe.tachyon.graph.GraphBuilder
import moe.tachyon.netlist.NetlistParser
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Yosys 综合工具调用器
 *
 * 将 Verilog 源码通过 Yosys 综合为门级网表, 然后解析为 [CircuitGraph].
 *
 * 支持两种 Yosys 来源:
 * - 显式指定 [yosysPath]: 使用用户已安装的 Yosys
 * - 不指定路径: 通过 [YosysManager] 自动下载 OSS CAD Suite
 */
class YosysRunner(
    /** Yosys 可执行文件路径, null 则通过 [YosysManager] 自动下载 */
    private val yosysPath: String? = null,
    /** Yosys 管理器, 当 [yosysPath] 为 null 时用于自动下载 */
    private val yosysManager: YosysManager = YosysManager(),
    /** 工作目录 (存放临时脚本和输出文件) */
    private val workDir: File = File(System.getProperty("java.io.tmpdir"), "verilog_synth"),
    /** 综合超时时间 (秒) */
    private val timeoutSeconds: Long = 120
)
{
    init
    {
        workDir.mkdirs()
    }

    /**
     * 惰性解析 Yosys 路径: 显式指定时直接使用, 否则通过 YosysManager 自动下载
     */
    private val resolvedYosysPath: String by lazy {
        yosysPath ?: yosysManager.ensureYosys().absolutePath
    }

    // ─────────────────── 公开 API ───────────────────

    /**
     * 综合 Verilog 文件为 [CircuitGraph]
     *
     * @param verilogFile Verilog 源文件
     * @param topModule   顶层模块名, null 则由 Yosys 自动检测
     * @return 综合结果
     */
    fun synthesize(verilogFile: File, topModule: String? = null): SynthResult
    {
        require(verilogFile.exists()) { "Verilog 文件不存在: ${verilogFile.absolutePath}" }

        val baseName = verilogFile.nameWithoutExtension
        val jsonFile = File(workDir, "${baseName}_netlist.json")
        val scriptFile = File(workDir, "${baseName}_synth.ys")

        // 1. 生成综合脚本
        val script = buildScript(verilogFile.absolutePath, jsonFile.absolutePath, topModule)
        scriptFile.writeText(script)

        // 2. 执行 Yosys
        val yosysLog: String
        try
        {
            yosysLog = runYosys(scriptFile)
        }
        catch (e: YosysException)
        {
            return SynthResult.Failure(yosysLog = e.message ?: "未知错误", error = e.message ?: "")
        }

        // 3. 读取并解析 JSON
        if (!jsonFile.exists())
        {
            return SynthResult.Failure(
                yosysLog = yosysLog,
                error = "Yosys 未生成输出文件: ${jsonFile.absolutePath}"
            )
        }

        return try
        {
            val jsonContent = jsonFile.readText()
            val design = NetlistParser.parse(jsonContent)
            val graph = GraphBuilder.build(design, topModule)
            SynthResult.Success(graph = graph, yosysLog = yosysLog, jsonContent = jsonContent)
        }
        catch (e: Exception)
        {
            SynthResult.Failure(yosysLog = yosysLog, error = "网表解析失败: ${e.message}")
        }
    }

    /**
     * 从 Verilog 源码字符串综合
     */
    fun synthesizeFromString(verilogSource: String, topModule: String? = null): SynthResult
    {
        val tempFile = File(workDir, "input_${System.currentTimeMillis()}.v")
        tempFile.writeText(verilogSource)
        return try
        {
            synthesize(tempFile, topModule)
        }
        finally
        {
            tempFile.delete()
        }
    }

    /**
     * 仅生成 Yosys 综合脚本 (不执行)
     *
     * 用于调试或手动执行.
     */
    fun generateScript(
        verilogFilePath: String,
        jsonOutputPath: String,
        topModule: String? = null
    ): String = buildScript(verilogFilePath, jsonOutputPath, topModule)

    /**
     * 检测 Yosys 是否可用
     */
    fun isYosysAvailable(): Boolean
    {
        return try
        {
            val process = ProcessBuilder(resolvedYosysPath, "--version")
                .redirectErrorStream(true)
                .start()
            process.waitFor(5, TimeUnit.SECONDS)
            process.exitValue() == 0
        }
        catch (_: Exception)
        {
            false
        }
    }

    /**
     * 获取 Yosys 版本号
     */
    fun getYosysVersion(): String?
    {
        return try
        {
            val process = ProcessBuilder(resolvedYosysPath, "--version")
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText().trim()
            process.waitFor(5, TimeUnit.SECONDS)
            if (process.exitValue() == 0) output else null
        }
        catch (_: Exception)
        {
            null
        }
    }

    // ─────────────────── 内部方法 ───────────────────

    /**
     * 生成 Yosys 综合脚本
     *
     * 综合流程:
     * 1. read_verilog  — 读入 Verilog
     * 2. synth         — RTL 综合 (推断 FF, 优化逻辑)
     * 3. flatten       — 展平模块层次
     * 4. abc -g        — 映射到基本门 (AND, OR, INV, XOR, MUX)
     * 5. opt_clean     — 清理冗余
     * 6. write_json    — 输出 JSON 网表
     */
    private fun buildScript(
        verilogFilePath: String,
        jsonOutputPath: String,
        topModule: String?
    ): String = buildString {
        appendLine("# Yosys 综合脚本 (自动生成)")
        appendLine()
        appendLine("read_verilog \"$verilogFilePath\"")
        appendLine()
        if (topModule != null)
        {
            appendLine("synth -top $topModule")
        }
        else
        {
            appendLine("synth")
        }
        appendLine()
        appendLine("flatten")
        appendLine()
        appendLine("abc -g simple")
        appendLine()
        appendLine("opt_clean -purge")
        appendLine()
        appendLine("write_json \"$jsonOutputPath\"")
    }

    /**
     * 执行 Yosys 进程
     *
     * @throws YosysException Yosys 未安装、执行失败或超时
     */
    private fun runYosys(scriptFile: File): String
    {
        val process = try
        {
            ProcessBuilder(resolvedYosysPath, "-s", scriptFile.absolutePath)
                .directory(workDir)
                .redirectErrorStream(true)
                .start()
        }
        catch (e: IOException)
        {
            throw YosysException(
                "无法启动 Yosys (路径: $resolvedYosysPath)。请确认 Yosys 已安装或网络可用。", e
            )
        }

        val output = process.inputStream.bufferedReader().readText()
        val exited = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)

        if (!exited)
        {
            process.destroyForcibly()
            throw YosysException("Yosys 综合超时 (${timeoutSeconds}秒)")
        }

        if (process.exitValue() != 0)
        {
            throw YosysException("Yosys 综合失败 (退出码: ${process.exitValue()})\n$output")
        }

        return output
    }
}

// ─────────────────── 结果类 ───────────────────

/** Yosys 综合结果 */
sealed class SynthResult
{
    data class Success(
        val graph: CircuitGraph,
        val yosysLog: String,
        val jsonContent: String
    ): SynthResult()

    data class Failure(
        val yosysLog: String,
        val error: String
    ): SynthResult()
}

/** Yosys 执行异常 */
class YosysException(message: String, cause: Throwable? = null): RuntimeException(message, cause)
