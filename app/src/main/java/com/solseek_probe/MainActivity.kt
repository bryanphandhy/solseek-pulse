package com.solseek_probe

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.solseek_probe.ui.theme.SolseekProbeTheme

private val GeckoGreen = Color(0xFF4B9C1F)
private val SafeBg = Color(0xFFECFDF5)
private val DangerRed = Color(0xFFDC2626)

class MainActivity : ComponentActivity() {
    private val notifLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val incomingMint = intent?.dataString?.let { PulseLogic.extractMintFromQrOrUrl(it) }.orEmpty()

        setContent {
            SolseekProbeTheme(dynamicColor = false) {
                val vm: MainViewModel = viewModel()
                if (incomingMint.isNotBlank()) vm.runTokenScan(incomingMint)
                val state by vm.uiState.collectAsStateWithLifecycle()

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    SolSeekApp(
                        state = state,
                        vm = vm,
                        activity = this,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
                SeekerConnectDialogs(vm.dialogs)
            }
        }
    }
}

@Composable
fun SolSeekApp(
    state: WalletUiState,
    vm: MainViewModel,
    activity: ComponentActivity,
    modifier: Modifier = Modifier,
) {
    var tabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("Wallet & SKR", "Scan Safety", "Push Alerts")

    Column(modifier = modifier.fillMaxSize().background(Color(0xFFF8FAFC))) {
        Surface(color = Color.White, shadowElevation = 2.dp) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("SolSeek Pulse", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F172A))
                        Text("Seeker Native v1.3 · MWA Jupiter Swap", fontSize = 12.sp, color = GeckoGreen, fontWeight = FontWeight.SemiBold)
                    }
                    Surface(color = SafeBg, shape = RoundedCornerShape(999.dp)) {
                        Text(
                            text = if (state.address != null) "MWA: ${state.address.take(4)}…${state.address.takeLast(4)}" else "MWA Ready",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            color = GeckoGreen,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                TabRow(selectedTabIndex = tabIndex, containerColor = Color.White, contentColor = GeckoGreen) {
                    tabs.forEachIndexed { i, title ->
                        Tab(
                            selected = tabIndex == i,
                            onClick = { tabIndex = i },
                            text = { Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                        )
                    }
                }
            }
        }

        state.message?.let { msg ->
            Surface(
                color = Color(0xFFF1F8EB),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(msg, modifier = Modifier.padding(10.dp), fontSize = 12.sp, color = Color(0xFF14532D), fontWeight = FontWeight.Medium)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (tabIndex) {
                0 -> WalletAndMarketTab(state, vm, activity)
                1 -> ScanTokenTab(state, vm, activity)
                else -> AlertsAndWidgetTab(state, vm, activity)
            }

            Text(
                text = "Market & Onchain Data powered by CoinGecko API · Zero API keys bundled in APK",
                fontSize = 11.sp,
                color = Color(0xFF64748B),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun WalletAndMarketTab(state: WalletUiState, vm: MainViewModel, activity: ComponentActivity) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Seeker Connect · Mobile Wallet Adapter", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (state.address == null) {
                Text("Connect Phantom, Solflare, Seed Vault, or FakeWallet via native Android MWA.", fontSize = 12.sp, color = Color(0xFF475569))
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SeekerConnectButton(onClick = { vm.connect(activity) }, enabled = !state.isLoading)
                    OutlinedButton(
                        onClick = { vm.signInWithSolana(activity) },
                        enabled = !state.isLoading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Sign In With Solana (SIWS)", maxLines = 1, softWrap = false)
                    }
                }
            } else {
                Text("Wallet: ${state.address}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF334155))
                state.walletSnapshot?.let { snap ->
                    Text(
                        "${"%.4f".format(snap.solBalance)} SOL · ${"%.2f".format(snap.skrBalance)} SKR · ${PulseLogic.formatCompactUsd(snap.portfolioUsd)}",
                        fontWeight = FontWeight.Bold,
                        color = GeckoGreen,
                        fontSize = 14.sp,
                    )
                    if (snap.skrSolRatio > 0.0) {
                        Text(
                            "Seeker Genesis (SKR): $${"%.5f".format(snap.skrPriceUsd)} · 1 SKR = ${"%.6f".format(snap.skrSolRatio)} SOL",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF475569),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.signSolanaMemoTx(activity, "SolSeekPulse|CoinGeckoVerified") },
                        enabled = !state.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = GeckoGreen),
                    ) {
                        Text("Sign Solana Tx")
                    }
                    OutlinedButton(onClick = { vm.signMessage(activity, "Verify SolSeek Alert Wallet") }, enabled = !state.isLoading) {
                        Text("Sign Msg")
                    }
                }
                OutlinedButton(onClick = { vm.disconnect() }, enabled = !state.isLoading) {
                    Text("Disconnect")
                }
            }
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Live CoinGecko Pocket Pulse (incl. SKR)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { vm.refreshMarketPulse() },
                    enabled = !state.isLoading,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text("Refresh", maxLines = 1, softWrap = false)
                }
            }
            if (state.spotQuotes.isEmpty()) {
                Text("Loading live CoinGecko prices via zero-key proxy…", fontSize = 12.sp, color = Color(0xFF64748B))
            } else {
                val solQ = state.spotQuotes.firstOrNull { it.symbol == "SOL" }
                val skrQ = state.spotQuotes.firstOrNull { it.symbol == "SKR" }
                if (solQ != null && skrQ != null && skrQ.priceUsd > 0.0) {
                    val skrPerSol = PulseLogic.computeSkrPerSol(solQ.priceUsd, skrQ.priceUsd)
                    val relPerf = PulseLogic.computeRelativePerfPct(skrQ.change24h, solQ.change24h)
                    Surface(color = SafeBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "SKR/SOL Analytics: 1 SOL ≈ ${PulseLogic.formatTokenAmount(skrPerSol)} SKR · 24h Rel: ${"%+.2f".format(relPerf)}%",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF14532D),
                        )
                    }
                }
                state.spotQuotes.forEach { q ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(q.symbol, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                if (q.priceUsd < 0.01) "$${"%.6f".format(q.priceUsd)}" else "$${"%.3f".format(q.priceUsd)}",
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                "${"%+.2f".format(q.change24h)}%",
                                fontFamily = FontFamily.Monospace,
                                color = if (q.change24h >= 0) GeckoGreen else DangerRed,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanTokenTab(state: WalletUiState, vm: MainViewModel, activity: ComponentActivity) {
    val ctx = LocalContext.current
    val presets = listOf(
        "SKR" to "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3",
        "BONK" to "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
        "JUP" to "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
        "WIF" to "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
        "SOL" to "So11111111111111111111111111111111111111112",
    )
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Scan Before You Buy (Plain-English Audit)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            OutlinedTextField(
                value = state.scanInput,
                onValueChange = { vm.setScanInput(it) },
                label = { Text("Paste Mint or Solana QR payload") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { (sym, mint) ->
                    FilterChip(selected = state.scanInput == mint, onClick = { vm.runTokenScan(mint) }, label = { Text(sym) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.runTokenScan(state.scanInput) },
                    enabled = !state.isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = GeckoGreen),
                ) {
                    Text("Check Token")
                }
                OutlinedButton(onClick = {
                    val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip = cb.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                    if (clip.isNotBlank()) vm.runTokenScan(clip)
                }) {
                    Text("Paste")
                }
                OutlinedButton(onClick = {
                    val scanIntent = Intent("com.google.zxing.client.android.SCAN").apply {
                        putExtra("SCAN_MODE", "QR_CODE_MODE")
                    }
                    try {
                        ctx.startActivity(scanIntent)
                    } catch (_: Exception) {
                        vm.runTokenScan("SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3")
                    }
                }) {
                    Text("Scan QR")
                }
            }
        }
    }

    state.scanReport?.let { rep ->
        val safeColor = when (rep.verdict) {
            "LOOKS SAFE" -> GeckoGreen
            "BE CAREFUL" -> Color(0xFFD97706)
            else -> DangerRed
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${rep.name} (${rep.symbol})", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text("${rep.verdict} · ${rep.score}/100", color = safeColor, fontWeight = FontWeight.ExtraBold)
                }
                Text("CoinGecko TVL: ${PulseLogic.formatCompactUsd(rep.tvlUsd)} across ${rep.poolCount} Solana pools", fontSize = 13.sp)
                Text("Mint Lock: ${if (rep.mintAuthorityDisabled) "✅ Revoked" else "⚠️ Active"} · Freeze Lock: ${if (rep.freezeAuthorityDisabled) "✅ Revoked" else "⚠️ Active"}", fontSize = 13.sp)
                Text("1h Flow: ${rep.buys1h} buys / ${rep.sells1h} sells · Top holders: ${"%.1f".format(rep.topHoldersPct)}%", fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (state.address != null) {
                                vm.signSolanaMemoTx(activity, "SolSeekAudit|${rep.symbol}|${rep.score}/100")
                            } else {
                                vm.connect(activity)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = GeckoGreen),
                    ) {
                        Text(if (state.address != null) "Sign Audit On-Chain" else "Connect Wallet", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://jup.ag/swap/SOL-${rep.mint}")))
                    }) {
                        Text("Swap on Jupiter ↗", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    state.swapQuote?.let { q ->
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Live Jupiter v1 Swap Quote", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Surface(color = SafeBg, shape = RoundedCornerShape(999.dp)) {
                        Text(
                            "Zero-Key Proxy",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            color = GeckoGreen,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.1, 0.5, 1.0).forEach { amt ->
                        FilterChip(
                            selected = kotlin.math.abs(state.quoteSolAmount - amt) < 0.001,
                            onClick = { vm.refreshSwapQuote(amt) },
                            label = { Text("$amt SOL", maxLines = 1, softWrap = false) },
                        )
                    }
                }
                Text(
                    "${q.inUiAmount} SOL  →  ${PulseLogic.formatTokenAmount(q.outUiAmount)} ${q.outputSymbol}",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = GeckoGreen,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    "Route: ${q.routes.joinToString(" → ")} · Impact: ${PulseLogic.formatImpactPct(q.priceImpactPct)} · Slippage: ${"%.2f".format(q.slippageBps / 100.0)}%",
                    fontSize = 12.sp,
                    color = Color(0xFF475569),
                )
                state.lastSwapTxSummary?.let { sum ->
                    Surface(color = SafeBg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            sum,
                            modifier = Modifier.padding(8.dp),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF14532D),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (state.address != null) {
                                vm.signJupiterSwapTx(activity, q.outputMint, state.quoteSolAmount)
                            } else {
                                vm.connect(activity)
                            }
                        },
                        enabled = !state.isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = GeckoGreen),
                    ) {
                        Text("Sign Swap Tx (MWA)", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://jup.ag/swap/SOL-${q.outputMint}")))
                    }) {
                        Text("Jupiter ↗", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertsAndWidgetTab(state: WalletUiState, vm: MainViewModel, activity: ComponentActivity) {
    val ctx = LocalContext.current
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Android WorkManager & Push Alerts", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Surface(color = SafeBg, shape = RoundedCornerShape(999.dp)) {
                    Text(
                        if (state.backgroundMonitorEnabled) "15m BG ON" else "BG PAUSED",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        color = GeckoGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text("Threshold: |24h Move| >= ${"%.0f".format(state.alertThresholdPct)}% and TVL >= $25K · NetworkType.CONNECTED", fontSize = 12.sp, color = Color(0xFF475569))
            Surface(color = Color(0xFFF8FAFC), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(
                    state.lastWorkerStatus,
                    modifier = Modifier.padding(10.dp),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF14532D),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.runBackgroundWorkerNow() },
                    colors = ButtonDefaults.buttonColors(containerColor = GeckoGreen),
                ) {
                    Text("Run Worker Now", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = { vm.triggerPushAlert(ctx) }) {
                    Text("Send Push Alert", maxLines = 1, softWrap = false)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.toggleBackgroundWorker(!state.backgroundMonitorEnabled) }) {
                    Text(if (state.backgroundMonitorEnabled) "Pause 15m BG" else "Enable 15m BG", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = {
                    if (state.address != null) vm.signSolanaMemoTx(activity, "SolSeekAlert|Armed")
                    else vm.connect(activity)
                }) {
                    Text("Sign Watchlist", maxLines = 1, softWrap = false)
                }
            }
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Trending Long-Tail Solana Pools (CoinGecko)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            state.trendingPools.take(8).forEach { pool ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pool.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("TVL ${PulseLogic.formatCompactUsd(pool.tvlUsd)} · Vol ${PulseLogic.formatCompactUsd(pool.vol24hUsd)} · ${pool.riskLevel}", fontSize = 11.sp, color = Color(0xFF64748B))
                    }
                    Text(
                        "${"%+.1f".format(pool.chg24hPct)}%",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (pool.chg24hPct >= 0) GeckoGreen else DangerRed,
                    )
                }
            }
        }
    }

    if (state.statusLog.isNotEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Device Telemetry & MWA Log", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                state.statusLog.forEach { line ->
                    Text("• $line", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF334155))
                }
            }
        }
    }
}
