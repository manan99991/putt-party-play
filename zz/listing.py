import sys, json, os
from google.oauth2 import service_account
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload
key, d = sys.argv[1], sys.argv[2]; pkg = "com.zzzwarm.game"
cred = service_account.Credentials.from_service_account_file(key, scopes=["https://www.googleapis.com/auth/androidpublisher"])
api = build("androidpublisher", "v3", credentials=cred, cache_discovery=False); E = api.edits(); L = json.load(open(d + "/listing.json"))
e = E.insert(packageName=pkg, body={}).execute()["id"]; now = E.details().get(packageName=pkg, editId=e).execute(); print("details before:", {k: v for k, v in now.items() if k != "contactPhone"})
E.details().update(packageName=pkg, editId=e, body={"defaultLanguage": now.get("defaultLanguage", "en-US"), "contactEmail": "support@reckato.com", "contactWebsite": "https://reckato.com/zzzwarm/"}).execute()
lang = now.get("defaultLanguage", "en-US")
E.listings().update(packageName=pkg, editId=e, language=lang, body={"language": lang, "title": L["title"], "shortDescription": L["short"], "fullDescription": L["full"]}).execute(); print("listing text", lang)
def put(kind, files):
    E.images().deleteall(packageName=pkg, editId=e, language=lang, imageType=kind).execute()
    for f in files:
        E.images().upload(packageName=pkg, editId=e, language=lang, imageType=kind, media_body=MediaFileUpload(d + "/" + f, mimetype="image/png" if f.endswith("png") else "image/jpeg")).execute(); print(" ", kind, f)
put("icon", ["icon.png"]); put("featureGraphic", ["feature.png"]); put("phoneScreenshots", sorted(f for f in os.listdir(d) if f.endswith(".jpg")))
E.commit(packageName=pkg, editId=e).execute(); print("listing saved")
