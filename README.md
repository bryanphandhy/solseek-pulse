# SolSeek Pulse — Native Android CoinGecko & Seeker Connect App

**Track:** CoinGecko *Long Tail* Hackathon — **Seeker Mobile Apps**  
**Installable Signed Release APK (v1.1.0):** [Download SolSeekPulse-v1.1.0-release.apk](https://github.com/bryanphandhy/solseek-pulse/releases/download/v1.1.0/SolSeekPulse-v1.1.0-release.apk) ([Release v1.1.0](https://github.com/bryanphandhy/solseek-pulse/releases/tag/v1.1.0))  
**Narrated 720p Emulator + FakeWallet MWA Demo (77s, YouTube):** https://youtu.be/MhT6WofoLZA ([Interactive Player](https://solseek-backend.vercel.app/demo.html)) ([Direct HD MP4](https://github.com/bryanphandhy/solseek-pulse/releases/download/v1.1.0/SolSeekPulse-v1.1.0-showcase-hd.mp4))  
**Zero-Key CoinGecko Backend Proxy & Verified MWA Origin:** https://solseek-backend.vercel.app/ (`/.well-known/assetlinks.json`, `/icon.png`, `/privacy.html`, `GET /api/pulse?action=spot|alerts|scan|wallet|tx`)  
**Solana dApp Store Ready:** Complete publishing package included in [`publishing/config.yaml`](./publishing/config.yaml) (`512×512` icon, `1200×600` banner, 5 vertical screenshots, MIT license, Privacy Policy)  
**Built From Official Solana Mobile Template:** `kotlin-compose-minimal` (`com.solanamobile:seeker-connect:0.2.0` + Mobile Wallet Adapter + Jetpack Compose)  
**License:** MIT · **API Keys Bundled in APK:** **`0`** (Verified via binary scan)

## Real Android Emulator & FakeWallet MWA Flow Screenshots

| Wallet & SKR Pulse | FakeWallet Authorize | Sign Solana Tx (MWA) | Signed 200B Result | Scan JUP 100/100 | Android Push Shade |
|---|---|---|---|---|---|
| ![Home](docs/screenshots/01_wallet_market_pulse.png) | ![Auth](docs/screenshots/02_mwa_connect_0.png) | ![Sign](docs/screenshots/03b_mwa_sign_dialog_0.png) | ![Signed](docs/screenshots/03c_after_sign_tx.png) | ![Scan](docs/screenshots/05_scan_jup.png) | ![Push](docs/screenshots/07_android_notification.png) |

> *"Native mobile intelligence in your pocket — verified before you tap."*  
> **SolSeek Pulse** turns **CoinGecko API & CoinGecko Onchain** data into native Android capabilities that only make sense on a phone:
> 1. **Real Android Push Notifications (`AlertNotifier`):** Alerts when CoinGecko Solana Onchain pools cross configurable 24h momentum & `$25K+` liquidity thresholds — never relying on an open browser tab.
> 2. **Native Android Home-Screen Widget (`SolSeekPortfolioWidget`):** Glanceable `AppWidgetProvider` synced with connected wallet balances (`getBalance` + CoinGecko `SOL` & `SKR` prices).
> 3. **Scan Before You Buy (`ScanTokenTab` + `solana:` URI Intent + Clipboard):** Accepts scanned QR payloads (`solana:<mint>`), deep links, or pasted token mints and runs a 5-point plain-English CoinGecko Onchain + Jupiter Tokens v2 security audit (`Mint/Freeze Lock`, `TVL`, `1h Buys/Sells`, `Top Holders %`) with a 1-tap `Sign Audit On-Chain` / `Swap on Jupiter` action.
> 4. **Native Seeker Connect & MWA Wallet Execution (`MainViewModel`):** Connects Seed Vault / Phantom / Solflare / FakeWallet via Mobile Wallet Adapter (`connect`, `signIn`, `signMessages`, and `signTransactions` building real Solana memo transactions via `https://solseek-backend.vercel.app/api/pulse?action=tx`).

---

## Security & Zero-Key Architecture (APK Extraction Safe)

Per hackathon security rules, **zero CoinGecko API keys ship inside the Android APK or Git repository**. All market spot (`SOL`, `SKR`, `USDC`, `BONK`, `JUP`, `WIF`, `JTO`), trending pool alerts, and token security scans route through our stateless edge-cached backend proxy ([`backend/api/pulse.js`](./backend/api/pulse.js), deployed live at https://solseek-backend.vercel.app/).

---

## How CoinGecko API Is Used

- **`GET /api/v3/simple/price`** — Live spot prices & 24h deltas for `solana`, `seeker` (`SKR`), `usd-coin`, `bonk`, `jupiter-exchange-solana`, `dogwifcoin`, and `jito-governance-token` powering the home-screen widget & wallet digest.
- **`GET /networks/solana/trending_pools`** — Feeds native push alerts with real 1h buy/sell orderflow, pool TVL, and rug-risk classification (`HEALTHY` vs `CAUTION`).
- **`GET /networks/solana/tokens/{mint}/info` & `/pools`** — Powers plain-English pre-swap mobile safety verdicts (`LOOKS SAFE`, `BE CAREFUL`, `HIGH RISK`) paired with Jupiter Tokens v2 authority audits.

## How Solana & Seeker Connect Are Used

- **Official Solana Mobile Template + Seeker Connect SDK (`com.solanamobile:seeker-connect` v0.2.0):** Native Android Kotlin MWA authorization, authorization caching, Sign-In With Solana (`signIn`), off-chain message signing (`signMessages`), and serialized transaction signing (`signTransactions`).
- **Solana Mainnet / Devnet RPC (`getBalance`, `getLatestBlockhash`):** Live wallet SOL valuation and unsigned `MemoProgram` wire transaction assembly.
- **Android Deep Links (`solana:` scheme):** Launches `SolSeek Pulse` directly from camera QR scans.

---

## Build & Verify Locally

```bash
# Run Kotlin unit tests & compile signed Release APK (requires JDK 17+ and Android SDK)
./gradlew testDebugUnitTest assembleRelease
```

## Attribution

Market & Onchain Data **Powered by [CoinGecko API](https://www.coingecko.com/en/api)**, paired with Solana Mobile Seeker Connect SDK and Jupiter Tokens v2.
