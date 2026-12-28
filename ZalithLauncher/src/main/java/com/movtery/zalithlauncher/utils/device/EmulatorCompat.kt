/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.movtery.zalithlauncher.utils.device

import android.os.Build
import java.io.File

/**
 * 模拟器兼容性信息。
 *
 * 以 BlueStacks 为代表的 x86_64 模拟器可能向 JVM 暴露实际无法执行的 AVX/AVX2 指令，
 * 其自带的 Vulkan 驱动也会在游戏调用 vkSetDebugUtilsObjectNameEXT 时崩溃。
 */
object EmulatorCompat {
    private val BLUESTACKS_MARKERS = listOf(
        "/system/bin/bstshutdown",
        "/system/bin/bstsvcmgrtest",
        "/system/bin/bstime",
        "/vendor/lib64/hw/gralloc.bst.so",
        "/vendor/lib/hw/gralloc.bst.so"
    )

    /** 是否运行在 BlueStacks 环境中 */
    val isBlueStacks: Boolean by lazy {
        BLUESTACKS_MARKERS.any { path ->
            runCatching { File(path).exists() }.getOrDefault(false)
        }
    }

    /**
     * 设备报告的 CPU/ABI 是否不可信，可能误报 x86_64 JVM 的 AVX 能力。
     * 仅应在运行 x86_64 JVM 时参考此值。
     */
    val hasUntrustedX86Avx: Boolean by lazy {
        isBlueStacks || hasArmCpuInfo() || hasMixedX86ArmAbis()
    }

    private fun hasArmCpuInfo(): Boolean {
        return runCatching {
            isArmCpuInfo(File("/proc/cpuinfo").readText())
        }.getOrDefault(false)
    }

    private fun hasMixedX86ArmAbis(): Boolean {
        val abis = Build.SUPPORTED_ABIS
        val hasX86_64 = abis.any { Architecture.archAsInt(it) == Architecture.ARCH_X86_64 }
        val hasArm = abis.any {
            val arch = Architecture.archAsInt(it)
            arch == Architecture.ARCH_ARM || arch == Architecture.ARCH_ARM64
        }
        return hasX86_64 && hasArm
    }
}

/** 判断 /proc/cpuinfo 内容是否描述 ARM 处理器（部分模拟器会将其伪装成 ARM 设备） */
fun isArmCpuInfo(cpuInfo: String): Boolean {
    if (cpuInfo.contains("aarch64", ignoreCase = true)) return true
    if (ARM_PROCESSOR_NAME_REGEX.containsMatchIn(cpuInfo)) return true
    return ARM_CPU_ARCHITECTURE_REGEX.containsMatchIn(cpuInfo)
}

private val ARM_PROCESSOR_NAME_REGEX = Regex("""\bARMv[6-9]\b""", RegexOption.IGNORE_CASE)
private val ARM_CPU_ARCHITECTURE_REGEX = Regex("""CPU architecture\s*:\s*[78]\b""")
