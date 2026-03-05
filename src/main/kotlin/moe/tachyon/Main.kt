package moe.tachyon

import taboolib.common.platform.Plugin
import taboolib.common.platform.function.info

object Verilog: Plugin()
{
    override fun onEnable()
    {
        info("Successfully running verilog!")
    }

    override fun onDisable()
    {
        info("Verilog has been disabled!")
    }

    override fun onActive()
    {
        info("Verilog is active!")
    }

    override fun onLoad()
    {
        info("Verilog is loading!")
    }
}