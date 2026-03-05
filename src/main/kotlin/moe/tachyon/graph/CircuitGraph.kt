package moe.tachyon.graph

/**
 * 电路图数据结构
 *
 * 表示综合后的门级网表, 用于后续布局布线和 Minecraft 方块生成.
 * 节点 = 门/端口/常量源, 边 = 线网连接.
 */

// ─────────────────────────── 节点 ───────────────────────────

/** 电路节点 */
sealed class CircuitNode
{
    abstract val id: String
    abstract val name: String

    /** 门 / 单元节点 */
    data class Gate(
        override val id: String,
        override val name: String,
        val gateType: GateType,
        /** 原始 Yosys 类型名 (如 "$_AND_") */
        val yosysType: String,
        val parameters: Map<String, String>,
        val attributes: Map<String, String>
    ): CircuitNode()

    /** 输入端口 */
    data class InputPort(
        override val id: String,
        override val name: String,
        /** 多位端口中的位索引 */
        val bitIndex: Int
    ): CircuitNode()

    /** 输出端口 */
    data class OutputPort(
        override val id: String,
        override val name: String,
        val bitIndex: Int
    ): CircuitNode()

    /** 常量源 (GND / VCC) */
    data class ConstantSource(
        override val id: String,
        override val name: String,
        /** "0" 或 "1" */
        val value: String
    ): CircuitNode()
}

// ─────────────────────────── 引脚 ───────────────────────────

/** 引脚标识: 节点ID + 端口名 + 位索引 */
data class Pin(
    val nodeId: String,
    val portName: String,
    val bitIndex: Int = 0
)

// ─────────────────────────── 边 ───────────────────────────

/** 电路连线 */
data class CircuitEdge(
    /** Yosys 线网 ID */
    val netId: Int,
    /** 驱动端 (信号源) */
    val source: Pin,
    /** 接收端 (信号宿) */
    val sink: Pin
)

// ─────────────────────────── 统计 ───────────────────────────

/** 图统计信息 */
data class GraphStats(
    val totalNodes: Int,
    val gateCount: Int,
    val inputPortCount: Int,
    val outputPortCount: Int,
    val edgeCount: Int,
    val netCount: Int
)
{
    override fun toString(): String = buildString {
        appendLine("=== 电路图统计 ===")
        appendLine("  总节点数: $totalNodes")
        appendLine("  门数量:   $gateCount")
        appendLine("  输入端口: $inputPortCount")
        appendLine("  输出端口: $outputPortCount")
        appendLine("  连线数:   $edgeCount")
        appendLine("  线网数:   $netCount")
    }
}

// ─────────────────────────── 图 ───────────────────────────

/** 电路图 */
class CircuitGraph(
    val moduleName: String
)
{
    private val _nodes = mutableMapOf<String, CircuitNode>()
    private val _edges = mutableListOf<CircuitEdge>()

    /** netId → 驱动该线网的引脚 */
    private val _netDrivers = mutableMapOf<Int, Pin>()

    /** netId → 接收该线网信号的引脚列表 */
    private val _netSinks = mutableMapOf<Int, MutableList<Pin>>()

    // ─── 只读访问 ───

    val nodes: Map<String, CircuitNode> get() = _nodes
    val edges: List<CircuitEdge> get() = _edges

    // ─── 构建方法 ───

    fun addNode(node: CircuitNode)
    {
        _nodes[node.id] = node
    }

    fun setNetDriver(netId: Int, driver: Pin)
    {
        _netDrivers[netId] = driver
    }

    fun addNetSink(netId: Int, sink: Pin)
    {
        _netSinks.getOrPut(netId) { mutableListOf() }.add(sink)
    }

    /**
     * 解析所有线网连接, 生成边列表.
     * **必须在所有节点和线网关系添加完毕后调用.**
     */
    fun resolveEdges()
    {
        _edges.clear()
        for ((netId, driver) in _netDrivers)
        {
            val sinks = _netSinks[netId] ?: continue
            for (sink in sinks)
            {
                _edges.add(CircuitEdge(netId, driver, sink))
            }
        }
    }

    // ─── 查询方法 ───

    /** 获取节点的所有输入边 (信号流入) */
    fun getInputEdges(nodeId: String): List<CircuitEdge> =
        _edges.filter { it.sink.nodeId == nodeId }

    /** 获取节点的所有输出边 (信号流出) */
    fun getOutputEdges(nodeId: String): List<CircuitEdge> =
        _edges.filter { it.source.nodeId == nodeId }

    /** 获取驱动指定线网的引脚 */
    fun getNetDriver(netId: Int): Pin? = _netDrivers[netId]

    /** 获取接收指定线网信号的所有引脚 */
    fun getNetSinks(netId: Int): List<Pin> = _netSinks[netId] ?: emptyList()

    // ─── 过滤方法 ───

    fun getInputPorts(): List<CircuitNode.InputPort> =
        _nodes.values.filterIsInstance<CircuitNode.InputPort>()

    fun getOutputPorts(): List<CircuitNode.OutputPort> =
        _nodes.values.filterIsInstance<CircuitNode.OutputPort>()

    fun getGates(): List<CircuitNode.Gate> =
        _nodes.values.filterIsInstance<CircuitNode.Gate>()

    fun getConstants(): List<CircuitNode.ConstantSource> =
        _nodes.values.filterIsInstance<CircuitNode.ConstantSource>()

    // ─── 拓扑排序 ───

    /**
     * 拓扑排序 (Kahn 算法)
     *
     * 返回从输入到输出的节点处理顺序.
     * 仅对纯组合逻辑有效; 若包含环路 (如触发器反馈) 则抛出异常.
     *
     * @throws IllegalStateException 电路包含环路
     */
    fun topologicalSort(): List<CircuitNode>
    {
        val inDegree = mutableMapOf<String, Int>()
        val adjacency = mutableMapOf<String, MutableList<String>>()

        for (node in _nodes.values)
        {
            inDegree[node.id] = 0
            adjacency[node.id] = mutableListOf()
        }

        for (edge in _edges)
        {
            adjacency[edge.source.nodeId]?.add(edge.sink.nodeId)
            inDegree[edge.sink.nodeId] = (inDegree[edge.sink.nodeId] ?: 0) + 1
        }

        val queue = ArrayDeque<String>()
        for ((id, degree) in inDegree)
        {
            if (degree == 0) queue.add(id)
        }

        val result = mutableListOf<CircuitNode>()
        while (queue.isNotEmpty())
        {
            val nodeId = queue.removeFirst()
            _nodes[nodeId]?.let { result.add(it) }
            for (neighbor in adjacency[nodeId] ?: emptyList())
            {
                inDegree[neighbor] = (inDegree[neighbor] ?: 1) - 1
                if (inDegree[neighbor] == 0)
                {
                    queue.add(neighbor)
                }
            }
        }

        if (result.size != _nodes.size)
        {
            throw IllegalStateException(
                "电路图包含环路, 无法拓扑排序 (已排序 ${result.size}/${_nodes.size} 节点)"
            )
        }

        return result
    }

    // ─── 统计 ───

    fun stats(): GraphStats = GraphStats(
        totalNodes = _nodes.size,
        gateCount = getGates().size,
        inputPortCount = getInputPorts().size,
        outputPortCount = getOutputPorts().size,
        edgeCount = _edges.size,
        netCount = _netDrivers.size
    )

    override fun toString(): String = buildString {
        appendLine("CircuitGraph(module=$moduleName)")
        append(stats())
    }
}
