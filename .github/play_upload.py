"""Sends a signed bundle to Google Play's internal testing track as a draft. MODE=check only tests access."""
import json
import os
import sys
import urllib.error
import urllib.request

from google.auth.exceptions import GoogleAuthError
from google.auth.transport.requests import Request
from google.oauth2 import service_account

PACKAGE = "com.trigsoft.juicebuddies"
HOST = os.environ.get("PLAY_HOST", "https://androidpublisher.googleapis.com")
APP = f"/androidpublisher/v3/applications/{PACKAGE}"


def sign_in():
    """Never prints the key: a bad paste is reported by what is wrong with it."""
    text = os.environ.get("PLAY_KEY", "").strip()
    if not text:
        sys.exit("PLAY KEY missing: the secret PLAY_SERVICE_ACCOUNT_JSON is not set")
    try:
        info = json.loads(text)
        credentials = service_account.Credentials.from_service_account_info(
            info, scopes=["https://www.googleapis.com/auth/androidpublisher"])
    except ValueError:
        sys.exit("PLAY KEY unreadable: the secret must be the whole JSON file, from { to }")
    try:
        credentials.refresh(Request())
    except GoogleAuthError as error:
        sys.exit(f"PLAY KEY rejected by Google: {type(error).__name__} {str(error.args[0])[:200]}")
    print("PLAY signed in as", info.get("client_email"))
    return credentials.token


TOKEN = sign_in()


def call(method, path, body=None, content_type="application/json"):
    data = json.dumps(body).encode() if isinstance(body, dict) else body
    request = urllib.request.Request(HOST + path, data=data, method=method, headers={
        "Authorization": "Bearer " + TOKEN, "Content-Type": content_type})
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
