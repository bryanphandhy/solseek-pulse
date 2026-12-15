package com.solseek_probe

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SpotQuote(
    val id: String,
    val symbol: String,
    val priceUsd: Double,
    val change24h: Double,
)

data class TrendingPoolAlert(
    val name: String,
    val mint: String,
    val priceUsd: Double,
    val tvlUsd: Double,
    val vol24hUsd: Double,
    val chg24hPct: Double,
    val buys1h: Int,
    val sells1h: Int,
    val riskLevel: String,
)

data class TokenScanReport(
    val mint: String,
    val name: String,
    val symbol: String,
    val priceUsd: Double,
    val tvlUsd: Double,
    val poolCount: Int,
    val mintAuthorityDisabled: Boolean,
    val freezeAuthorityDisabled: Boolean,
    val topHoldersPct: Double,
    val buys1h: Int,
    val sells1h: Int,
    val score: Int,
    val verdict: String,
)

data class WalletSnapshot(
    val pubkey: String,
    val solBalance: Double,
    val solPriceUsd: Double,
    val skrBalance: Double = 0.0,
    val skrPriceUsd: Double = 0.0,
    val skrSolRatio: Double = 0.0,
    val portfolioUsd: Double,
)

data class SwapQuote(
    val inputMint: String,
    val outputMint: String,
    val inUiAmount: Double,
    val outUiAmount: Double,
    val outputSymbol: String,
    val priceImpactPct: Double,
    val slippageBps: Int,
    val routes: List<String>,
)

data class SwapTxBundle(
    val txBytes: ByteArray,
    val outUiAmount: Double,
    val outputSymbol: String,
    val routes: List<String>,
    val lastValidBlockHeight: Long,
    val prioritizationFeeLamports: Long,
)

object PulseLogic {
    fun formatCompactUsd(v: Double): String {
        val abs = kotlin.math.abs(v)
        val sign = if (v < 0) "-" else ""
        return when {
            abs >= 1_000_000_000.0 -> "${sign}$${"%.2f".format(abs / 1_000_000_000.0)}B"
            abs >= 1_000_000.0 -> "${sign}$${"%.2f".format(abs / 1_000_000.0)}M"
            abs >= 1_000.0 -> "${sign}$${"%.1f".format(abs / 1_000.0)}K"
            abs >= 1.0 -> "${sign}$${"%.2f".format(abs)}"
            abs > 0.0 -> "${sign}$${"%.6f".format(abs)}"
            else -> "$0.00"
        }
    }

    fun isValidSolanaAddress(raw: String): Boolean {
        val trimmed = raw.trim()
        return Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(trimmed)
    }

    fun extractMintFromQrOrUrl(raw: String): String {
        val clean = raw.trim()
        if (isValidSolanaAddress(clean)) return clean
        val match = Regex("[1-9A-HJ-NP-Za-km-z]{32,44}").find(clean)
        return match?.value ?: ""
    }

    fun formatTokenAmount(v: Double): String {
        val abs = kotlin.math.abs(v)
        return when {
            abs >= 1_000_000.0 -> "${"%.2f".format(abs / 1_000_000.0)}M"
            abs >= 10_000.0 -> "${"%.1f".format(abs / 1_000.0)}K"
            abs >= 100.0 -> "${"%.2f".format(abs)}"
            abs >= 1.0 -> "${"%.3f".format(abs)}"
            abs > 0.0 -> "${"%.5f".format(abs)}"
            else -> "0"
        }
    }

    fun formatImpactPct(pct: Double): String {
        val clean = kotlin.math.abs(pct)
        return if (clean < 0.01) "<0.01%" else "${"%.2f".format(clean)}%"
    }

    fun computeSkrPerSol(solUsd: Double, skrUsd: Double): Double =
        if (solUsd > 0.0 && skrUsd > 0.0) solUsd / skrUsd else 0.0

    fun computeRelativePerfPct(assetChange24h: Double, solChange24h: Double): Double =
        assetChange24h - solChange24h

    fun evaluateAlertHit(pools: List<TrendingPoolAlert>, minMovePct: Double, minTvlUsd: Double): TrendingPoolAlert? =
        pools.firstOrNull { kotlin.math.abs(it.chg24hPct) >= minMovePct && it.tvlUsd >= minTvlUsd }
            ?: pools.firstOrNull { it.tvlUsd >= minTvlUsd }
            ?: pools.firstOrNull()
}

object SolSeekRepository {
    // Zero CoinGecko API keys in APK — calls go strictly through our Vercel proxy backend.
    const val BACKEND_BASE = "https://solseek-backend.vercel.app/api/pulse"

    private fun getJson(urlStr: String): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/json")
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) {
            throw RuntimeException("Backend HTTP $code: $text")
        }
        return JSONObject(text)
    }

    fun fetchAlertsAndSpot(): Pair<List<SpotQuote>, List<TrendingPoolAlert>> {
        val json = getJson("$BACKEND_BASE?action=alerts")
        val pricesObj = json.optJSONObject("prices") ?: JSONObject()
        val labelMap = linkedMapOf(
            "solana" to "SOL",
            "seeker" to "SKR",
            "usd-coin" to "USDC",
            "bonk" to "BONK",
            "jupiter-exchange-solana" to "JUP",
            "dogwifcoin" to "WIF",
            "jito-governance-token" to "JTO",
            "nvidia-xstock" to "NVDAx",
            "tesla-xstock" to "TSLAx",
            "ondo-us-dollar-yield" to "USDY",
        )
        val spots = labelMap.entries.mapNotNull { (id, sym) ->
            val o = pricesObj.optJSONObject(id) ?: return@mapNotNull null
            SpotQuote(
                id = id,
                symbol = sym,
                priceUsd = o.optDouble("usd", 0.0),
                change24h = o.optDouble("usd_24h_change", 0.0),
            )
        }
        val arr = json.optJSONArray("pools")
        val pools = mutableListOf<TrendingPoolAlert>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                pools += TrendingPoolAlert(
                    name = p.optString("name", "Pool"),
                    mint = p.optString("mint", ""),
                    priceUsd = p.optDouble("priceUsd", 0.0),
                    tvlUsd = p.optDouble("tvlUsd", 0.0),
                    vol24hUsd = p.optDouble("vol24hUsd", 0.0),
                    chg24hPct = p.optDouble("chg24hPct", 0.0),
                    buys1h = p.optInt("buys1h", 0),
                    sells1h = p.optInt("sells1h", 0),
                    riskLevel = p.optString("riskLevel", "HEALTHY"),
                )
            }
        }
        return spots to pools
    }

    fun scanToken(mint: String): TokenScanReport {
        val enc = URLEncoder.encode(mint.trim(), "UTF-8")
        val j = getJson("$BACKEND_BASE?action=scan&mint=$enc")
        return TokenScanReport(
            mint = j.optString("mint", mint),
            name = j.optString("name", "Solana Token"),
            symbol = j.optString("symbol", "SPL"),
            priceUsd = j.optDouble("priceUsd", 0.0),
            tvlUsd = j.optDouble("tvlUsd", 0.0),
            poolCount = j.optInt("poolCount", 0),
            mintAuthorityDisabled = j.optBoolean("mintAuthorityDisabled", false),
            freezeAuthorityDisabled = j.optBoolean("freezeAuthorityDisabled", false),
            topHoldersPct = j.optDouble("topHoldersPct", 0.0),
            buys1h = j.optInt("buys1h", 0),
            sells1h = j.optInt("sells1h", 0),
            score = j.optInt("score", 0),
            verdict = j.optString("verdict", "BE CAREFUL"),
        )
    }

    fun fetchWallet(pubkey: String, cluster: String = "devnet"): WalletSnapshot {
        val enc = URLEncoder.encode(pubkey.trim(), "UTF-8")
        val j = getJson("$BACKEND_BASE?action=wallet&cluster=$cluster&pubkey=$enc")
        return WalletSnapshot(
            pubkey = pubkey,
            solBalance = j.optDouble("solBalance", 0.0),
            solPriceUsd = j.optDouble("solPriceUsd", 0.0),
            skrBalance = j.optDouble("skrBalance", 0.0),
            skrPriceUsd = j.optDouble("skrPriceUsd", 0.0),
            skrSolRatio = j.optDouble("skrSolRatio", 0.0),
            portfolioUsd = j.optDouble("portfolioUsd", 0.0),
        )
    }

    fun fetchSwapQuote(outputMint: String, amountLamports: Long = 100_000_000L, slippageBps: Int = 50): SwapQuote {
        val enc = URLEncoder.encode(outputMint.trim(), "UTF-8")
        val j = getJson("$BACKEND_BASE?action=quote&outputMint=$enc&amountLamports=$amountLamports&slippageBps=$slippageBps")
        val arr = j.optJSONArray("routes")
        val routes = mutableListOf<String>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val r = arr.optString(i, "")
                if (r.isNotBlank()) routes += r
            }
        }
        return SwapQuote(
            inputMint = j.optString("inputMint", "So11111111111111111111111111111111111111112"),
            outputMint = j.optString("outputMint", outputMint),
            inUiAmount = j.optDouble("inUiAmount", amountLamports / 1e9),
            outUiAmount = j.optDouble("outUiAmount", 0.0),
            outputSymbol = j.optString("outputSymbol", "SPL"),
            priceImpactPct = j.optDouble("priceImpactPct", 0.0),
            slippageBps = j.optInt("slippageBps", slippageBps),
            routes = if (routes.isEmpty()) listOf("Jupiter Aggregator") else routes,
        )
    }

    fun buildJupiterSwapTx(
        userPubkey: String,
        outputMint: String,
        amountLamports: Long = 100_000_000L,
        slippageBps: Int = 50,
    ): SwapTxBundle {
        val pEnc = URLEncoder.encode(userPubkey.trim(), "UTF-8")
        val mEnc = URLEncoder.encode(outputMint.trim(), "UTF-8")
        val j = getJson("$BACKEND_BASE?action=swap_tx&userPublicKey=$pEnc&outputMint=$mEnc&amountLamports=$amountLamports&slippageBps=$slippageBps")
        val b64 = j.getString("txBase64")
        val arr = j.optJSONArray("routes")
        val routes = mutableListOf<String>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val r = arr.optString(i, "")
                if (r.isNotBlank()) routes += r
            }
        }
        return SwapTxBundle(
            txBytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT),
            outUiAmount = j.optDouble("outUiAmount", 0.0),
            outputSymbol = j.optString("outputSymbol", "SPL"),
            routes = if (routes.isEmpty()) listOf("Jupiter Aggregator") else routes,
            lastValidBlockHeight = j.optLong("lastValidBlockHeight", 0L),
            prioritizationFeeLamports = j.optLong("prioritizationFeeLamports", 0L),
        )
    }

    fun buildUnsignedMemoTx(payerPubkey: String, note: String, cluster: String = "devnet"): ByteArray {
        val pEnc = URLEncoder.encode(payerPubkey.trim(), "UTF-8")
        val nEnc = URLEncoder.encode(note, "UTF-8")
        val j = getJson("$BACKEND_BASE?action=tx&cluster=$cluster&payer=$pEnc&note=$nEnc")
        val b64 = j.getString("txBase64")
        return android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
    }
}

object AlertNotifier {
    private const val CHANNEL_ID = "solseek_price_alerts"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "CoinGecko Solana Alerts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Live price, liquidity, and safety triggers from CoinGecko Onchain"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(ch)
        }
    }

    fun fireAlert(context: Context, title: String, body: String, swapMint: String = ""): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ActivityCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            if (swapMint.isNotBlank()) data = android.net.Uri.parse("solana:$swapMint")
        }
        val pi = PendingIntent.getActivity(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val targetMint = swapMint.ifBlank { "So11111111111111111111111111111111111111112" }
        val swapIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://jup.ag/swap/USDC-$targetMint"))
        val swapPi = PendingIntent.getActivity(
            context,
            1002,
            swapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .addAction(android.R.drawable.ic_menu_send, "Swap on Jupiter", swapPi)
            .build()
        NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % 10000).toInt(), notif)
        return true
    }
}
