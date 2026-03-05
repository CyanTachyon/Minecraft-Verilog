package moe.tachyon.graph

import moe.tachyon.netlist.*

/**
 * 将 Yosys 网表 ([YosysDesign]) 转换为 [CircuitGraph]
 *
 * 处理流程:
 * 1. 创建常量源节点 (GND=0, VCC=1)
 * 2. 创建输入/输出端口节点, 注册线网驱动/接收关系
 * 3. 创建门节点, 按 port_directions 注册线网驱动/接收关系
 * 4. 解析所有线网, 生成边列表
 */
object GraphBuilder
{

    /**
     * 从设计中构建电路图
     *
     * @param design Yosys 解析后的设计
     * @param topModule 顶层模块名, null 则取第一个模块
     * @return 电路图
     */
    fun build(design: YosysDesign, topModule: String? = null): CircuitGraph
    {
        val moduleName =
            topModule ?: design.modules.keys.firstOrNull() ?: throw IllegalArgumentException("设计中没有模块")

        val module = design.modules[moduleName] ?: throw IllegalArgumentException("找不到模块: $moduleName")

        return buildModule(moduleName, module)
    }

    private fun buildModule(name: String, module: YosysModule): CircuitGraph
    {
        val graph = CircuitGraph(name)

        // 1. 常量源
        addConstantSources(graph)

        // 2. 端口
        addPorts(graph, module.ports)

        // 3. 门 / 单元
        addCells(graph, module.cells)

        // 4. 解析线网 → 生成边
        graph.resolveEdges()

        return graph
    }

    // ────────────────────── 常量源 ──────────────────────

    private fun addConstantSources(graph: CircuitGraph)
    {
        // Yosys 约定: netId 0 = 常量 0 (GND), netId 1 = 常量 1 (VCC)
        val gnd = CircuitNode.ConstantSource("const_0", "GND", "0")
        val vcc = CircuitNode.ConstantSource("const_1", "VCC", "1")
        graph.addNode(gnd)
        graph.addNode(vcc)
        graph.setNetDriver(0, Pin("const_0", "Y"))
        graph.setNetDriver(1, Pin("const_1", "Y"))
    }

    // ────────────────────── 端口 ──────────────────────

    private fun addPorts(graph: CircuitGraph, ports: Map<String, YosysPort>)
    {
        for ((portName, port) in ports)
        {
            for ((bitIdx, bit) in port.bits.withIndex())
            {
                if (bit !is BitSignal.Wire) continue

                val nodeId = "port_${portName}_$bitIdx"
                val displayName = if (port.bits.size == 1) portName else "${portName}[$bitIdx]"

                when (port.direction)
                {
                    PortDirection.INPUT  ->
                    {
                        graph.addNode(CircuitNode.InputPort(nodeId, displayName, bitIdx))
                        // 输入端口是线网的驱动方
                        graph.setNetDriver(bit.netId, Pin(nodeId, "Y"))
                    }

                    PortDirection.OUTPUT ->
                    {
                        graph.addNode(CircuitNode.OutputPort(nodeId, displayName, bitIdx))
                        // 输出端口是线网的接收方
                        graph.addNetSink(bit.netId, Pin(nodeId, "A"))
                    }

                    PortDirection.INOUT  ->
                    {
                        // 双向端口拆分为独立的输入 + 输出节点
                        val inNode = CircuitNode.InputPort("${nodeId}_in", "${displayName}_in", bitIdx)
                        val outNode = CircuitNode.OutputPort("${nodeId}_out", "${displayName}_out", bitIdx)
                        graph.addNode(inNode)
                        graph.addNode(outNode)
                        graph.setNetDriver(bit.netId, Pin("${nodeId}_in", "Y"))
                        graph.addNetSink(bit.netId, Pin("${nodeId}_out", "A"))
                    }
                }
            }
        }
    }

    // ────────────────────── 单元 ──────────────────────

    private fun addCells(graph: CircuitGraph, cells: Map<String, YosysCell>)
    {
        for ((cellName, cell) in cells)
        {
            val gateType = GateType.fromYosysName(cell.type)
            val nodeId = "cell_$cellName"

            graph.addNode(
                CircuitNode.Gate(
                    id = nodeId,
                    name = cellName,
                    gateType = gateType,
                    yosysType = cell.type,
                    parameters = cell.parameters,
                    attributes = cell.attributes
                )
            )

            // 处理每个端口的连接
            for ((portName, bits) in cell.connections)
            {
                val direction = cell.portDirections[portName]

                for ((bitIdx, bit) in bits.withIndex())
                {
                    val pin = Pin(nodeId, portName, bitIdx)

                    when (bit)
                    {
                        is BitSignal.Wire     ->
                        {
                            when (direction)
                            {
                                PortDirection.OUTPUT -> graph.setNetDriver(bit.netId, pin)
                                PortDirection.INPUT  -> graph.addNetSink(bit.netId, pin)
                                PortDirection.INOUT  -> graph.addNetSink(bit.netId, pin) // 默认作接收方
                                null                 -> graph.addNetSink(bit.netId, pin) // 方向缺失时默认接收
                            }
                        }

                        is BitSignal.Constant ->
                        {
                            // 常量连接: 创建到常量源 (GND/VCC) 的连接
                            val constNetId = when (bit.value)
                            {
                                "0"  -> 0
                                "1"  -> 1
                                else -> continue // x / z 常量暂不处理
                            }
                            graph.addNetSink(constNetId, pin)
                        }
                    }
                }
            }
        }
    }
}
