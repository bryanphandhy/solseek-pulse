/**
 * SolSeek Pulse Backend Proxy — Serverless API consumed by Native Android Kotlin App.
 * Keeps ALL optional CoinGecko API keys strictly server-side (ZERO keys bundled in the APK).
 */
const SOL_MINT = 'So11111111111111111111111111111111111111112';
const SKR_MINT = 'SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3';
const USDC_MINT = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const BONK_MINT = 'DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263';
const JUP_MINT = 'JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN';
const DEFAULT_COINS = 'solana,seeker,usd-coin,bonk,jupiter-exchange-solana,dogwifcoin,jito-governance-token,nvidia-xstock,tesla-xstock,ondo-us-dollar-yield';

const BASE58_MAP = Object.fromEntries(
  [...'123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz'].map((c, i) => [c, i])
);
const MEMO_PROGRAM_ID = 'MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr';

function decodeBase58(str) {
  if (!str) return new Uint8Array(0);
  const bytes = [];
  for (const ch of str) {
    const val = BASE58_MAP[ch];
    if (val === undefined) throw new Error('Invalid Base58 key');
    let carry = val;
    for (let j = 0; j < bytes.length; j++) {
      carry += bytes[j] * 58;
      bytes[j] = carry & 0xff;
      carry >>= 8;
    }
    while (carry > 0) {
      bytes.push(carry & 0xff);
      carry >>= 8;
    }
  }
  let zeros = 0;
  for (const ch of str) {
    if (ch === '1') zeros++;
    else break;
  }
  const out = new Uint8Array(zeros + bytes.length);
  for (let i = 0; i < bytes.length; i++) out[zeros + i] = bytes[bytes.length - 1 - i];
  return out;
}

function concatBytes(...arrays) {
  const out = new Uint8Array(arrays.reduce((s, a) => s + a.length, 0));
  let off = 0;
  for (const a of arrays) { out.set(a, off); off += a.length; }
  return out;
}

export function buildUnsignedMemoTxBase64(payerPubkey, recentBlockhash, memoText) {
  const payer = decodeBase58(payerPubkey);
  const memoProg = decodeBase58(MEMO_PROGRAM_ID);
  const bh = decodeBase58(recentBlockhash);
  if (payer.length !== 32 || bh.length !== 32) throw new Error('Invalid 32-byte key or blockhash');
  const memoBytes = new TextEncoder().encode(String(memoText || 'SolSeekPulse').slice(0, 140));
  const ix = concatBytes(
    Uint8Array.from([1]), // memo program index
    Uint8Array.from([1, 0]), // 1 signer account [0]
    Uint8Array.from([memoBytes.length & 0x7f]), // shortvec <=127 chars safe below 128
    memoBytes
  );
  const header = Uint8Array.from([1, 0, 1]); // 1 req sig, 0 ro signed, 1 ro unsigned
  const msg = concatBytes(header, Uint8Array.from([2]), payer, memoProg, bh, Uint8Array.from([1]), ix);
  return Buffer.from(concatBytes(Uint8Array.from([1]), new Uint8Array(64), msg)).toString('base64');
}

async function fetchCg(path) {
  const headers = { Accept: 'application/json', 'User-Agent': 'SolSeekPulse-Android/1.0' };
  const proKey = process.env.COINGECKO_PRO_API_KEY || '';
  const demoKey = process.env.COINGECKO_DEMO_API_KEY || '';
  let url = `https://api.coingecko.com/api/v3${path}`;
  if (proKey) {
    url = `https://pro-api.coingecko.com/api/v3${path}`;
    headers['x-cg-pro-api-key'] = proKey;
  } else if (demoKey) {
    headers['x-cg-demo-api-key'] = demoKey;
  }
  const r = await fetch(url, { headers, signal: AbortSignal.timeout(10000) });
  if (!r.ok) throw new Error(`CoinGecko HTTP ${r.status}`);
  return r.json();
}

export default async function handler(req, res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  if (req.method === 'OPTIONS') return res.status(204).end();

  const action = String(req.query.action || 'spot').toLowerCase();
  try {
    if (action === 'spot') {
      const data = await fetchCg(`/simple/price?ids=${encodeURIComponent(DEFAULT_COINS)}&vs_currencies=usd&include_24hr_change=true`);
      res.setHeader('Cache-Control', 'public, s-maxage=30, stale-while-revalidate=90');
      return res.status(200).json({ ok: true, source: 'coingecko', updatedAt: new Date().toISOString(), prices: data });
    }

    if (action === 'alerts') {
      const [trendRes, spotRes] = await Promise.all([
        fetch('https://api.geckoterminal.com/api/v2/networks/solana/trending_pools?page=1', {
          headers: { Accept: 'application/json', 'User-Agent': 'SolSeekPulse-Android/1.0' },
          signal: AbortSignal.timeout(10000),
        }),
        fetchCg(`/simple/price?ids=${encodeURIComponent(DEFAULT_COINS)}&vs_currencies=usd&include_24hr_change=true`).catch(() => ({})),
      ]);
      const trend = trendRes.ok ? await trendRes.json() : { data: [] };
      const items = (trend?.data || []).slice(0, 12).map((p) => {
        const a = p.attributes || {};
        const tvl = Number(a.reserve_in_usd || 0);
        const vol24 = Number(a.volume_usd?.h24 || 0);
        const chg24 = Number(a.price_change_percentage?.h24 || 0);
        const buys = Number(a.transactions?.h1?.buys || 0);
        const sells = Number(a.transactions?.h1?.sells || 0);
        const baseId = p.relationships?.base_token?.data?.id || '';
        const mint = baseId.startsWith('solana_') ? baseId.slice(7) : '';
        return {
          poolAddress: a.address || '',
          name: a.name || 'Solana Pool',
          mint,
          priceUsd: Number(a.base_token_price_usd || 0),
          tvlUsd: tvl,
          vol24hUsd: vol24,
          chg24hPct: chg24,
          buys1h: buys,
          sells1h: sells,
          riskLevel: tvl < 25000 || (buys + sells > 5 && sells / Math.max(1, buys + sells) > 0.72) ? 'CAUTION' : 'HEALTHY',
        };
      });
      res.setHeader('Cache-Control', 'public, s-maxage=30, stale-while-revalidate=90');
      return res.status(200).json({ ok: true, prices: spotRes, pools: items, updatedAt: new Date().toISOString() });
    }

    if (action === 'scan') {
      const mint = String(req.query.mint || BONK_MINT).trim();
      if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(mint)) {
        return res.status(400).json({ ok: false, error: 'Invalid Solana Base58 mint address' });
      }
      const headers = { Accept: 'application/json', 'User-Agent': 'SolSeekPulse-Android/1.0' };
      const [infoRes, poolsRes, jupRes] = await Promise.all([
        fetch(`https://api.geckoterminal.com/api/v2/networks/solana/tokens/${mint}/info`, { headers, signal: AbortSignal.timeout(10000) }),
        fetch(`https://api.geckoterminal.com/api/v2/networks/solana/tokens/${mint}/pools?page=1`, { headers, signal: AbortSignal.timeout(10000) }),
        fetch(`https://lite-api.jup.ag/tokens/v2/search?query=${mint}`, { headers, signal: AbortSignal.timeout(10000) }),
      ]);
      const info = infoRes.ok ? (await infoRes.json())?.data?.attributes || {} : {};
      const pools = poolsRes.ok ? (await poolsRes.json())?.data || [] : [];
      const jArr = jupRes.ok ? await jupRes.json() : [];
      const jt = Array.isArray(jArr) ? (jArr.find((x) => x.id === mint) || jArr[0] || {}) : {};
      const tvlUsd = pools.reduce((s, p) => s + Math.max(0, Number(p?.attributes?.reserve_in_usd || 0)), 0);
      const topPool = pools[0]?.attributes || {};
      const buys = Number(topPool?.transactions?.h1?.buys || 0);
      const sells = Number(topPool?.transactions?.h1?.sells || 0);
      const mintDisabled = mint === SOL_MINT || Boolean(jt?.audit?.mintAuthorityDisabled);
      const freezeDisabled = mint === SOL_MINT || Boolean(jt?.audit?.freezeAuthorityDisabled);
      const topHoldersPct = Number(jt?.audit?.topHoldersPercentage ?? 0);

      let score = 100;
      if (!mintDisabled && mint !== USDC_MINT) score -= 30;
      if (!freezeDisabled && mint !== USDC_MINT) score -= 15;
      if (tvlUsd < 25000) score -= 30;
      else if (tvlUsd < 100000) score -= 10;
      if (topHoldersPct > 50) score -= 20;
      if (buys + sells > 5 && sells / (buys + sells) > 0.7) score -= 15;
      score = Math.max(0, Math.min(100, score));
      const verdict = score >= 75 ? 'LOOKS SAFE' : score >= 45 ? 'BE CAREFUL' : 'HIGH RISK';

      res.setHeader('Cache-Control', 'public, s-maxage=30, stale-while-revalidate=60');
      return res.status(200).json({
        ok: true,
        mint,
        name: info.name || jt.name || 'Solana Token',
        symbol: info.symbol || jt.symbol || 'SPL',
        priceUsd: Number(topPool.base_token_price_usd || jt.usdPrice || 0),
        tvlUsd,
        poolCount: pools.length,
        mintAuthorityDisabled: mintDisabled,
        freezeAuthorityDisabled: freezeDisabled,
        topHoldersPct,
        buys1h: buys,
        sells1h: sells,
        score,
        verdict,
      });
    }

    if (action === 'wallet') {
      const pubkey = String(req.query.pubkey || '').trim();
      if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(pubkey)) {
        return res.status(400).json({ ok: false, error: 'Invalid Solana pubkey' });
      }
      const rpcUrl = req.query.cluster === 'devnet' ? 'https://api.devnet.solana.com' : 'https://api.mainnet-beta.solana.com';
      const [balRes, skrTokRes, cgSpot] = await Promise.all([
        fetch(rpcUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'getBalance', params: [pubkey] }),
          signal: AbortSignal.timeout(10000),
        }),
        fetch('https://api.mainnet-beta.solana.com', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            jsonrpc: '2.0',
            id: 2,
            method: 'getTokenAccountsByOwner',
            params: [pubkey, { mint: SKR_MINT }, { encoding: 'jsonParsed' }],
          }),
          signal: AbortSignal.timeout(8000),
        }).catch(() => null),
        fetchCg('/simple/price?ids=solana,seeker,bonk,jupiter-exchange-solana&vs_currencies=usd&include_24hr_change=true').catch(() => ({})),
      ]);
      const balJson = await balRes.json();
      const lamports = Number(balJson?.result?.value || 0);
      const sol = lamports / 1e9;
      let skrBalance = 0;
      if (skrTokRes && skrTokRes.ok) {
        const skrJson = await skrTokRes.json().catch(() => ({}));
        for (const acc of skrJson?.result?.value || []) {
          skrBalance += Number(acc?.account?.data?.parsed?.info?.tokenAmount?.uiAmount || 0);
        }
      }
      const solUsd = Number(cgSpot?.solana?.usd || 0);
      const skrUsd = Number(cgSpot?.seeker?.usd || 0);
      const skrSolRatio = solUsd > 0 && skrUsd > 0 ? Number((skrUsd / solUsd).toFixed(7)) : 0;
      return res.status(200).json({
        ok: true,
        pubkey,
        cluster: req.query.cluster === 'devnet' ? 'devnet' : 'mainnet',
        solBalance: sol,
        solPriceUsd: solUsd,
        skrBalance,
        skrPriceUsd: skrUsd,
        skrSolRatio,
        portfolioUsd: Number((sol * solUsd + skrBalance * skrUsd).toFixed(2)),
        prices: cgSpot,
      });
    }

    if (action === 'quote') {
      const inputMint = String(req.query.inputMint || SOL_MINT).trim();
      const outputMint = String(req.query.outputMint || SKR_MINT).trim();
      const amount = Math.max(1_000_000, Math.min(100_000_000_000, Number(req.query.amountLamports || 100_000_000)));
      const slippageBps = Math.max(10, Math.min(500, Number(req.query.slippageBps || 50)));
      if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(inputMint) || !/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(outputMint)) {
        return res.status(400).json({ ok: false, error: 'Invalid inputMint or outputMint' });
      }
      if (inputMint === outputMint) {
        return res.status(200).json({
          ok: true,
          inputMint,
          outputMint,
          inUiAmount: amount / 1e9,
          outUiAmount: amount / 1e9,
          outputSymbol: 'SOL',
          outputDecimals: 9,
          priceImpactPct: 0,
          slippageBps,
          routes: ['Direct (Native SOL)'],
          source: 'jupiter-v1',
        });
      }
      const headers = { Accept: 'application/json', 'User-Agent': 'SolSeekPulse-Android/1.2' };
      const [qRes, tokRes] = await Promise.all([
        fetch(
          `https://lite-api.jup.ag/swap/v1/quote?inputMint=${inputMint}&outputMint=${outputMint}&amount=${amount}&slippageBps=${slippageBps}`,
          { headers, signal: AbortSignal.timeout(10000) }
        ),
        fetch(`https://lite-api.jup.ag/tokens/v2/search?query=${outputMint}`, {
          headers,
          signal: AbortSignal.timeout(8000),
        }).catch(() => null),
      ]);
      if (!qRes.ok) throw new Error(`Jupiter quote HTTP ${qRes.status}`);
      const q = await qRes.json();
      let decimals = outputMint === BONK_MINT ? 5 : outputMint === SOL_MINT ? 9 : 6;
      let symbol = outputMint === SKR_MINT ? 'SKR' : outputMint === BONK_MINT ? 'BONK' : outputMint === JUP_MINT ? 'JUP' : outputMint === USDC_MINT ? 'USDC' : 'SPL';
      if (tokRes && tokRes.ok) {
        const arr = await tokRes.json().catch(() => []);
        const match = Array.isArray(arr) ? arr.find((t) => t.id === outputMint) || arr[0] : null;
        if (match) {
          if (typeof match.decimals === 'number') decimals = match.decimals;
          if (match.symbol) symbol = match.symbol;
        }
      }
      const outRaw = Number(q.outAmount || 0);
      const outUiAmount = outRaw / Math.pow(10, decimals);
      const routes = (q.routePlan || [])
        .map((r) => r?.swapInfo?.label)
        .filter(Boolean);
      res.setHeader('Cache-Control', 'public, s-maxage=10, stale-while-revalidate=20');
      return res.status(200).json({
        ok: true,
        inputMint,
        outputMint,
        inAmount: String(q.inAmount || amount),
        outAmount: String(q.outAmount || '0'),
        inUiAmount: amount / 1e9,
        outUiAmount,
        outputSymbol: symbol,
        outputDecimals: decimals,
        priceImpactPct: Number(q.priceImpactPct || 0) * 100,
        slippageBps,
        routes: routes.length ? [...new Set(routes)] : ['Jupiter Aggregator'],
        source: 'jupiter-v1',
        updatedAt: new Date().toISOString(),
      });
    }

    if (action === 'tx') {
      const payer = String(req.query.payer || '').trim();
      if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(payer)) {
        return res.status(400).json({ ok: false, error: 'Invalid payer pubkey' });
      }
      const rpcUrl = req.query.cluster === 'devnet' ? 'https://api.devnet.solana.com' : 'https://api.mainnet-beta.solana.com';
      const r = await fetch(rpcUrl, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'getLatestBlockhash', params: [{ commitment: 'confirmed' }] }),
        signal: AbortSignal.timeout(10000),
      });
      const j = await r.json();
      const bh = j?.result?.value?.blockhash;
      if (!bh) throw new Error('Could not fetch Solana blockhash');
      const note = String(req.query.note || 'SolSeekPulse|CoinGeckoAlertVerified').slice(0, 110);
      const txBase64 = buildUnsignedMemoTxBase64(payer, bh, note);
      return res.status(200).json({ ok: true, txBase64, blockhash: bh, note });
    }

    return res.status(400).json({ ok: false, error: `Unknown action: ${action}` });
  } catch (err) {
    return res.status(502).json({ ok: false, error: err?.message || 'Proxy error' });
  }
}
