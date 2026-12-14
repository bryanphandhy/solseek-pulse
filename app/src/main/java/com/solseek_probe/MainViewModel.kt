package com.solseek_probe

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WalletUiState(
    val address: String? = null,
    val cluster: String = "devnet",
    val isLoading: Boolean = false,
    val message: String? = null,
    val lastTxSignature: String? = null,
    val spotQuotes: List<SpotQuote> = emptyList(),
    val trendingPools: List<TrendingPoolAlert> = emptyList(),
    val scanInput: String = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
    val scanReport: TokenScanReport? = null,
    val walletSnapshot: WalletSnapshot? = null,
    val alertThresholdPct: Double = 5.0,
    val alertMinTvlUsd: Double = 25_000.0,
    val statusLog: List<String> = emptyList(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()

    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("SolSeek Pulse", "https://solseek-backend.vercel.app", "icon.png"),
            chain = "solana:devnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _uiState = MutableStateFlow(WalletUiState())
    val uiState: StateFlow<WalletUiState> = _uiState.asStateFlow()

    init {
        seekerConnect.authorization
            .onEach { authorization ->
                val addr = authorization?.accounts?.firstOrNull()?.address
                _uiState.update { it.copy(address = addr) }
                if (addr != null) refreshWalletSnapshot(addr)
            }
            .launchIn(viewModelScope)

        viewModelScope.launch {
            seekerConnect.restore()
            refreshMarketPulse()
            runTokenScan("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263")
        }
    }

    fun setScanInput(v: String) {
        _uiState.update { it.copy(scanInput = v) }
    }

    fun setAlertMovePct(v: Double) {
        _uiState.update { it.copy(alertThresholdPct = v.coerceIn(1.0, 100.0)) }
    }

    fun refreshMarketPulse() = viewModelScope.launch {
        _uiState.update { it.copy(isLoading = true) }
        try {
            val (spots, pools) = withContext(Dispatchers.IO) { SolSeekRepository.fetchAlertsAndSpot() }
            _uiState.update { it.copy(spotQuotes = spots, trendingPools = pools) }
            val sol = spots.firstOrNull { it.symbol == "SOL" }
            val skr = spots.firstOrNull { it.symbol == "SKR" }
            if (sol != null) {
                val skrTxt = if (skr != null && skr.priceUsd > 0) " · SKR $${"%.4f".format(skr.priceUsd)}" else ""
                SolSeekPortfolioWidget.saveSnapshot(
                    getApplication(),
                    "SOL $${"%.2f".format(sol.priceUsd)} (${"%+.1f".format(sol.change24h)}%)$skrTxt",
                    "CoinGecko Onchain · ${pools.size} trending Solana pools tracked",
                )
            }
            appendLog("Synced ${spots.size} CoinGecko spot prices & ${pools.size} live Solana pools")
        } catch (e: Exception) {
            _uiState.update { it.copy(message = "Market sync note: ${e.message}") }
        } finally {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun runTokenScan(rawInput: String) = viewModelScope.launch {
        val mint = PulseLogic.extractMintFromQrOrUrl(rawInput)
        if (mint.isBlank()) {
            _uiState.update { it.copy(message = "Enter or paste a valid Solana Base58 token mint.") }
            return@launch
        }
        _uiState.update { it.copy(scanInput = mint, isLoading = true, message = "Scanning $mint via CoinGecko + Jupiter…") }
        try {
            val report = withContext(Dispatchers.IO) { SolSeekRepository.scanToken(mint) }
            _uiState.update { it.copy(scanReport = report, message = "${report.symbol}: ${report.verdict} (${report.score}/100)") }
            appendLog("Scanned ${report.symbol}: ${report.verdict} (${report.score}/100, TVL ${PulseLogic.formatCompactUsd(report.tvlUsd)})")
        } catch (e: Exception) {
            _uiState.update { it.copy(message = "Scan error: ${e.message}") }
        } finally {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    fun refreshWalletSnapshot(pubkey: String) = viewModelScope.launch {
        try {
            val snap = withContext(Dispatchers.IO) { SolSeekRepository.fetchWallet(pubkey, _uiState.value.cluster) }
            _uiState.update { it.copy(walletSnapshot = snap) }
            SolSeekPortfolioWidget.saveSnapshot(
                getApplication(),
                "${"%.3f".format(snap.solBalance)} SOL (${PulseLogic.formatCompactUsd(snap.portfolioUsd)})",
                "Wallet ${pubkey.take(4)}…${pubkey.takeLast(4)} · CoinGecko SOL $${"%.2f".format(snap.solPriceUsd)}",
            )
        } catch (_: Exception) {}
    }

    fun triggerPushAlert(context: Context) {
        val st = _uiState.value
        val hit = PulseLogic.evaluateAlertHit(st.trendingPools, st.alertThresholdPct, st.alertMinTvlUsd)
        val title = if (hit != null) "SolSeek Alert: ${hit.name} (${"%+.1f".format(hit.chg24hPct)}%)" else "SolSeek CoinGecko Alert Armed"
        val body = if (hit != null) {
            "TVL ${PulseLogic.formatCompactUsd(hit.tvlUsd)} · 24h Vol ${PulseLogic.formatCompactUsd(hit.vol24hUsd)} · Risk ${hit.riskLevel}. Tap to inspect & trade safely."
        } else {
            "Monitoring Solana Onchain pools via CoinGecko API."
        }
        val sent = AlertNotifier.fireAlert(context, title, body, hit?.mint.orEmpty())
        _uiState.update {
            it.copy(message = if (sent) "Push Notification fired: $title" else "Notification permission needed on Android 13+; alert logged in feed.")
        }
        appendLog("Alert Trigger -> $title")
    }

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        perform("connect") {
            val auth = seekerConnect.connect(host)
            val addr = auth.accounts.first().address
            "Connected MWA Wallet ${addr.take(4)}…${addr.takeLast(4)}"
        }
    }

    fun signInWithSolana(host: ComponentActivity) = host.lifecycleScope.launch {
        perform("signIn") {
            val res = seekerConnect.signIn(host, SeekerSignInPayload(statement = "Sign in to SolSeek Pulse (CoinGecko + Seeker)"))
            "SIWS verified: ${res.address.take(4)}…${res.address.takeLast(4)}"
        }
    }

    fun signMessage(host: ComponentActivity, message: String) = host.lifecycleScope.launch {
        perform("signMessage") {
            val address = checkNotNull(_uiState.value.address) { "Connect wallet first" }
            val signature = seekerConnect.signMessages(host, listOf(address), listOf(message.encodeToByteArray())).single()
            "Signed (${signature.size}B): ${Base58.encodeToString(signature).take(16)}…"
        }
    }

    fun signSolanaMemoTx(host: ComponentActivity, note: String) = host.lifecycleScope.launch {
        perform("signTransaction") {
            val address = checkNotNull(_uiState.value.address) { "Connect wallet first" }
            val unsignedBytes = withContext(Dispatchers.IO) {
                SolSeekRepository.buildUnsignedMemoTx(address, note, _uiState.value.cluster)
            }
            val signedBytes = seekerConnect.signTransactions(host, listOf(unsignedBytes)).single()
            val sigPreview = Base58.encodeToString(signedBytes.take(16).toByteArray())
            _uiState.update { it.copy(lastTxSignature = sigPreview) }
            "Signed Solana Tx (${signedBytes.size} bytes) via MWA / Seeker Connect!"
        }
    }

    fun disconnect() = viewModelScope.launch {
        perform("disconnect") {
            seekerConnect.disconnect()
            _uiState.update { it.copy(walletSnapshot = null, lastTxSignature = null) }
            "Disconnected wallet cleanly"
        }
    }

    private suspend fun perform(op: String, action: suspend () -> String?) {
        _uiState.update { it.copy(isLoading = true, message = "$op…") }
        try {
            val msg = action()
            _uiState.update { it.copy(message = msg) }
            if (msg != null) appendLog("$op: $msg")
        } catch (e: SeekerConnectException) {
            val m = "$op notice: ${e.code}"
            _uiState.update { it.copy(message = m) }
            appendLog(m)
        } catch (e: Exception) {
            val m = "$op notice: ${e.message}"
            _uiState.update { it.copy(message = m) }
            appendLog(m)
        } finally {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    private fun appendLog(line: String) {
        _uiState.update { it.copy(statusLog = (listOf(line) + it.statusLog).take(12)) }
    }
}
