#!/usr/bin/env python3
"""A temporary Apple Development certificate for the real-iPhone test, through the App Store Connect API.
make <dir>: makes a key + CSR (openssl), asks Apple for a DEVELOPMENT certificate, writes dir/dev.p12 (password in
dir/p12pass) and prints the certificate id. revoke <id>: revokes it. Uses only python3 and openssl; prints no secret.
Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8_B64."""
import base64, json, os, subprocess, sys, time, urllib.request, tempfile, secrets

def b64u(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()

def der_to_raw(sig):
    # ECDSA DER (30 len 02 len r 02 len s) -> r||s, 32 bytes each
    i = 2 if sig[1] < 0x80 else 2 + (sig[1] & 0x7f)
    assert sig[i] == 2; lr = sig[i+1]; r = sig[i+2:i+2+lr]; i = i+2+lr
    assert sig[i] == 2; ls = sig[i+1]; s = sig[i+2:i+2+ls]
    return r.lstrip(b"\0").rjust(32, b"\0") + s.lstrip(b"\0").rjust(32, b"\0")

def token(work):
    key = os.path.join(work, "asc.p8")
    with open(key, "wb") as f: f.write(base64.b64decode(os.environ["ASC_KEY_P8_B64"]))
    os.chmod(key, 0o600)
    h = b64u(json.dumps({"alg": "ES256", "kid": os.environ["ASC_KEY_ID"], "typ": "JWT"}).encode())
    now = int(time.time())
    p = b64u(json.dumps({"iss": os.environ["ASC_ISSUER_ID"], "iat": now, "exp": now + 900, "aud": "appstoreconnect-v1"}).encode())
    msg = f"{h}.{p}".encode()
    der = subprocess.run(["openssl", "dgst", "-sha256", "-sign", key], input=msg, capture_output=True, check=True).stdout
    os.remove(key)
    return f"{h}.{p}.{b64u(der_to_raw(der))}"

def call(method, path, body=None, work=None):
    req = urllib.request.Request("https://api.appstoreconnect.apple.com" + path, method=method,
                                 data=json.dumps(body).encode() if body else None,
                                 headers={"Authorization": "Bearer " + token(work), "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=60) as r: return r.status, (json.loads(r.read() or b"{}"))
    except urllib.error.HTTPError as e:
        try: d = json.loads(e.read())
        except Exception: d = {}
        return e.code, d

def make(out):
    os.makedirs(out, exist_ok=True)
    k, csr = os.path.join(out, "dev.key"), os.path.join(out, "dev.csr")
    subprocess.run(["openssl", "genrsa", "-out", k, "2048"], check=True, capture_output=True)
    subprocess.run(["openssl", "req", "-new", "-key", k, "-out", csr, "-subj", "/CN=Tenzy test app (temporary)"], check=True, capture_output=True)
    text = open(csr).read()
    st, d = call("POST", "/v1/certificates", {"data": {"type": "certificates", "attributes": {"certificateType": "DEVELOPMENT", "csrContent": text}}}, out)
    if st >= 300:
        errs = [(e.get("code"), e.get("title"), (e.get("detail") or "")[:160]) for e in d.get("errors", [])]
        print(f"CERT| refused {st}: {errs}", file=sys.stderr); sys.exit(1)
    cid = d["data"]["id"]; cer = os.path.join(out, "dev.cer")
    with open(cer, "wb") as f: f.write(base64.b64decode(d["data"]["attributes"]["certificateContent"]))
    pem = os.path.join(out, "dev.pem")
    subprocess.run(["openssl", "x509", "-inform", "DER", "-in", cer, "-out", pem], check=True, capture_output=True)
    pw = secrets.token_hex(16); open(os.path.join(out, "p12pass"), "w").write(pw)
    r = subprocess.run(["openssl", "pkcs12", "-export", "-legacy", "-inkey", k, "-in", pem, "-out", os.path.join(out, "dev.p12"), "-passout", "pass:" + pw], capture_output=True)
    if r.returncode != 0:   # LibreSSL has no -legacy
        subprocess.run(["openssl", "pkcs12", "-export", "-inkey", k, "-in", pem, "-out", os.path.join(out, "dev.p12"), "-passout", "pass:" + pw], check=True, capture_output=True)
    os.remove(k)
    print(cid)

def revoke(cid, work):
    st, d = call("DELETE", f"/v1/certificates/{cid}", None, work)
    print("REVOKED" if st in (200, 204) else f"NOT REVOKED {st}")

if __name__ == "__main__":
    if sys.argv[1] == "make": make(sys.argv[2])
    else: revoke(sys.argv[2], tempfile.mkdtemp())
