/* EVERYTHING SOLD FOR MONEY, one table: the shop, the store set-up tools (App Store + Google Play) and the tests all read this, so an id or price can't drift.
   Owner 23 Dec: "I want cash for everything that can be extended … while there should be some options for coins and gems available too."
   Rules kept: every free night is winnable without paying; nothing random for money; no cheap "remove ads forever" (owner 9 Dec: it undercuts the plan).
   kind: once = yours for good (Restore brings it back) · use = used up · sub = plan. name <= 30 and desc <= 45 characters (Apple's limits). */
import { WORLDS_OUT } from './release.js';
export const PAID_WORLDS = [{ w: 4, name: 'Bedlam Boulevard' }, { w: 5, name: 'Last Yawn' }, { w: 6, name: 'Costa del Snore' }, { w: 7, name: 'Castle Catnap' }, { w: 8, name: 'Snooze Control' }, { w: 9, name: 'Big Top Kip' }, { w: 10, name: 'The Land of Nod' }].filter((x) => x.w <= WORLDS_OUT);   // only finished worlds are ever for sale
const n0 = (v) => v.toLocaleString('en-US');
export const PRODUCTS = [
  { id: 'zz_plus_monthly', kind: 'sub', period: 'P1M', usd: 4.99, name: 'NightWatch Monthly', desc: 'No break ads, double gold, 10 gems a day' },
  { id: 'zz_plus_yearly', kind: 'sub', period: 'P1Y', usd: 34.99, name: 'NightWatch Yearly', desc: 'All that, plus every paid world while active' },
  { id: 'zz_starter', kind: 'once', usd: 1.99, tab: 'packs', icon: 'box', name: 'Starter Box', desc: '1,500 gold, 20 gems, helpers and powers', give: { coins: 1500, diamonds: 20, powers: { quake: 1, dummyparade: 1, lullaby: 1 }, helpers: { watchman: 3, medic: 3 } } },
  ...PAID_WORLDS.map((x) => ({ id: `zz_world_${x.w}`, kind: 'once', usd: 4.99, tab: 'worlds', world: x.w, name: `World ${x.w}: ${x.name}`, desc: '20 nights, 20 zombies, its own guns' })),
  { id: `zz_all_worlds_${PAID_WORLDS.length}`, kind: 'once', usd: Math.round((PAID_WORLDS.length * 4.99 * (PAID_WORLDS.length > 4 ? 0.6 : 0.8)) + 0.5) - 0.01, tab: 'worlds', worlds: PAID_WORLDS.map((x) => x.w), name: 'All Worlds', desc: `All ${PAID_WORLDS.length} paid worlds out today, for good` },
  { id: 'zz_hero_duvet', kind: 'once', usd: 3.99, tab: 'heroes', hero: 'duvet', name: 'The Duvet', desc: 'Superhero suit. Tucks zombies into bed' },
  { id: 'zz_hero_kettle', kind: 'once', usd: 3.99, tab: 'heroes', hero: 'kettle', name: 'Captain Kettle', desc: 'Superhero suit. Boils over. Often' },
  { id: 'zz_hero_nan', kind: 'once', usd: 3.99, tab: 'heroes', hero: 'nan', name: 'Super Nan', desc: 'Superhero suit. Has a handbag. Uses it' },
  { id: 'zz_hero_disco', kind: 'once', usd: 3.99, tab: 'heroes', hero: 'disco', name: 'Doctor Disco', desc: 'Superhero suit. Everybody must dance' },
  { id: 'zz_heroes_all', kind: 'once', usd: 9.99, tab: 'heroes', heroes: ['duvet', 'kettle', 'nan', 'disco'], name: 'All Four Heroes', desc: 'The whole gang. Somebody stop them' },
  ...[[20, 0.99], [110, 4.99], [240, 9.99], [520, 19.99], [1400, 49.99]].map(([g, usd]) => ({ id: `zz_gems_${g}`, kind: 'use', usd, tab: 'gems', give: { diamonds: g }, name: `${n0(g)} Gems`, desc: `${n0(g)} gems for looks and powers` })),
  ...[[1000, 0.99], [5500, 4.99], [12000, 9.99], [26000, 19.99], [70000, 49.99]].map(([c, usd]) => ({ id: `zz_gold_${c}`, kind: 'use', usd, tab: 'gold', give: { coins: c }, name: `${n0(c)} Gold`, desc: `${n0(c)} gold for helpers and powers` })),
  { id: 'zz_pack_powers', kind: 'use', usd: 1.99, tab: 'packs', icon: 'quake', name: 'Panic Pack', desc: 'Two each of six powers', give: { powers: { dummyparade: 2, quake: 2, reboot: 2, blackout: 2, lullaby: 2, timewarp: 2 } } },
  { id: 'zz_pack_helpers', kind: 'use', usd: 1.99, tab: 'packs', icon: 'dog', name: 'Hired Help', desc: 'All four helpers for 10 nights', give: { helpers: { watchman: 10, drone: 10, medic: 10, dog: 10 } } },
];
export const byId = (id) => PRODUCTS.find((p) => p.id === id) || null;
export const usdOf = (p) => `$${p.usd.toFixed(2)}`;
