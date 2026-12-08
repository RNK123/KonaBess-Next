package com.ireddragonicy.konabessnext.repository

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimeGpuFrequencyLockTest {
    private val hzTarget = GpuFrequencyLockTarget(
        minPath = "/gpu/min_freq",
        maxPath = "/gpu/max_freq",
        hzPerUnit = 1L,
    )

    @Test
    fun `lowering range writes min before max`() {
        assertEquals(
            listOf(
                "echo 902000000 > '/gpu/min_freq'",
                "echo 902000000 > '/gpu/max_freq'",
            ),
            RuntimeGpuFrequencyLock.buildTransitionCommands(
                target = hzTarget,
                currentMin = 1_200_000_000L,
                currentMax = 1_200_000_000L,
                requestedMin = 902_000_000L,
                requestedMax = 902_000_000L,
            ),
        )
    }

    @Test
    fun `raising range writes max before min`() {
        assertEquals(
            listOf(
                "echo 403 > '/gpu/max_freq'",
                "echo 403 > '/gpu/min_freq'",
            ),
            RuntimeGpuFrequencyLock.buildTransitionCommands(
                target = hzTarget.copy(hzPerUnit = 1_000_000L),
                currentMin = 301L,
                currentMax = 301L,
                requestedMin = 403L,
                requestedMax = 403L,
            ),
        )
    }

    @Test
    fun `restoring a wider range expands both boundaries safely`() {
        assertEquals(
            listOf(
                "echo 1225 > '/gpu/max_freq'",
                "echo 195 > '/gpu/min_freq'",
            ),
            RuntimeGpuFrequencyLock.buildTransitionCommands(
                target = hzTarget.copy(hzPerUnit = 1_000_000L),
                currentMin = 925L,
                currentMax = 925L,
                requestedMin = 195L,
                requestedMax = 1_225L,
            ),
        )
    }

    @Test
    fun `resolver ignores empty devfreq shells and falls back to KGSL MHz controls`() = runTest {
        val shell = object : ShellExecutor {
            override val isRootMode: Boolean = true

            override suspend fun execForOutput(vararg commands: String): List<String> = emptyList()

            override suspend fun execAndCheck(vararg commands: String): Boolean {
                return commands.singleOrNull()?.contains("min_clock_mhz") == true
            }
        }

        assertEquals(
            GpuFrequencyLockTarget(
                minPath = "/sys/class/kgsl/kgsl-3d0/min_clock_mhz",
                maxPath = "/sys/class/kgsl/kgsl-3d0/max_clock_mhz",
                hzPerUnit = 1_000_000L,
            ),
            RuntimeGpuFrequencyLock.resolve(shell),
        )
    }
}
