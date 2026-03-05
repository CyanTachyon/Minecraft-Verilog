package moe.tachyon.netlist

/**
 * Yosys JSON 网表数据模型
 * 精确映射 Yosys `write_json` 的输出格式
 *
 * 参考: https://yosyshq.readthedocs.io/projects/yosys/en/latest/cmd/write_json.html
 */

// ─────────────────────────── 信号位 ───────────────────────────

/**
 * 信号位 — bits 数组中的元素
 * Yosys JSON 中 bits 数组包含混合类型: 整数(线网ID) 或 字符串(常量)
 */
sealed class BitSignal
{
    /** 线网信号, [netId] 是 Yosys 分配的全局唯一标识符 */
    data class Wire(val netId: Int): BitSignal()

    /** 常量信号: "0", "1", "x", "z" */
    data class Constant(val value: String): BitSignal()

    companion object
    {
        val ZERO = Constant("0")
        val ONE = Constant("1")
        val X = Constant("x")
        val Z = Constant("z")
    }
}

// ─────────────────────────── 端口方向 ───────────────────────────

enum class PortDirection
{
    INPUT,
    OUTPUT,
    INOUT;

    companion object
    {
        fun fromString(s: String): PortDirection = when (s.lowercase())
        {
            "input"  -> INPUT
            "output" -> OUTPUT
            "inout"  -> INOUT
            else     -> throw IllegalArgumentException("未知端口方向: $s")
        }
    }
}

// ─────────────────────────── 设计顶层 ───────────────────────────

/** Yosys 设计顶层结构 */
data class YosysDesign(
    val creator: String,
    val modules: Map<String, YosysModule>
)

// ─────────────────────────── 模块 ───────────────────────────

/** 模块 */
data class YosysModule(
    val attributes: Map<String, String>,
    val parameterDefaultValues: Map<String, String>,
    val ports: Map<String, YosysPort>,
    val cells: Map<String, YosysCell>,
    val netnames: Map<String, YosysNetname>
)

// ─────────────────────────── 端口 ───────────────────────────

/** 端口 */
data class YosysPort(
    val direction: PortDirection,
    val bits: List<BitSignal>,
    val offset: Int = 0,
    val upto: Boolean = false,
    val signed: Boolean = false
)

// ─────────────────────────── 单元 ───────────────────────────

/** 单元 (门 / 触发器 / 模块实例) */
data class YosysCell(
    val hideName: Boolean,
    val type: String,
    val parameters: Map<String, String>,
    val attributes: Map<String, String>,
    val portDirections: Map<String, PortDirection>,
    val connections: Map<String, List<BitSignal>>
)

// ─────────────────────────── 网名 ───────────────────────────

/** 网名 (线网的命名信息) */
data class YosysNetname(
    val hideName: Boolean,
    val bits: List<BitSignal>,
    val attributes: Map<String, String>
)
