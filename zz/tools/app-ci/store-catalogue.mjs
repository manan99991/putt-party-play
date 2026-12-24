/* The store set-up tools read the game's own product table (pilot/src/data/products.js), so what Apple and Google sell is exactly what the shop shows.
   Used by asc-products.mjs (App Store Connect) and play-products.mjs (Google Play), both from the golf game. */
import { PRODUCTS } from '../../pilot/src/data/products.js';
export const BUNDLE_ID = 'com.zzzwarm.game', APP_APPLE_ID = process.env.ASC_APP_ID || '6846499686';   // Apple's number for the app record, once it exists
export const EXCLUDED_TERRITORIES = ['CHN'];   // games need a local licence there
export const LIMITS = { ref: 64, name: 30, desc: 45 };
const TAB = { worlds: 'Worlds', heroes: 'Heroes', gems: 'Gems', gold: 'Gold', packs: 'Best' };
export function iapCatalogue() { return PRODUCTS.filter((p) => p.kind !== 'sub').map((p) => ({ key: p.id, productId: p.id, kind: p.kind === 'use' ? 'CONSUMABLE' : 'NON_CONSUMABLE', price: p.usd.toFixed(2), ref: p.name, name: p.name, desc: p.desc, shot: p.tab, note: `Where: bottom bar Shop -> ${TAB[p.tab]} tab -> "${p.name}".${p.kind === 'use' ? ' Consumable.' : ' Kept for good; Restore purchases is at the bottom of the shop.'}` })); }
export const PLUS_GROUP = { ref: 'NightWatch', name: 'NightWatch' };
export function subCatalogue() { return PRODUCTS.filter((p) => p.kind === 'sub').map((p) => ({ key: p.period === 'P1Y' ? 'plus_year' : 'plus_month', productId: p.id, period: p.period === 'P1Y' ? 'ONE_YEAR' : 'ONE_MONTH', price: p.usd.toFixed(2), ref: p.name, name: p.name, desc: p.desc, trial: 'ONE_WEEK', shot: 'best', note: 'Where: bottom bar Shop -> Best tab -> NightWatch. The buy page shows price, period, trial, renewal, how to cancel, Restore, Terms and Privacy.' })); }
