#!/usr/bin/env python3
"""App Store signing for the Mac mini without fastlane (25 Dec). Uses the shared Apple Distribution certificate from the
P12 (never creates or revokes a certificate). For each bundle id it makes an App Store profile with that certificate and
writes <out>/<bid>.mobileprovision; prints JSON {bid: profile name}. Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8_B64.
usage: store-sign.py <cert.pem> <out dir> <bid>..."""
import sys, os, json, base64, subprocess, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import devcert

def der_of(pem):
    return subprocess.run(["openssl", "x509", "-in", pem, "-outform", "DER"], capture_output=True, check=True).stdout

def main(pem, out, bids):
    os.makedirs(out, exist_ok=True)
    mine = der_of(pem)
    certs = devcert.find("/v1/certificates?limit=200", out)
    cid = next((c["id"] for c in certs if c["attributes"].get("certificateContent") and base64.b64decode(c["attributes"]["certificateContent"]) == mine), None)
    if not cid: print("SIGN| the P12's certificate isn't in the account", file=sys.stderr); sys.exit(1)
    names = {}
    for bid in bids:
        b = [x for x in devcert.find(f"/v1/bundleIds?filter[identifier]={bid}", out) if x["attributes"]["identifier"] == bid]
        if not b: print(f"SIGN| no App ID {bid}", file=sys.stderr); sys.exit(1)
        name = f"Tenzy AppStore {bid} {int(time.time())}"
        st, d = devcert.call("POST", "/v1/profiles", {"data": {"type": "profiles", "attributes": {"name": name, "profileType": "IOS_APP_STORE"},
            "relationships": {"bundleId": {"data": {"type": "bundleIds", "id": b[0]["id"]}}, "certificates": {"data": [{"type": "certificates", "id": cid}]}}}}, out)
        if st >= 300: print(f"SIGN| profile for {bid} refused {st}: {[(e.get('title'), (e.get('detail') or '')[:160]) for e in d.get('errors', [])]}", file=sys.stderr); sys.exit(1)
        with open(os.path.join(out, bid + ".mobileprovision"), "wb") as f: f.write(base64.b64decode(d["data"]["attributes"]["profileContent"]))
        names[bid] = name
    print(json.dumps(names))

if __name__ == "__main__": main(sys.argv[1], sys.argv[2], sys.argv[3:])
