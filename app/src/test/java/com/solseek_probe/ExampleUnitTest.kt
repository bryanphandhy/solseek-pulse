package com.solseek_probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun formatCompactUsd_handlesAllScales() {
        assertEquals("$1.50B", PulseLogic.formatCompactUsd(1_500_000_000.0))
        assertEquals("$2.40M", PulseLogic.formatCompactUsd(2_400_000.0))
        assertEquals("$45.2K", PulseLogic.formatCompactUsd(45_200.0))
        assertEquals("$12.34", PulseLogic.formatCompactUsd(12.34))
    }

    @Test
    fun extractMintFromQrOrUrl_parsesSolanaPayAndRawMints() {
        val bonk = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
        assertEquals(bonk, PulseLogic.extractMintFromQrOrUrl(bonk))
        assertEquals(bonk, PulseLogic.extractMintFromQrOrUrl("solana:$bonk?label=SolSeek"))
        assertEquals("", PulseLogic.extractMintFromQrOrUrl("not-a-solana-address"))
        assertFalse(PulseLogic.isValidSolanaAddress("0x1234567890abcdef1234567890abcdef12345678"))
        assertTrue(PulseLogic.isValidSolanaAddress(bonk))
    }

    @Test
    fun evaluateAlertHit_picksQualifyingPool() {
        val pools = listOf(
            TrendingPoolAlert("TINY / SOL", "m1", 0.1, 2000.0, 500.0, 40.0, 2, 1, "CAUTION"),
            TrendingPoolAlert("BONK / SOL", "m2", 0.00001, 500_000.0, 1_200_000.0, 8.5, 45, 22, "HEALTHY"),
        )
        val hit = PulseLogic.evaluateAlertHit(pools, minMovePct = 5.0, minTvlUsd = 25_000.0)
        assertNotNull(hit)
        assertEquals("BONK / SOL", hit?.name)
    }

    @Test
    fun formatTokenAmount_andImpact_formatsAccurately() {
        assertEquals("3.06M", PulseLogic.formatTokenAmount(3_060_913.0))
        assertEquals("679.43", PulseLogic.formatTokenAmount(679.4276))
        assertEquals("12.345", PulseLogic.formatTokenAmount(12.3452))
        assertEquals("<0.01%", PulseLogic.formatImpactPct(0.004))
        assertEquals("0.08%", PulseLogic.formatImpactPct(0.0827))
    }

    @Test
    fun computeSkrPerSol_andRelativePerf_isAccurate() {
        assertEquals(6600.0, PulseLogic.computeSkrPerSol(66.0, 0.01), 0.01)
        assertEquals(0.0, PulseLogic.computeSkrPerSol(66.0, 0.0), 0.0001)
        assertEquals(1.75, PulseLogic.computeRelativePerfPct(2.25, 0.50), 0.001)
    }
}
