"""Sends a signed bundle to Google Play's internal testing track as a draft. MODE=check only tests access."""
import json
import os
import sys
import urllib.error
import urllib.request

PACKAGE = "com.trigsoft.juicebuddies"
HOST = os.environ.get("PLAY_HOST", "https://androidpublisher.googleapis.com")
APP = f"/androidpublisher/v3/applications/{PACKAGE}"


def call(method, path, body=None, content_type="application/json"):
    data = json.dumps(body).encode() if isinstance(body, dict) else body
    request = urllib.request.Request(HOST + path, data=data, method=method, headers={
        "Authorization": "Bearer " + os.environ["TOKEN"], "Content-Type": content_type})
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            text = response.read()
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as error:
        text = error.read().decode(errors="replace")
        try:
            text = json.loads(text)["error"]["message"]
        except (ValueError, KeyError, TypeError):
            pass
        sys.exit(f"PLAY REFUSED {method} {path.split('?')[0]}: {error.code} {text}")


edit = call("POST", f"{APP}/edits", {})["id"]
print("PLAY access works")
if os.environ.get("MODE") == "check":
    call("DELETE", f"{APP}/edits/{edit}")
    sys.exit()

with open(sys.argv[1], "rb") as bundle:
    uploaded = call("POST", f"/upload{APP}/edits/{edit}/bundles?uploadType=media",
                    bundle.read(), "application/octet-stream")
version = uploaded["versionCode"]
call("PUT", f"{APP}/edits/{edit}/tracks/internal", {
    "track": "internal", "releases": [{"versionCodes": [str(version)], "status": "draft"}]})
call("POST", f"{APP}/edits/{edit}:commit", {})
print(f"PLAY draft created on internal testing, version {version}")
