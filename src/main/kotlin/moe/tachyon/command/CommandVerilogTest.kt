package moe.tachyon.command

import moe.tachyon.graph.CircuitNode
import moe.tachyon.yosys.SynthResult
import moe.tachyon.yosys.YosysManager
import moe.tachyon.yosys.YosysRunner
import taboolib.common.platform.ProxyCommandSender
import taboolib.common.platform.command.CommandBody
import taboolib.common.platform.command.CommandHeader
import taboolib.common.platform.command.mainCommand
import taboolib.common.platform.function.submit
import taboolib.platform.BukkitPlugin
import java.io.File

@CommandHeader(name = "verilog-test", permission = "verilog.admin")
object CommandVerilogTest
{

    /** 测试用 Verilog 源码: 包含 AND / OR / XOR 门 */
    private val TEST_VERILOG = """
        module test(
            input a,
            input b,
            input c,
            output y,
            output z
        );
            assign y = (a & b) | c;
            assign z = a ^ b;
        endmodule
    """.trimIndent()

    @CommandBody
    val main = mainCommand()
    {
        execute<ProxyCommandSender>()
        { sender, _, _ ->
            sender.sendMessage("§e[Verilog] §f正在综合测试电路, 请稍候...")

            submit(async = true)
            {
                val runner = YosysRunner(yosysManager = YosysManager(
                    File(
                        BukkitPlugin.getInstance().dataFolder,
                        "yosys"
                    )
                ))


                when (val result = runner.synthesizeFromString(TEST_VERILOG, "test"))
                {
                    is SynthResult.Success ->
                    {
                        val graph = result.graph
                        val stats = graph.stats()

                        sender.sendMessage("§e[Verilog] §a综合成功!")
                        sender.sendMessage("§7模块: §f${graph.moduleName}")
                        sender.sendMessage("§7总节点: §f${stats.totalNodes}")
                        sender.sendMessage("§7门数量: §f${stats.gateCount}")
                        sender.sendMessage("§7输入端口: §f${stats.inputPortCount}")
                        sender.sendMessage("§7输出端口: §f${stats.outputPortCount}")
                        sender.sendMessage("§7连线数: §f${stats.edgeCount}")
                        sender.sendMessage("§7线网数: §f${stats.netCount}")

                        // 门类型明细
                        val gates = graph.getGates()
                        if (gates.isNotEmpty())
                        {
                            sender.sendMessage("§e--- 门列表 ---")
                            for (gate in gates)
                            {
                                sender.sendMessage("§7  ${gate.name}: §f${gate.gateType} §8(${gate.yosysType})")
                            }
                        }

                        // 拓扑排序验证
                        try
                        {
                            val sorted = graph.topologicalSort()
                            sender.sendMessage("§e--- 拓扑排序 ---")
                            sender.sendMessage("§a拓扑排序成功, 共 ${sorted.size} 个节点")
                            for ((i, node) in sorted.withIndex())
                            {
                                val type = when (node)
                                {
                                    is CircuitNode.Gate           -> "§b[门]"
                                    is CircuitNode.InputPort      -> "§a[入]"
                                    is CircuitNode.OutputPort     -> "§c[出]"
                                    is CircuitNode.ConstantSource -> "§7[常]"
                                }
                                sender.sendMessage("§7  ${i + 1}. $type §f${node.name}")
                            }
                        }
                        catch (e: IllegalStateException)
                        {
                            sender.sendMessage("§c拓扑排序失败: ${e.message}")
                        }
                    }

                    is SynthResult.Failure ->
                    {
                        sender.sendMessage("§e[Verilog] §c综合失败!")
                        sender.sendMessage("§c错误: ${result.error}")
                        // 最多显示 10 行日志
                        val logLines = result.yosysLog.lines().takeLast(10)
                        if (logLines.isNotEmpty())
                        {
                            sender.sendMessage("§e--- Yosys 日志 (末尾) ---")
                            for (line in logLines)
                            {
                                sender.sendMessage("§7  $line")
                            }
                        }
                    }
                }
            }
        }
    }
}
