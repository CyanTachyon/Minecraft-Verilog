package moe.tachyon.graph

/**
 * Yosys 内部门级原语类型
 * 对应 Yosys 综合后输出的 $_ 前缀单元
 *
 * 参考: https://yosyshq.readthedocs.io/projects/yosys/en/latest/cell_library.html
 */
enum class GateType(val yosysName: String, val category: GateCategory)
{
    // 缓冲 / 反相
    BUF("\$_BUF_", GateCategory.BUFFER),
    NOT("\$_NOT_", GateCategory.BUFFER),

    // 基本二输入逻辑门
    AND("\$_AND_", GateCategory.LOGIC),
    NAND("\$_NAND_", GateCategory.LOGIC),
    OR("\$_OR_", GateCategory.LOGIC),
    NOR("\$_NOR_", GateCategory.LOGIC),
    XOR("\$_XOR_", GateCategory.LOGIC),
    XNOR("\$_XNOR_", GateCategory.LOGIC),
    ANDNOT("\$_ANDNOT_", GateCategory.LOGIC),
    ORNOT("\$_ORNOT_", GateCategory.LOGIC),

    // 复合门 (AND-OR-Invert / OR-AND-Invert)
    AOI3("\$_AOI3_", GateCategory.COMPLEX),
    OAI3("\$_OAI3_", GateCategory.COMPLEX),
    AOI4("\$_AOI4_", GateCategory.COMPLEX),
    OAI4("\$_OAI4_", GateCategory.COMPLEX),

    // 多路选择器
    MUX("\$_MUX_", GateCategory.MUX),
    NMUX("\$_NMUX_", GateCategory.MUX),
    MUX4("\$_MUX4_", GateCategory.MUX),
    MUX8("\$_MUX8_", GateCategory.MUX),
    MUX16("\$_MUX16_", GateCategory.MUX),

    // D 触发器 (命名格式: DFF_<CLK极性>[E_<EN极性>][_<RST极性><RST值>])
    DFF_P("\$_DFF_P_", GateCategory.FLIP_FLOP),
    DFF_N("\$_DFF_N_", GateCategory.FLIP_FLOP),
    DFFE_PP("\$_DFFE_PP_", GateCategory.FLIP_FLOP),
    DFFE_PN("\$_DFFE_PN_", GateCategory.FLIP_FLOP),
    DFFE_NP("\$_DFFE_NP_", GateCategory.FLIP_FLOP),
    DFFE_NN("\$_DFFE_NN_", GateCategory.FLIP_FLOP),
    DFF_PP0("\$_DFF_PP0_", GateCategory.FLIP_FLOP),
    DFF_PP1("\$_DFF_PP1_", GateCategory.FLIP_FLOP),
    DFF_PN0("\$_DFF_PN0_", GateCategory.FLIP_FLOP),
    DFF_PN1("\$_DFF_PN1_", GateCategory.FLIP_FLOP),
    DFF_NP0("\$_DFF_NP0_", GateCategory.FLIP_FLOP),
    DFF_NP1("\$_DFF_NP1_", GateCategory.FLIP_FLOP),
    DFF_NN0("\$_DFF_NN0_", GateCategory.FLIP_FLOP),
    DFF_NN1("\$_DFF_NN1_", GateCategory.FLIP_FLOP),

    // 锁存器
    DLATCH_P("\$_DLATCH_P_", GateCategory.LATCH),
    DLATCH_N("\$_DLATCH_N_", GateCategory.LATCH),

    // 三态缓冲器
    TBUF("\$_TBUF_", GateCategory.TRI_STATE),

    // 未知 / 自定义类型 (兜底)
    UNKNOWN("", GateCategory.UNKNOWN);

    companion object
    {
        private val nameMap: Map<String, GateType> = entries.associateBy { it.yosysName }

        /** 根据 Yosys 单元类型名查找对应枚举, 未找到返回 UNKNOWN */
        fun fromYosysName(name: String): GateType = nameMap[name] ?: UNKNOWN
    }
}

/** 门类别, 用于后续 Minecraft 映射分类 */
enum class GateCategory
{
    BUFFER,
    LOGIC,
    COMPLEX,
    MUX,
    FLIP_FLOP,
    LATCH,
    TRI_STATE,
    UNKNOWN
}
