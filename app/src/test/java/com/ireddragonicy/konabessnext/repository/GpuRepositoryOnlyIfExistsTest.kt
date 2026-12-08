package com.ireddragonicy.konabessnext.repository

import com.ireddragonicy.konabessnext.domain.*
import com.ireddragonicy.konabessnext.utils.UserMessageManager
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuRepositoryOnlyIfExistsTest {

    @Test
    fun `batchUpdateParameters with onlyIfExists does not add opp-hz or cx-level to inline level`() = runBlocking {
        val dtsLines = """
            /dts-v1/;
            / {
                soc {
                    qcom,kgsl-3d0@3d00000 {
                        compatible = "qcom,adreno-gpu-gen8-9-0", "qcom,kgsl-3d0";
                        qcom,gpu-pwrlevel-bins {
                            qcom,gpu-pwrlevels-0 {
                                qcom,gpu-pwrlevel@0 {
                                    reg = <0x0>;
                                    qcom,gpu-freq = <0x49040440>;
                                    qcom,level = <0x1c0>;
                                };
                            };
                        };
                    };
                };
            };
        """.trimIndent().lines()

        val dtsFileRepo = mockk<DtsFileRepository>(relaxed = true)
        coEvery { dtsFileRepo.loadDtsLines() } returns dtsLines

        val chipRepo = ChipRepository()
        val gpuDomainManager = GpuDomainManager(chipRepo)
        val repo = GpuRepository(
            dtsFileRepository = dtsFileRepo,
            gpuDomainManager = gpuDomainManager,
            ddrDomainManager = DdrDomainManager(),
            ufsDomainManager = UfsDomainManager(),
            gmuDomainManager = GmuDomainManager(),
            camIspDomainManager = CamIspDomainManager(),
            sdeDomainManager = SdeDomainManager(),
            rpmhDomainManager = RpmhDomainManager(),
            historyManager = HistoryManager(),
            chipRepository = chipRepo,
            userMessageManager = mockk<UserMessageManager>(relaxed = true)
        )

        repo.loadTable()
        repo.batchUpdateParameters(
            listOf(
                GpuRepository.ParameterUpdate(0, 0, "qcom,gpu-freq", "1200000000", onlyIfExists = true),
                GpuRepository.ParameterUpdate(0, 0, "opp-hz", "1200000000", onlyIfExists = true),
                GpuRepository.ParameterUpdate(0, 0, "qcom,level", "400", onlyIfExists = true),
                GpuRepository.ParameterUpdate(0, 0, "qcom,cx-level", "400", onlyIfExists = true),
                GpuRepository.ParameterUpdate(0, 0, "qcom,vdd-level", "400", onlyIfExists = true),
                GpuRepository.ParameterUpdate(0, 0, "opp-microvolt", "400", onlyIfExists = true)
            ),
            "Curve Editor Update"
        )
        repo.awaitPendingEdits()

        val updated = repo.dtsLines.value.joinToString("\n")
        assertTrue(updated.contains("0x47868c00")) // 1200000000 in hex
        assertTrue(updated.contains("0x190")) // 400 in hex
        assertFalse(updated.contains("opp-hz"))
        assertFalse(updated.contains("qcom,cx-level"))
        assertFalse(updated.contains("qcom,vdd-level"))
        assertFalse(updated.contains("opp-microvolt"))
    }
}
