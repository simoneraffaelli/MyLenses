"""Manual MyLenses releases via the Android Publisher API. Python standard library only."""
import argparse
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import sys
from urllib.parse import quote

APP = "com.raffinato.contactlensreminder"
BASE = f"/androidpublisher/v3/applications/{APP}"
INTERNAL = "Publish Internal"
PROMOTE = "Promote to Production"
COMPLETE = "Complete Rollout"
FRACTION = 0.10


def require(condition, message):
    if not condition:
        raise ValueError(message)


def candidate(code, root=Path(".")):
    gradle = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
    codes = re.findall(r'^\s*versionCode\s*=\s*(\d+)\s*$', gradle, re.M)
    names = re.findall(r'^\s*versionName\s*=\s*"([^"]+)"\s*$', gradle, re.M)
    require(codes == [code] and len(names) == 1, "Confirm versionCode against app/build.gradle.kts.")
    notes = []
    for language in ("it-IT", "en-US"):
        path = root / "release-notes" / code / f"{language}.txt"
        text = path.read_text(encoding="utf-8").strip()
        require(0 < len(text) <= 500, f"Expected 1 to 500 characters in {path}.")
        notes.append({"language": language, "text": text})
    return {"name": f"{names[0]} ({code})", "versionCodes": [code],
            "status": "completed", "releaseNotes": notes}


def request(method, path, body=None):
    """Use one fixed origin. Do not follow redirects or print tokens or response bodies."""
    token = os.environ.get("PLAY_TOKEN")
    require(token, "Missing Google Play access token.")
    headers = {"Authorization": f"Bearer {token}"}
    if isinstance(body, bytes):
        headers["Content-Type"] = "application/octet-stream"
    elif body is not None:
        headers["Content-Type"] = "application/json"
        body = json.dumps(body).encode()
    conn = http.client.HTTPSConnection("androidpublisher.googleapis.com", timeout=180)
    try:
        conn.request(method, path, body, headers)
        response = conn.getresponse()
        data = response.read()
        if not 200 <= response.status < 300:
            raise RuntimeError(f"Play returned HTTP {response.status} for {method} {path}. "
                               "Check Play Console and permissions before retrying.")
        return json.loads(data) if data else {}
    finally:
        conn.close()


def internal_track(tracks):
    # The API guide calls the internal track 'qa'. Some accounts return 'internal'.
    matches = tracks.keys() & {"qa", "internal"}
    require(len(matches) == 1, "Cannot identify one internal track. Check the tracks in Play Console.")
    return matches.pop()


def require_published(api, track, code):
    # A completed edit alone does not mean the version passed Google review.
    summaries = api("GET", f"{BASE}/tracks/{track}/releases").get("releases", [])
    require(any(r.get("releaseLifecycleState") == "RELEASE_LIFECYCLE_STATE_PUBLISHED"
                and [str(a["versionCode"]) for a in r.get("activeArtifacts", [])] == [code]
                for r in summaries), f"Version {code} is not published on {track}.")


def upload(api, edit, tracks, code, bundle, release):
    track = internal_track(tracks)
    require(all(r["status"] == "completed" for r in tracks[track]),
            "Resolve the pending internal release first.")
    require(all(int(v) < int(code) for releases in tracks.values()
                for r in releases for v in r.get("versionCodes", [])),
            "Version code must exceed every active track.")
    data = bundle.read_bytes()
    uploaded = api("POST", f"/upload{edit}/bundles?uploadType=media", data)
    require(str(uploaded["versionCode"]) == code, "Uploaded bundle has another version code.")
    digest = hashlib.sha256(data).hexdigest()
    require(uploaded["sha256"].lower() == digest, "Play returned a different bundle digest.")
    print(f"Verified signed AAB SHA-256 {digest}")
    return track, release


def production(api, tracks, code, operation):
    current = tracks["production"]
    stable = [r for r in current if r["status"] == "completed"]
    require(len(stable) <= 1 and all(len(r["versionCodes"]) == 1
            and int(r["versionCodes"][0]) < int(code) for r in stable),
            "Check the current production version and retained artifacts.")
    if operation == PROMOTE:
        require(len(stable) == len(current) == 1, "Expected one stable production release.")
        return promote(api, tracks, code)

    require(operation == COMPLETE, "Unknown release operation.")
    return complete_rollout(api, current, stable, code)


def promote(api, tracks, code):
    track = internal_track(tracks)
    source = tracks[track]
    require(len(source) == 1 and source[0]["status"] == "completed"
            and source[0]["versionCodes"] == [code], "Check the active internal version.")
    require_published(api, track, code)
    return {**source[0], "status": "inProgress", "userFraction": FRACTION}


def complete_rollout(api, current, stable, code):
    staged = [r for r in current if r["status"] == "inProgress"]
    require(len(staged) == 1 and len(current) == len(stable) + 1
            and staged[0]["versionCodes"] == [code]
            and staged[0].get("userFraction") == FRACTION
            and not staged[0].get("countryTargeting"), "Expected this version at 10% in production.")
    require_published(api, "production", code)
    release = dict(staged[0], status="completed")
    del release["userFraction"]
    return release


def publish(operation, code, bundle=None, api=request, root=Path(".")):
    require(re.fullmatch(r"[1-9][0-9]{0,9}", code), "Enter a numeric version code.")
    require(operation in (INTERNAL, PROMOTE, COMPLETE), "Unknown release operation.")
    require((bundle is not None) == (operation == INTERNAL), "Only internal testing accepts a bundle.")
    pilot = root / "release-notes" / code / "store-pilot.md"
    require(operation == INTERNAL or not pilot.exists(), "Store pilot builds are internal only.")
    release = candidate(code, root) if operation == INTERNAL else {}
    edit_id = api("POST", f"{BASE}/edits", {})["id"]
    edit = f"{BASE}/edits/{quote(edit_id, safe='')}"
    try:
        tracks = {t["track"]: t.get("releases", []) for t in api("GET", f"{edit}/tracks")["tracks"]}
        if operation == INTERNAL:
            track, release = upload(api, edit, tracks, code, bundle, release)
        else:
            track = "production"
            release = production(api, tracks, code, operation)
        result = api("PUT", f"{edit}/tracks/{track}", {"track": track, "releases": [release]})
        require(result.get("track") == track and any(
            all(r.get(k) == release.get(k) for k in ("versionCodes", "status", "userFraction"))
            for r in result.get("releases", [])), "Play returned an unexpected track update.")
        api("POST", f"{edit}:validate")
        api("POST", f"{edit}:commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW")
    except Exception:
        try:
            api("DELETE", edit)
        except Exception:
            print("Check the edit in Play Console before retrying.", file=sys.stderr)
        raise


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=("check", INTERNAL, PROMOTE, COMPLETE))
    parser.add_argument("version_code")
    parser.add_argument("--bundle", type=Path)
    args = parser.parse_args()
    if args.operation == "check":
        print(candidate(args.version_code)["name"])
    else:
        publish(args.operation, args.version_code, args.bundle)
        print(f"Play accepted {args.operation} for {APP} ({args.version_code}). Check review status in Play Console.")
