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
package com.movtery.zalithlauncher.game.launch

import com.movtery.zalithlauncher.game.multirt.Runtime
import com.movtery.zalithlauncher.utils.device.isArmCpuInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvxCompatibilityTest {

    private fun runtime(arch: String?, javaVersion: Int) = Runtime(
        name = "test",
        versionString = "$javaVersion.0.1",
        arch = arch,
        javaVersion = javaVersion,
        isProvidedByLauncher = true,
        isJDK8 = javaVersion == 8
    )

    @Test
    fun `untrusted x86_64 environments disable AVX on all bundled JREs`() {
        for (javaVersion in listOf(8, 17, 21, 25)) {
            assertTrue(runtime("x86_64", javaVersion).shouldDisableAVX(true))
            assertTrue(runtime("amd64", javaVersion).shouldDisableAVX(true))
        }
    }

    @Test
    fun `trusted x86_64 environments keep AVX enabled`() {
        for (javaVersion in listOf(8, 17, 21, 25)) {
            assertFalse(runtime("x86_64", javaVersion).shouldDisableAVX(false))
            assertFalse(runtime("amd64", javaVersion).shouldDisableAVX(false))
        }
    }

    @Test
    fun `non x86_64 runtimes never get the flag`() {
        for (arch in listOf("aarch64", "arm64", "arm", "armeabi-v7a", "x86", "i386", null)) {
            assertFalse(runtime(arch, 25).shouldDisableAVX(true))
        }
    }

    @Test
    fun `arm cpuinfo detection`() {
        assertTrue(isArmCpuInfo("Processor\t: AArch64 Processor rev 2 (aarch64)\nCPU architecture: 8\n"))
        assertTrue(isArmCpuInfo("Processor\t: ARMv7 Processor rev 4 (v7l)"))
        assertTrue(isArmCpuInfo("CPU architecture: 7"))
        assertFalse(isArmCpuInfo("processor\t: 0\nmodel name\t: Intel(R) Core(TM) i3-10100F CPU @ 3.60GHz\n"))
        assertFalse(isArmCpuInfo(""))
    }
}
