#!/usr/bin/env node
/**
 * play-products — creates the game's in-app products + NightWatch in Google Play through the official Google Play
 * Developer API (androidpublisher v3, "monetization" resources). The Android twin of asc-products.mjs (owner 8 Dec:
 * "build it so people can buy it"). Same catalogue: tools/app-ci/store-catalogue.mjs (from the game's own economy.js).
 *
 * Shapes the app expects (tools/app-ci/native-iap.js + @capgo/native-purchases 8.9.13, Android):
 *   - one-time products: product id = the game's id (zz_world_4, zz_gold_1000 …), one "buy" purchase option, legacyCompatible
 *     (the plugin reads ProductDetails.getOneTimePurchaseOfferDetails()); consumables are consumed by the plugin, the rest
 *     auto-acknowledged.
 *   - NightWatch: TWO subscriptions, product ids zz_plus_monthly / zz_plus_yearly (getProducts asks for these ids and
 *     native-iap maps planIdentifier = product id), each with ONE auto-renewing base plan ("monthly" / "yearly") and a
 *     7-day free-trial offer "free-trial" for people new to that subscription.
 * Prices: the US price from the catalogue; every other country = Google's own conversion (pricing:convertRegionPrices).
 *
 * IDEMPOTENT: every product is read first; what exists is never changed (prices stay as set in Play Console), only what is
 * missing is created and activated. Run it again any time. Nothing is ever deleted.
 *
 *   PLAY_SA_JSON=<path to the service-account .json> node tools/app-ci/play-products.mjs [--dry-run] [--only id,id]
 * --dry-run with no key: prints every request body it would send (offline check). The key is read from the file and only
 * used to sign a short-lived token in memory: never printed, never copied.
 */
import { createSign } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { iapCatalogue, subCatalogue, BUNDLE_ID } from './store-catalogue.mjs';

const PKG = BUNDLE_ID;
const API = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PKG}`;
const args = process.argv.slice(2);
const DRY = args.includes('--dry-run');
const ONLY = (() => { const i = args.indexOf('--only'); return i >= 0 ? new Set(args[i + 1].split(',')) : null; })();
const LANG = 'en-US';
const PLAN = { plus_month: { id: 'monthly', period: 'P1M' }, plus_year: { id: 'yearly', period: 'P1Y' } };
const OFFER_ID = 'free-trial';

/* ------------------------------------------------------------------------------------------------ auth (service account) */
const b64u = b => Buffer.from(b).toString('base64').replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_');
let token = null;
async function auth() {
  if (token) return token;
  const sa = JSON.parse(readFileSync(process.env.PLAY_SA_JSON, 'utf8')), now = Math.floor(Date.now() / 1000);
  const head = b64u(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claim = b64u(JSON.stringify({ iss: sa.client_email, scope: 'https://www.googleapis.com/auth/androidpublisher', aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3000 }));
  const sig = b64u(createSign('RSA-SHA256').update(`${head}.${claim}`).sign(sa.private_key));
  const r = await fetch('https://oauth2.googleapis.com/token', { method: 'POST', headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: `${head}.${claim}.${sig}` }) });
  const j = await r.json(); if (!j.access_token) throw new Error(`Google sign-in failed (${r.status}): ${j.error || ''} ${j.error_description || ''}`);
  console.log(`signed in as the service account ${sa.client_email}`); return (token = j.access_token);
}
async function api(method, path, body) {
  if (DRY && method !== 'GET' && !(method === 'POST' && path.startsWith('/pricing'))) { console.log(`  DRY ${method} ${path}\n${JSON.stringify(body, null, 1).slice(0, 1500)}`); return { dry: true }; }
  if (DRY && !process.env.PLAY_SA_JSON) return method === 'GET' ? { notFound: true } : fakeConvert(body);
  const r = await fetch(API + path, { method, headers: { authorization: `Bearer ${await auth()}`, 'content-type': 'application/json' }, body: body ? JSON.stringify(body) : undefined });
  if (r.status === 404 && method === 'GET') return { notFound: true };
  const t = await r.text(); let j = {}; try { j = t ? JSON.parse(t) : {}; } catch (e) { j = { raw: t }; }
  if (!r.ok) throw new Error(`${method} ${path} → ${r.status}: ${(j.error && j.error.message) || t.slice(0, 400)}`);
  return j;
}
/* offline dry run: a stand-in conversion so the bodies can be printed without a key */
const fakeConvert = b => ({ regionVersion: { version: '2025/03' }, convertedRegionPrices: { US: { regionCode: 'US', price: b.price }, GB: { regionCode: 'GB', price: { currencyCode: 'GBP', units: b.price.units, nanos: b.price.nanos } } },
  convertedOtherRegionsPrice: { usdPrice: b.price, eurPrice: { currencyCode: 'EUR', units: b.price.units, nanos: b.price.nanos } } });

/* ------------------------------------------------------------------------------------------------ prices */
const money = usd => { const [u, c = '0'] = String(usd).split('.'); return { currencyCode: 'USD', units: String(+u), nanos: +(c + '00').slice(0, 2) * 1e7 }; };
const priced = new Map();
async function convert(usd) {
  if (priced.has(usd)) return priced.get(usd);
  const r = await api('POST', '/pricing:convertRegionPrices', { price: money(usd) });
  const regions = Object.values(r.convertedRegionPrices || {}).map(x => ({ regionCode: x.regionCode, price: x.price }));
  if (!regions.length) throw new Error(`Google returned no country prices for $${usd}`);
  const out = { version: r.regionVersion && r.regionVersion.version, regions, other: r.convertedOtherRegionsPrice };
  priced.set(usd, out); return out;
}
const q = v => `regionsVersion.version=${encodeURIComponent(v)}`;
const clip = (s, n) => (s.length <= n ? s : s.slice(0, n - 1) + '…');

/* ------------------------------------------------------------------------------------------------ one-time products */
async function oneTime(p) {
  const have = await api('GET', `/onetimeproducts/${p.productId}`);
  const opt = 'buy', on = () => api('POST', `/oneTimeProducts/${p.productId}/purchaseOptions:batchUpdateStates`, { requests: [{ activatePurchaseOptionRequest: { packageName: PKG, productId: p.productId, purchaseOptionId: opt } }] });   // Google spells this path with a capital T (24 Dec: 404 otherwise)
  if (!have.notFound) {
    const o = (have.purchaseOptions || []).find(x => x.purchaseOptionId === opt);
    if (o && o.state === 'DRAFT') { await on(); console.log(`= ${p.productId} exists, now active`); return 'activated'; }
    console.log(`= ${p.productId} exists (${o ? o.state : 'no buy option'}, left as it is)`); return 'kept';
  }
  const c = await convert(p.price);
  const body = {
    packageName: PKG, productId: p.productId,
    listings: [{ languageCode: LANG, title: clip(p.name, 55), description: clip(p.desc, 200) }],
    purchaseOptions: [{
      purchaseOptionId: opt, buyOption: { legacyCompatible: true, multiQuantityEnabled: false },
      regionalPricingAndAvailabilityConfigs: c.regions.map(r => ({ regionCode: r.regionCode, price: r.price, availability: 'AVAILABLE' })),
      newRegionsConfig: c.other ? { usdPrice: c.other.usdPrice, eurPrice: c.other.eurPrice, availability: 'AVAILABLE' } : undefined,
    }],
  };
  await api('PATCH', `/onetimeproducts/${p.productId}?allowMissing=true&updateMask=listings,purchaseOptions&${q(c.version)}`, body);
  await on();
  console.log(`+ ${p.productId} created + active ($${p.price}, ${c.regions.length} countries)`); return 'created';
}

/* ------------------------------------------------------------------------------------------------ NightWatch */
async function sub(s) {
  const plan = PLAN[s.key]; if (!plan) throw new Error(`no base plan for ${s.key}`);
  let have = await api('GET', `/subscriptions/${s.productId}`);
  const c = await convert(s.price);
  if (have.notFound) {
    const body = {
      packageName: PKG, productId: s.productId,
      listings: [{ languageCode: LANG, title: clip(s.name, 55), description: clip('No break ads, double gold every night and 10 gems a day. The yearly plan also opens every paid world while it is active.', 200),
        benefits: ['No break ads', 'Double gold every night', '10 gems every day', 'Yearly: every paid world'] }],
      basePlans: [{
        basePlanId: plan.id,
        autoRenewingBasePlanType: { billingPeriodDuration: plan.period, legacyCompatible: true, resubscribeState: 'RESUBSCRIBE_STATE_ACTIVE', prorationMode: 'SUBSCRIPTION_PRORATION_MODE_CHARGE_ON_NEXT_BILLING_DATE' },
        regionalConfigs: c.regions.map(r => ({ regionCode: r.regionCode, newSubscriberAvailability: true, price: r.price })),
        otherRegionsConfig: c.other ? { usdPrice: c.other.usdPrice, eurPrice: c.other.eurPrice, newSubscriberAvailability: true } : undefined,
      }],
    };
    have = await api('POST', `/subscriptions?productId=${s.productId}&${q(c.version)}`, body);
    console.log(`+ ${s.productId} created (base plan ${plan.id}, $${s.price}, ${c.regions.length} countries)`);
  } else console.log(`= ${s.productId} exists`);
  const bp = (have.basePlans || []).find(b => b.basePlanId === plan.id);
  if (!bp || bp.state !== 'ACTIVE') { await api('POST', `/subscriptions/${s.productId}/basePlans/${plan.id}:activate`, {}); console.log(`  base plan ${plan.id} active`); }
  const off = await api('GET', `/subscriptions/${s.productId}/basePlans/${plan.id}/offers/${OFFER_ID}`);
  let offState = off.state;
  if (off.notFound) {
    const regions = (bp && bp.regionalConfigs ? bp.regionalConfigs.map(r => r.regionCode) : c.regions.map(r => r.regionCode));
    await api('POST', `/subscriptions/${s.productId}/basePlans/${plan.id}/offers?offerId=${OFFER_ID}&${q(c.version)}`, {
      packageName: PKG, productId: s.productId, basePlanId: plan.id, offerId: OFFER_ID,
      phases: [{ recurrenceCount: 1, duration: 'P1W', regionalConfigs: regions.map(regionCode => ({ regionCode, free: {} })), otherRegionsConfig: { free: {} } }],
      targeting: { acquisitionRule: { scope: { thisSubscription: {} } } },
      regionalConfigs: regions.map(regionCode => ({ regionCode, newSubscriberAvailability: true })),
      otherRegionsConfig: { otherRegionsNewSubscriberAvailability: true },
    });
    console.log(`  7-day free trial offer created`); offState = 'DRAFT';
  }
  if (offState !== 'ACTIVE') { await api('POST', `/subscriptions/${s.productId}/basePlans/${plan.id}/offers/${OFFER_ID}:activate`, {}); console.log(`  free trial active`); }
}

/* ------------------------------------------------------------------------------------------------ run */
const want = p => !ONLY || ONLY.has(p.productId);
const iaps = iapCatalogue().filter(want), subs = subCatalogue().filter(want);
console.log(`Google Play products for ${PKG}: ${iaps.length} one-time + ${subs.length} subscriptions${DRY ? ' (DRY RUN — nothing is written)' : ''}`);
let bad = 0;
for (const p of iaps) { try { await oneTime(p); } catch (e) { bad++; console.log(`! ${p.productId}: ${e.message}`); } }
for (const s of subs) { try { await sub(s); } catch (e) { bad++; console.log(`! ${s.productId}: ${e.message}`); } }
console.log(bad ? `${bad} product(s) failed — see the lines with "!"` : 'done: every product is in Google Play and active');
process.exitCode = bad ? 1 : 0;   // not process.exit(): on a Mac that cuts off text still being printed
