/* How many worlds are finished and out. A world is only shown, played or sold once every one of its twenty zombies has its own 3D body and its nights
   are proven winnable. Testing: add ?worlds=10 to the address. */
const q = typeof window !== 'undefined' && window.ZZ_PREVIEW ? +window.ZZ_PREVIEW : typeof location !== 'undefined' ? +(new URLSearchParams(location.search).get('worlds') || 0) : +(globalThis.process && process.env.ZZ_WORLDS || 0);
export const WORLDS_OUT = q >= 5 && q <= 10 ? q : 10;
/* the owner's web link keeps every world and night open to try without paying or winning first (window.ZZ_PREVIEW, put in by tools/pack-pilot-artifact.mjs only, never in an app) */
/* owner 24 Dec: "all the worlds and round needs to be open for test": his TestFlight / Google testing build too. window.ZZ_APP.open is put in by make-www only with
   ZZ_OPEN=1 (tools/mac/store-pack.sh), and make-www refuses to build a store release with it. */
const TESTER = typeof window !== 'undefined' && !!(window.ZZ_APP && window.ZZ_APP.open === true && window.ZZ_APP.release === false);
export const EARLY_FROM = typeof window !== 'undefined' && (window.ZZ_PREVIEW || TESTER) ? 1 : 99;
/* owner 23 Dec: "Everything should be unlocked on the artifacts ... I should be able to freely navigate through all the options": every world, night, gun, power, helper, hat, paint and suit is open on his link and in his test build. Never in a store release. */
export const OPEN_ALL = typeof window !== 'undefined' && (!!window.ZZ_PREVIEW || TESTER);
export const WORLDS_MADE = 10;
