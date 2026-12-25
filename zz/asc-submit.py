#!/usr/bin/env python3
"""Submit version 1.0 for App Review WITH every in-app purchase + the Guardians Plus subscriptions attached
(owner 1 Dec: "you do it" — the app went in without them; App Store Connect shows them "Prepare for Submission").

App Store Connect API 4.6 (versioned purchases): a purchase goes to review as an item of a review submission
(inAppPurchaseVersion / subscriptionVersion / subscriptionGroupVersion), next to the appStoreVersion.

Steps (reads first, prints every write):
  1. version 1.0 (iOS) + its build: stops unless the build is EXPECT_BUILD (default 115)
  2. every purchase / subscription / the group: its newest version (created when it has none)
  3. a submission already WAITING_FOR_REVIEW that lacks them is CANCELLED (nothing else is lost: texts, build,
     screenshots stay); IN_REVIEW = stop (never pulls an app Apple is looking at)
  4. the draft submission (READY_FOR_REVIEW, created if none) gets the version + every purchase version, then SUBMITTED
  --dry-run: reads + prints the plan, writes nothing.
Runs in the Codemagic workflow "Submit for review (with purchases)" (key = integration "appstore", never printed).
"""
import argparse
import importlib.util
import os
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location('asc_listing', os.path.join(HERE, 'asc-listing.py'))
L = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(L)
Api, ApiError, Fail, rel = L.Api, L.ApiError, L.Fail, L.rel

APP = L.APP_APPLE_ID
EXPECT_BUILD = os.environ.get('EXPECT_BUILD', '115')
VERSION = os.environ.get('APP_VERSION', '1.0')
OPEN_V = ('PREPARE_FOR_SUBMISSION', 'READY_FOR_REVIEW', 'DEVELOPER_REJECTED', 'REJECTED')
SENT_V = ('WAITING_FOR_REVIEW', 'IN_REVIEW', 'ACCEPTED', 'APPROVED')


WHATS_NEW = os.environ.get('WHATS_NEW', 'Smoother home screen and menus, plus bug fixes and small improvements.')


def ensure_version(api, log=print):
    """an update (1.0.1 …): create the App Store version when it does not exist yet, with its What's New text (required
    for every version after the first). Apple copies the description, keywords and screenshots from the live version."""
    r = api.write('POST', '/v1/appStoreVersions', {'data': {'type': 'appStoreVersions',
                  'attributes': {'platform': 'IOS', 'versionString': VERSION},
                  'relationships': {'app': {'data': {'type': 'apps', 'id': APP}}}}}, f'create App Store version {VERSION}')
    if not r:   # dry run
        return {'id': '(new)', 'attributes': {'versionString': VERSION, 'appStoreState': 'PREPARE_FOR_SUBMISSION'}}
    ver = r['data']
    set_whats_new(api, ver['id'], log)
    return ver


def set_whats_new(api, vid, log=print):
    if vid == '(new)':
        return
    locs, _ = api.get_all(f'/v1/appStoreVersions/{vid}/appStoreVersionLocalizations')
    for l in locs:
        if not (l['attributes'].get('whatsNew') or '').strip():
            api.write('PATCH', f'/v1/appStoreVersionLocalizations/{l["id"]}', {'data': {'type': 'appStoreVersionLocalizations',
                      'id': l['id'], 'attributes': {'whatsNew': WHATS_NEW}}}, f'What\'s New ({l["attributes"].get("locale")})')


def newest_version(api, path, kind, rel_name, parent_type, pid, label):
    """the purchase's newest version: (id, state). Creates one when it has none."""
    vs, _ = api.get_all(path)
    if vs:
        v = max(vs, key=lambda x: x['attributes'].get('version') or 0)
        return v['id'], v['attributes'].get('state')
    r = api.write('POST', '/v1/' + kind, {'data': {'type': kind, 'relationships': {
        rel_name: {'data': {'type': parent_type, 'id': pid}}}}}, f'create a review version for {label}')
    return (r['data']['id'], r['data']['attributes'].get('state')) if r else ('(new)', 'PREPARE_FOR_SUBMISSION')


def diagnose_sub(api, sid):
    """what a subscription still lacks (Apple only says MISSING_METADATA)"""
    out = []
    def cnt(path, params=None):
        try:
            d, _ = api.get_all(path, params or {'limit': 200}); return d
        except ApiError as e:
            out.append(f'{path.rsplit("/", 1)[-1]}: error {e.status}'); return None
    a = (api.get(f'/v1/subscriptions/{sid}') or {}).get('data', {}).get('attributes', {})
    out.append('name=' + repr(a.get('name')) + ' period=' + str(a.get('subscriptionPeriod')) + ' level=' + str(a.get('groupLevel'))
               + ' familySharable=' + str(a.get('familySharable')) + ' reviewNote=' + ('yes' if a.get('reviewNote') else 'NO'))
    locs = cnt(f'/v1/subscriptions/{sid}/subscriptionLocalizations')
    if locs is not None:
        out.append('localizations=' + ','.join(f"{l['attributes'].get('locale')}:{l['attributes'].get('state')}" for l in locs) or 'NONE')
    shot = api.get(f'/v1/subscriptions/{sid}/appStoreReviewScreenshot', missing_ok=True)
    sd = (shot or {}).get('data')
    out.append('reviewShot=' + ((sd['attributes'].get('assetDeliveryState') or {}).get('state', '?') if sd else 'NONE'))
    av = api.get(f'/v1/subscriptions/{sid}/subscriptionAvailability', missing_ok=True)
    if av and av.get('data'):
        t = cnt(f'/v1/subscriptionAvailabilities/{av["data"]["id"]}/availableTerritories')
        out.append('territories=' + (str(len(t)) if t is not None else '?'))
    else:
        out.append('availability=NONE')
    pr = cnt(f'/v1/subscriptions/{sid}/prices', {'limit': 200})
    out.append('prices=' + (str(len(pr)) if pr is not None else '?') + ('+' if pr and len(pr) >= 200 else ''))
    io = cnt(f'/v1/subscriptions/{sid}/introductoryOffers', {'limit': 200})
    out.append('introOffers=' + (str(len(io)) if io is not None else '?'))
    return ' · '.join(out)


def run(api, log=print):
    vers, _ = api.get_all(f'/v1/apps/{APP}/appStoreVersions', {'filter[platform]': 'IOS', 'limit': 50})
    ver = next((v for v in vers if v['attributes'].get('versionString') == VERSION), None)
    if not ver:
        ver = ensure_version(api, log)
    vstate = ver['attributes'].get('appStoreState') or ver['attributes'].get('appVersionState')
    if VERSION != '1.0' and vstate in OPEN_V:
        set_whats_new(api, ver['id'], log)
    b = api.get(f'/v1/appStoreVersions/{ver["id"]}/build', missing_ok=True)
    bnum = (b or {}).get('data') and b['data']['attributes'].get('version')
    log(f'version {VERSION}: {vstate} · build {bnum}')
    if str(bnum) != EXPECT_BUILD:
        # a new upload (e.g. after an Invalid Binary): attach build EXPECT_BUILD once Apple has processed it
        bl, _ = api.get_all('/v1/builds', {'filter[app]': APP, 'filter[version]': EXPECT_BUILD, 'limit': 5})
        nb = next((x for x in bl if x['attributes'].get('processingState') == 'VALID'), None)
        if not nb:
            st = ', '.join(x['attributes'].get('processingState', '?') for x in bl) or 'not uploaded'
            rec, _ = api.get('/v1/builds', {'filter[app]': APP, 'sort': '-uploadedDate', 'limit': 6}), None
            for x in (rec or {}).get('data', []):
                a = x['attributes']; log(f"  recent build {a.get('version')} {a.get('processingState')} {a.get('uploadedDate')}")
            raise Fail(f'build {EXPECT_BUILD} is not ready in App Store Connect ({st}); run again once Apple has processed it')
        if nb['attributes'].get('usesNonExemptEncryption') is None:
            api.write('PATCH', f'/v1/builds/{nb["id"]}', {'data': {'type': 'builds', 'id': nb['id'],
                      'attributes': {'usesNonExemptEncryption': False}}}, f'build {EXPECT_BUILD}: export compliance = no non-exempt encryption')
        api.write('PATCH', f'/v1/appStoreVersions/{ver["id"]}/relationships/build', {'data': {'type': 'builds', 'id': nb['id']}},
                  f'attach build {EXPECT_BUILD} to version {VERSION} (was {bnum})')
        bnum = EXPECT_BUILD

    items, missing = [], []   # (relationship, type, id, label, state)
    iaps, _ = api.get_all(f'/v1/apps/{APP}/inAppPurchasesV2', {'limit': 200})
    for p in iaps:
        a = p['attributes']
        if a.get('state') == 'MISSING_METADATA':
            raise Fail(f'{a.get("productId")} is MISSING METADATA in App Store Connect: run "Create store products" first')
        vid, st = newest_version(api, f'/v2/inAppPurchases/{p["id"]}/versions', 'inAppPurchaseVersions', 'inAppPurchase',
                                 'inAppPurchases', p['id'], a.get('productId'))
        items.append(('inAppPurchaseVersion', 'inAppPurchaseVersions', vid, a.get('productId'), st))
    groups, _ = api.get_all(f'/v1/apps/{APP}/subscriptionGroups', {'limit': 50})
    for g in groups:
        gname = g['attributes'].get('referenceName')
        vid, st = newest_version(api, f'/v1/subscriptionGroups/{g["id"]}/versions', 'subscriptionGroupVersions',
                                 'subscriptionGroup', 'subscriptionGroups', g['id'], 'group ' + str(gname))
        items.append(('subscriptionGroupVersion', 'subscriptionGroupVersions', vid, 'group ' + str(gname), st))
        subs, _ = api.get_all(f'/v1/subscriptionGroups/{g["id"]}/subscriptions', {'limit': 50})
        for sub in subs:
            a = sub['attributes']
            if a.get('state') == 'MISSING_METADATA':
                why = diagnose_sub(api, sub['id'])
                log(f'  {a.get("productId")}: MISSING_METADATA — ' + why)
                if any(x in why for x in ('NONE', '=0 ', 'territories=0', 'prices=0', 'error')):   # a real gap, not Apple's stale label
                    missing.append(f'{a.get("productId")} ({why})')
            vid, st = newest_version(api, f'/v1/subscriptions/{sub["id"]}/versions', 'subscriptionVersions', 'subscription',
                                     'subscriptions', sub['id'], a.get('productId'))
            items.append(('subscriptionVersion', 'subscriptionVersions', vid, a.get('productId'), st))
    log(f'purchases: {sum(1 for i in items if i[0] == "inAppPurchaseVersion")} in-app purchases, '
        f'{sum(1 for i in items if i[0] == "subscriptionVersion")} subscriptions, {len(groups)} group(s)')
    for i in items:
        log(f'  {i[3]}: {i[4]}')
    if missing and not api.dry:
        raise Fail('incomplete in App Store Connect: ' + '; '.join(missing))
    todo = [i for i in items if i[4] in OPEN_V]
    if not todo and vstate not in OPEN_V:
        log(f'version {VERSION} is {vstate} and every purchase is already with App Review. Nothing to do.')
        return 0
    if not todo:
        log('every purchase is already approved / with App Review: submitting the app version on its own')

    subs_, _ = api.get_all('/v1/reviewSubmissions', {'filter[app]': APP, 'filter[platform]': 'IOS', 'limit': 50})
    live = [s for s in subs_ if s['attributes'].get('state') in ('WAITING_FOR_REVIEW', 'UNRESOLVED_ISSUES', 'IN_REVIEW', 'CANCELING')]
    for s in live:
        st = s['attributes']['state']
        log(f'submission {s["id"]}: {st}')
        if st == 'IN_REVIEW':
            raise Fail('Apple is reviewing the app right now: not pulling it. Purchases go with the next version '
                       '(or reply to App Review). Nothing changed.')
        if st in ('WAITING_FOR_REVIEW', 'UNRESOLVED_ISSUES'):
            api.write('PATCH', f'/v1/reviewSubmissions/{s["id"]}', {'data': {'type': 'reviewSubmissions', 'id': s['id'],
                      'attributes': {'canceled': True}}}, f'cancel submission {s["id"]} ({st}) so the purchases can join it')
    if not api.dry:
        for _ in range(60):   # cancelling takes a little while
            cur = []   # a cancelled submission can be deleted outright by Apple (404) = gone = done
            for s in live:
                r = api.get(f'/v1/reviewSubmissions/{s["id"]}', missing_ok=True)
                cur.append(r['data']['attributes']['state'] if r else 'GONE')
            if not any(c in ('CANCELING', 'WAITING_FOR_REVIEW') for c in cur):
                break
            time.sleep(10)
        else:
            raise Fail('the old submission is still cancelling after 10 minutes: run this job again in a few minutes')

    subs_, _ = api.get_all('/v1/reviewSubmissions', {'filter[app]': APP, 'filter[platform]': 'IOS',
                                                      'filter[state]': 'READY_FOR_REVIEW', 'limit': 10})
    if subs_:
        sid = subs_[0]['id']
        log(f'draft submission {sid} (reused)')
    else:
        r = api.write('POST', '/v1/reviewSubmissions', {'data': {'type': 'reviewSubmissions', 'attributes': {'platform': 'IOS'},
                      'relationships': {'app': {'data': {'type': 'apps', 'id': APP}}}}}, 'create a new review submission')
        sid = r['data']['id'] if r else '(new)'
    have = set()
    if sid != '(new)':
        cur, _ = api.get_all(f'/v1/reviewSubmissions/{sid}/items', {'limit': 200})
        for it in cur:
            for k in ('appStoreVersion', 'inAppPurchaseVersion', 'subscriptionVersion', 'subscriptionGroupVersion'):
                if rel(it, k):
                    have.add(rel(it, k))
    adds = [('appStoreVersion', 'appStoreVersions', ver['id'], f'version {VERSION} (build {bnum})', vstate)] + todo
    for relname, typ, iid, label, _st in adds:
        if iid in have:
            log(f'  already in: {label}')
            continue
        try:
            api.write('POST', '/v1/reviewSubmissionItems', {'data': {'type': 'reviewSubmissionItems', 'relationships': {
                'reviewSubmission': {'data': {'type': 'reviewSubmissions', 'id': sid}},
                relname: {'data': {'type': typ, 'id': iid}}}}}, f'add {label}')
        except ApiError as e:
            if e.status == 409 and 'already' in str(e).lower():
                log(f'  already in: {label}')
                continue
            raise
    api.write('PATCH', f'/v1/reviewSubmissions/{sid}', {'data': {'type': 'reviewSubmissions', 'id': sid,
              'attributes': {'submitted': True}}}, f'SUBMIT for review: version {VERSION} + {len(todo)} purchases')
    if not api.dry:
        st = api.get(f'/v1/reviewSubmissions/{sid}')['data']['attributes']['state']
        log(f'\nDONE: submission {sid} is {st}')
    return 0


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('--dry-run', action='store_true')
    a = ap.parse_args(argv)
    env = os.environ
    try:
        miss = [k for k in ('APP_STORE_CONNECT_ISSUER_ID', 'APP_STORE_CONNECT_KEY_IDENTIFIER', 'APP_STORE_CONNECT_PRIVATE_KEY') if not env.get(k)]
        if miss:
            raise Fail('missing ' + ', '.join(miss) + ': run in the Codemagic workflow "Submit for review (with purchases)"')
        tok = lambda: L.make_token(env['APP_STORE_CONNECT_ISSUER_ID'], env['APP_STORE_CONNECT_KEY_IDENTIFIER'],
                                   env['APP_STORE_CONNECT_PRIVATE_KEY'])
        return run(Api(tok, dry=a.dry_run))
    except Fail as e:
        print(f'\nSTOPPED: {e}', file=sys.stderr)
        return 2
    except ApiError as e:
        print(f'\nSTOPPED: App Store Connect said no.\n  {e}', file=sys.stderr)
        return 3


if __name__ == '__main__':
    sys.exit(main())
