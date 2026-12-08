package com.ireddragonicy.konabessnext.repository

import com.ireddragonicy.konabessnext.core.interfaces.AssetDataSource
import com.ireddragonicy.konabessnext.core.interfaces.FileDataSource
import com.ireddragonicy.konabessnext.core.interfaces.SystemPropertySource
import com.ireddragonicy.konabessnext.core.model.AppError
import com.ireddragonicy.konabessnext.core.model.DomainResult
import com.ireddragonicy.konabessnext.core.processor.BootImageProcessor
import com.ireddragonicy.konabessnext.utils.UserMessageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import io.mockk.*
import android.content.SharedPreferences

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceRepositoryTest {

    private lateinit var deviceRepository: DeviceRepository
    private lateinit var fileDataSource: FileDataSource
    private lateinit var systemPropertySource: SystemPropertySource
    private lateinit var assetDataSource: AssetDataSource
    private lateinit var shellRepository: ShellRepository
    private lateinit var bootImageProcessor: BootImageProcessor
    private lateinit var prefs: SharedPreferences
    private lateinit var chipRepository: ChipRepository
    private lateinit var userMessageManager: UserMessageManager

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        
        fileDataSource = mockk(relaxed = true)
        systemPropertySource = mockk(relaxed = true)
        assetDataSource = mockk(relaxed = true)
        shellRepository = mockk(relaxed = true)
        bootImageProcessor = mockk(relaxed = true)
        prefs = mockk(relaxed = true)
        chipRepository = mockk(relaxed = true)
        userMessageManager = mockk(relaxed = true) // Mock it to verify calls

        every { fileDataSource.getFilesDir() } returns File("build/tmp/test_files")

        deviceRepository = DeviceRepository(
            fileDataSource,
            systemPropertySource,
            assetDataSource,
            shellRepository,
            bootImageProcessor,
            prefs,
            chipRepository,
            userMessageManager
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testCheckDevice_NoRoot_EmitsError() = runTest {
        // Given
        every { shellRepository.isRootMode } returns true
        coEvery { shellRepository.isRootAvailable() } returns false
        
        // When
        val result = deviceRepository.checkDevice()
        
        // Then
        assertTrue(result is DomainResult.Failure)
        assertTrue((result as DomainResult.Failure).error is AppError.RootAccessError)

        // Verify root check happened
        coVerify(exactly = 1) { shellRepository.isRootAvailable() }
        
        // Verify Error Emitted
        verify { userMessageManager.emitError("Root Access Required", any()) }
        
        // Verify NO extensive setup commands ran
        coVerify(exactly = 0) { shellRepository.execAndCheck(any()) }
    }

    @Test
    fun testWriteBootImage_ReturnsIoErrorIfImageTooLarge() = runTest {
        // Given
        val testDir = File("build/tmp/test_files")
        val vbootDir = File(testDir, "partitions/vendor_boot")
        vbootDir.mkdirs()
        val bootNew = File(vbootDir, "boot_new.img")
        bootNew.writeBytes(ByteArray(1024)) // 1024 bytes
        
        every { fileDataSource.getFilesDir() } returns testDir
        // Mock system properties to resolve partition path
        every { systemPropertySource.get("ro.boot.slot_suffix", "") } returns "_a"
        every { shellRepository.isRootMode } returns true
        coEvery { shellRepository.isRootAvailable() } returns true
        
        // Mock execution of dd to get boot image (prefetch) and the write command
        coEvery { shellRepository.execAndCheck(any()) } returns true
        
        // Mock partition probe and blockdev returning a SMALLER size (512 bytes)
        coEvery { shellRepository.execForOutput(match { it.contains("VENDOR_BOOT=") }) } returns listOf(
            "VENDOR_BOOT=/dev/block/bootdevice/by-name/vendor_boot_a"
        )
        coEvery { shellRepository.execForOutput(match { it.contains("blockdev") }) } returns listOf("512")

        // First we must ensure bootName is set.
        val getBootResult = deviceRepository.getBootImage()
        assertTrue(getBootResult is DomainResult.Success)

        // When
        val writeResult = deviceRepository.writeBootImage()

        // Then
        assertTrue(writeResult is DomainResult.Failure)
        val error = (writeResult as DomainResult.Failure).error
        assertTrue(error is AppError.IoError)
        assertTrue(
            "Message should contain 'exceeds partition size' but was: ${error.message}",
            error.message.contains("exceeds partition size")
        )

        // Cleanup
        testDir.deleteRecursively()
    }

    @Test
    fun testCheckDevice_UsesBootDtbIdx4_OverSharedCompatibleDtb0() = runTest {
        val testDir = File("build/tmp/test_dtb_idx")
        val vbootDir = File(testDir, "partitions/vendor_boot")
        vbootDir.mkdirs()

        File(vbootDir, "0.dts").writeText(
            """
            /dts-v1/;
            / {
                model = "Qualcomm Technologies, Inc. Alor Interposer";
                compatible = "qcom,alor";
                qcom,msm-id = <0x10002c0 0x10000>;
            };
            """.trimIndent()
        )
        File(vbootDir, "4.dts").writeText(
            """
            /dts-v1/;
            / {
                model = "Qualcomm Technologies, Inc. Alor SoC";
                compatible = "qcom,alor";
                qcom,msm-id = <0x2ad 0x10000>;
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
            """.trimIndent()
        )

        every { fileDataSource.getFilesDir() } returns testDir
        every { shellRepository.isRootMode } returns true
        coEvery { shellRepository.isRootAvailable() } returns true
        coEvery { shellRepository.execAndCheck(any()) } returns true
        every { systemPropertySource.get("ro.boot.dtb_idx", "") } returns "4"
        coEvery { shellRepository.execForOutput("cat /sys/class/kgsl/kgsl-3d0/gpu_model 2>/dev/null") } returns listOf("Adreno829")

        val repo = DeviceRepository(
            fileDataSource,
            systemPropertySource,
            assetDataSource,
            shellRepository,
            bootImageProcessor,
            prefs,
            chipRepository,
            userMessageManager
        )

        val result = repo.checkDevice(com.ireddragonicy.konabessnext.model.TargetPartition.VENDOR_BOOT)
        assertTrue(result is DomainResult.Success)
        assertEquals(4, repo.activeDtbId)
        val dtb4 = (result as DomainResult.Success).data.first { it.id == 4 }
        assertTrue(dtb4.type.name.contains("Adreno829"))

        testDir.deleteRecursively()
    }
}
