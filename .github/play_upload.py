"""Sends releases to Google Play's internal testing track, and never to the public.

MODE=prepare fills in the store listing and saves a production release as a draft; a person has to submit it.
MODE=check only tests access, upload creates a draft, release rolls an uploaded version out to internal testers."""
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
    for track in call("GET", f"{APP}/edits/{edit}/tracks").get("tracks", []):
        print("PLAY track", track["track"], [(r.get("status"), r.get("versionCodes")) for r in track.get("releases", [])])
    details = call("GET", f"{APP}/edits/{edit}/details")
    print("PLAY details: email", bool(details.get("contactEmail")), "language", details.get("defaultLanguage"))
    for page in call("GET", f"{APP}/edits/{edit}/listings").get("listings", []):
        language = page["language"]
        print("PLAY listing", language, {k: len(page.get(k, "")) for k in ("title", "shortDescription", "fullDescription")})
        for kind in ("icon", "featureGraphic", "phoneScreenshots", "sevenInchScreenshots", "tenInchScreenshots"):
            images = call("GET", f"{APP}/edits/{edit}/listings/{language}/{kind}").get("images", [])
            print("PLAY images", kind, len(images))
    call("DELETE", f"{APP}/edits/{edit}")
    sys.exit()

if os.environ.get("MODE") == "prepare":
    folder = os.path.join(os.path.dirname(os.path.abspath(__file__)), "play-store")

    def stored(name):
        with open(os.path.join(folder, name), "rb") as content:
            return content.read()

    page = json.loads(stored("listing.json"))
    for key, most in (("title", 30), ("shortDescription", 80), ("fullDescription", 4000)):
        if len(page[key]) > most:
            sys.exit(f"PLAY {key} is {len(page[key])} characters; Google allows {most}")
    language = call("GET", f"{APP}/edits/{edit}/details").get("defaultLanguage") or "en-US"
    call("PATCH", f"{APP}/edits/{edit}/details", {"contactEmail": "dev@trigsoft.com"})
    call("PUT", f"{APP}/edits/{edit}/listings/{language}", {"language": language, **page})
    shots = sorted(name for name in os.listdir(folder) if name.startswith("screenshot-"))
    for kind, names in (("icon", ["icon-512.png"]), ("featureGraphic", ["feature-1024x500.png"]),
                        ("phoneScreenshots", shots)):
        call("DELETE", f"{APP}/edits/{edit}/listings/{language}/{kind}")
        for name in names:
            call("POST", f"/upload{APP}/edits/{edit}/listings/{language}/{kind}?uploadType=media",
                 stored(name), "image/png")
    call("POST", f"{APP}/edits/{edit}:commit?changesNotSentForReview=true", {})
    print("PLAY listing saved for", language, "with", len(shots), "screenshots, not sent for review")

    edit = call("POST", f"{APP}/edits", {})["id"]
    track = f"{APP}/edits/{edit}/tracks/production"
    if any(release["status"] != "draft" for release in call("GET", track).get("releases", [])):
        sys.exit("PLAY production already has a release that is not a draft; nothing changed there")
    version = os.environ["TAG"].rsplit("-", 1)[1]
    call("PUT", track, {"track": "production", "releases": [{
        "versionCodes": [version], "status": "draft",
        "releaseNotes": [{"language": language, "text": stored("notes.txt").decode().strip()}]}]})
    call("POST", f"{APP}/edits/{edit}:commit?changesNotSentForReview=true", {})
    print(f"PLAY production draft saved, version {version}; a person has to submit it")
    sys.exit()

with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "play-notes.txt"), encoding="utf-8") as file:
    text = file.read().strip()
if len(text) > 500:
    sys.exit(f"PLAY notes are {len(text)} characters; Google allows 500")
NOTES = [{"language": "en-US", "text": text}]
TRACK = f"{APP}/edits/{edit}/tracks/internal"

if os.environ.get("MODE") == "release":
    version = os.environ["TAG"].rsplit("-", 1)[1]
    known = {code: release["status"] for release in call("GET", TRACK).get("releases", [])
             for code in release.get("versionCodes", [])}
    print("PLAY internal testing before:", known)
    if version not in known:
        sys.exit(f"PLAY version {version} is not on internal testing; upload it first")
    call("PUT", TRACK, {"track": "internal", "releases": [
        {"versionCodes": [version], "status": "completed", "releaseNotes": NOTES}]})
    call("POST", f"{APP}/edits/{edit}:commit", {})
    print(f"PLAY version {version} rolled out to internal testers")
    sys.exit()

with open(sys.argv[1], "rb") as bundle:
    uploaded = call("POST", f"/upload{APP}/edits/{edit}/bundles?uploadType=media",
                    bundle.read(), "application/octet-stream")
version = uploaded["versionCode"]
call("PUT", TRACK, {
    "track": "internal", "releases": [{"versionCodes": [str(version)], "status": "draft", "releaseNotes": NOTES}]})
call("POST", f"{APP}/edits/{edit}:commit", {})
print(f"PLAY draft created on internal testing, version {version}")
