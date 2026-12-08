package com.ireddragonicy.konabessnext.core.scanner

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AlorDtsScannerTest {

    @Test
    fun `alor dts ignores ufshc opp table and resolves 480 inline levels`() = runBlocking {
        val alorSnippet = """
            /dts-v1/;
            / {
                model = "Qualcomm Technologies, Inc. Alor SoC";
                compatible = "qcom,alor";
                qcom,msm-id = <0x2ad 0x10000>;
                soc {
                    ufshc-opp-table {
                        compatible = "operating-points-v2";
                        opp-100000000 {
                            opp-hz = /bits/ 64 <100000000>;
                        };
                    };
                    sdhc2-opp-table {
                        compatible = "operating-points-v2";
                    };
                    qcom,kgsl-3d0@3d00000 {
                        compatible = "qcom,adreno-gpu-gen8-9-0", "qcom,kgsl-3d0";
                        qcom,gpu-pwrlevel-bins {
                            compatible = "qcom,gpu-pwrlevels-bins";
                            qcom,gpu-pwrlevels-0 {
                                qcom,initial-pwrlevel = <0x10>;
                                qcom,gpu-pwrlevel@0 {
                                    reg = <0x0>;
                                    qcom,gpu-freq = <0x49040440>;
                                    qcom,level = <0x1c0>;
                                };
                                qcom,gpu-pwrlevel@1 {
                                    reg = <0x1>;
                                    qcom,gpu-freq = <0x448b9b80>;
                                    qcom,level = <0x1b0>;
                                };
                                qcom,gpu-pwrlevel@16 {
                                    reg = <0x10>;
                                    qcom,gpu-freq = <0xb9f76c0>;
                                    qcom,level = <0x34>;
                                };
                            };
                        };
                    };
                };
            };
        """.trimIndent()

        val result = DtsScanner.scanContent(alorSnippet, 4, runtimeGpuModel = "Adreno829")
        assertTrue(result.isValid)
        assertEquals(VoltageType.INLINE_LEVEL, result.voltageType)
        assertNull(result.voltageTablePattern)
        assertEquals(480, result.levelCount)
        assertEquals("Adreno829", result.gpuModel)
        assertEquals("qcom,adreno-gpu-gen8-9-0, qcom,kgsl-3d0", result.gpuCompatible)

        val chip = DtsScanner.toChipDefinition(result)
        assertTrue(chip.ignoreVoltTable)
        assertNull(chip.voltTablePattern)
        assertEquals(480, chip.levelCount)
        assertEquals("alor_480", chip.levelPreset)
        assertTrue(chip.name.contains("Adreno829"))
        assertEquals("448 - TURBO_L3", chip.resolvedLevels[447])
        assertEquals("432 - TURBO_L2", chip.resolvedLevels[431])
    }
}
