package moe.tachyon.netlist

import kotlinx.serialization.json.*

/**
 * Yosys JSON 网表解析器
 *
 * 使用 kotlinx.serialization.json 手动解析 (而非自动反序列化),
 * 因为 Yosys JSON 中 bits 数组包含混合类型 (int | string),
 * 需要逐元素判定类型.
 */
object NetlistParser
{

    /**
     * 解析 Yosys JSON 网表字符串为 [YosysDesign]
     * @param json Yosys write_json 输出的完整 JSON 字符串
     * @return 解析后的设计数据
     */
    fun parse(json: String): YosysDesign
    {
        val root = Json.parseToJsonElement(json).jsonObject
        return parseDesign(root)
    }

    // ─────────────────── 内部解析方法 ───────────────────

    private fun parseDesign(root: JsonObject): YosysDesign
    {
        val creator = root["creator"]?.jsonPrimitive?.content ?: "unknown"
        val modulesObj = root["modules"]?.jsonObject
        val modules = modulesObj?.entries?.associate { (name, element) ->
            name to parseModule(element.jsonObject)
        } ?: emptyMap()
        return YosysDesign(creator, modules)
    }

    private fun parseModule(obj: JsonObject): YosysModule
    {
        val attributes = parseStringMap(obj["attributes"]?.jsonObject)
        val paramDefaults = parseStringMap(obj["parameter_default_values"]?.jsonObject)

        val ports = obj["ports"]?.jsonObject?.entries?.associate { (name, element) ->
            name to parsePort(element.jsonObject)
        } ?: emptyMap()

        val cells = obj["cells"]?.jsonObject?.entries?.associate { (name, element) ->
            name to parseCell(element.jsonObject)
        } ?: emptyMap()

        val netnames = obj["netnames"]?.jsonObject?.entries?.associate { (name, element) ->
            name to parseNetname(element.jsonObject)
        } ?: emptyMap()

        return YosysModule(attributes, paramDefaults, ports, cells, netnames)
    }

    private fun parsePort(obj: JsonObject): YosysPort
    {
        val direction = PortDirection.fromString(obj["direction"]!!.jsonPrimitive.content)
        val bits = parseBits(obj["bits"]?.jsonArray)
        val offset = obj["offset"]?.jsonPrimitive?.intOrNull ?: 0
        val upto = obj["upto"]?.jsonPrimitive?.intOrNull == 1
        val signed = obj["signed"]?.jsonPrimitive?.intOrNull == 1
        return YosysPort(direction, bits, offset, upto, signed)
    }

    private fun parseCell(obj: JsonObject): YosysCell
    {
        val hideName = obj["hide_name"]?.jsonPrimitive?.intOrNull == 1
        val type = obj["type"]!!.jsonPrimitive.content
        val parameters = parseStringMap(obj["parameters"]?.jsonObject)
        val attributes = parseStringMap(obj["attributes"]?.jsonObject)

        val portDirections = obj["port_directions"]?.jsonObject?.entries?.associate { (name, element) ->
            name to PortDirection.fromString(element.jsonPrimitive.content)
        } ?: emptyMap()

        val connections = obj["connections"]?.jsonObject?.entries?.associate { (name, element) ->
            name to parseBits(element.jsonArray)
        } ?: emptyMap()

        return YosysCell(hideName, type, parameters, attributes, portDirections, connections)
    }

    private fun parseNetname(obj: JsonObject): YosysNetname
    {
        val hideName = obj["hide_name"]?.jsonPrimitive?.intOrNull == 1
        val bits = parseBits(obj["bits"]?.jsonArray)
        val attributes = parseStringMap(obj["attributes"]?.jsonObject)
        return YosysNetname(hideName, bits, attributes)
    }

    // ─────────────────── 工具方法 ───────────────────

    /**
     * 解析 bits 数组: 整数 → [BitSignal.Wire], 字符串 → [BitSignal.Constant]
     */
    private fun parseBits(arr: JsonArray?): List<BitSignal>
    {
        if (arr == null) return emptyList()
        return arr.map { element ->
            val primitive = element.jsonPrimitive
            when
            {
                primitive.intOrNull != null -> BitSignal.Wire(primitive.int)
                else                        -> BitSignal.Constant(primitive.content)
            }
        }
    }

    /**
     * 解析 JSON 对象为 String→String 映射
     * 值可能是原始类型或嵌套对象, 统一转为字符串
     */
    private fun parseStringMap(obj: JsonObject?): Map<String, String>
    {
        if (obj == null) return emptyMap()
        return obj.entries.associate { (key, value) ->
            key to when (value)
            {
                is JsonPrimitive -> value.content
                else             -> value.toString()
            }
        }
    }
}
