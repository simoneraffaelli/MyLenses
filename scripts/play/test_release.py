import hashlib
from pathlib import Path
import tempfile
import unittest

from release import BASE, COMPLETE, INTERNAL, PROMOTE, candidate, publish


def release(code, status="completed", **extra):
    return {"versionCodes": [str(code)], "status": status, **extra}


class Play:
    def __init__(self):
        self.tracks = {"internal": [release(108)], "production": [release(107)]}
        self.calls = []
        self.state = "PUBLISHED"
        self.fail: str | None = None
        self.code = 108
        self.digest: str | None = None

    def __call__(self, method, path, body=None):
        self.calls.append((method, path, body))
        if self.fail and self.fail in path:
            raise RuntimeError("API error")
        if method == "POST" and path == BASE + "/edits":
            return {"id": "test"}
        edit = BASE + "/edits/test"
        if path == edit + "/tracks" and method == "GET":
            return {"tracks": [{"track": t, "releases": r} for t, r in self.tracks.items()]}
        return self.track_call(method, path, body, edit)

    def track_call(self, method, path, body, edit):
        if method == "POST" and path == "/upload" + edit + "/bundles?uploadType=media":
            if not isinstance(body, bytes):
                raise AssertionError("Expected bundle bytes")
            return {"versionCode": self.code, "sha256": self.digest or hashlib.sha256(body).hexdigest()}
        if path in [f"{BASE}/tracks/{t}/releases" for t in self.tracks] and method == "GET":
            return {"releases": [{"releaseLifecycleState": "RELEASE_LIFECYCLE_STATE_" + self.state,
                                  "activeArtifacts": [{"versionCode": self.code}]}]}
        return self.edit_call(method, path, body, edit)

    def edit_call(self, method, path, body, edit):
        if method == "PUT" and isinstance(body, dict) and path == edit + "/tracks/" + body["track"]:
            return body
        if method == "POST" and path in (edit + ":validate", edit + ":commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW"):
            return {"id": "test"}
        if method == "DELETE" and path == edit:
            return {}
        raise AssertionError((method, path))

    def writes(self):
        return [body for method, _, body in self.calls if method == "PUT"]


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        self.play = Play()
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        (self.root / "app").mkdir()
        (self.root / "app/build.gradle.kts").write_text('versionCode = 108\nversionName = "2.0.0"\n')
        notes = self.root / "release-notes/108"
        notes.mkdir(parents=True)
        for locale in ("en-US", "it-IT"):
            (notes / f"{locale}.txt").write_text(locale)
        self.bundle = self.root / "signed.aab"
        self.bundle.write_bytes(b"test bundle")

    def send(self, operation, code="108"):
        bundle = self.bundle if operation == INTERNAL else None
        publish(operation, code, bundle, self.play, self.root)

    def test_checked_in_notes(self):
        for locale in ("it-IT", "en-US"):
            path = Path(__file__).resolve().parents[2] / "release-notes/108" / f"{locale}.txt"
            self.assertIn(len(path.read_text(encoding="utf-8").strip()), range(1, 501))

    def test_store_pilot_cannot_reach_production(self):
        (self.root / "release-notes/108/store-pilot.md").touch()
        for operation in (PROMOTE, COMPLETE):
            with self.assertRaisesRegex(ValueError, "internal only"):
                self.send(operation)
        self.assertEqual(self.play.calls, [])
        self.play.tracks["internal"] = []
        self.send(INTERNAL)
        self.assertEqual(self.play.writes()[0]["track"], "internal")

    def test_internal_upload_on_recognized_tracks(self):
        for track in ("internal", "qa"):
            self.play = Play()
            self.play.tracks = {track: [], "production": [release(107)]}
            self.send(INTERNAL)
            self.assertEqual(self.play.writes(), [{"track": track, "releases": [candidate("108", self.root)]}])
            self.assertTrue(self.play.calls[-2][1].endswith(":validate"))
            self.assertTrue(self.play.calls[-1][1].endswith(":commit?changesInReviewBehavior=ERROR_IF_IN_REVIEW"))

    def test_no_upload_for_ambiguous_or_duplicate_track(self):
        for extra in ({}, {"qa": []}):
            self.play = Play()
            self.play.tracks.update(extra)
            with self.assertRaises(ValueError):
                self.send(INTERNAL)
            self.assertFalse(any(path.startswith("/upload") for _, path, _ in self.play.calls))
            self.assertEqual(self.play.calls[-1][0], "DELETE")

    def test_mismatch_and_invalid_notes_fail_before_edit(self):
        with self.assertRaises(ValueError):
            self.send(INTERNAL, "107")
        for text in ("", "x" * 501):
            (self.root / "release-notes/108/en-US.txt").write_text(text)
            with self.assertRaises(ValueError):
                self.send(INTERNAL)
        with self.assertRaises(ValueError):
            publish(PROMOTE, "108", self.bundle, self.play)
        self.assertEqual(self.play.calls, [])

    def test_wrong_code_or_hash_aborts_before_track_update(self):
        for code, digest in [(109, None), (108, "bad")]:
            self.play = Play()
            self.play.tracks["internal"] = []
            self.play.code, self.play.digest = code, digest
            with self.assertRaises(ValueError):
                self.send(INTERNAL)
            self.assertEqual(self.play.writes(), [])
            self.assertEqual(self.play.calls[-1][0], "DELETE")

    def test_promote_same_version_and_notes_without_upload(self):
        source = candidate("108", self.root)
        self.play.tracks["internal"] = [source]
        self.send(PROMOTE)
        self.assertEqual(self.play.writes(), [{"track": "production", "releases": [
            dict(source, status="inProgress", userFraction=0.1)]}])
        self.assertFalse(any(path.startswith("/upload") for _, path, _ in self.play.calls))

    def test_reject_stale_versions_and_overwriting_a_rollout(self):
        for current, code in [([release(107)], "109"), ([release(108)], "108"),
                              ([release(107), release(108, "inProgress")], "108"),
                              ([release(107, "draft")], "108"), ([], "108")]:
            self.play.tracks["production"] = current
            with self.assertRaises(ValueError):
                self.send(PROMOTE, code)
        self.assertEqual(self.play.writes(), [])

    def test_pending_google_review_cannot_advance(self):
        self.play.state = "IN_REVIEW"
        with self.assertRaises(ValueError):
            self.send(PROMOTE)
        self.play.tracks["production"] = [release(108, "inProgress", userFraction=0.1)]
        with self.assertRaises(ValueError):
            self.send(COMPLETE)
        self.assertEqual(self.play.writes(), [])

    def test_only_complete_the_expected_10_percent_rollout(self):
        for item in (release(108, "halted"), release(108), release(107, "inProgress", userFraction=0.1),
                     release(108, "inProgress", userFraction=0.2),
                     release(108, "inProgress", userFraction=0.1, countryTargeting={"countries": ["IT"]})):
            self.play.tracks["production"] = [item]
            with self.assertRaises(ValueError):
                self.send(COMPLETE)
        self.assertEqual(self.play.writes(), [])
        self.play.tracks["production"] = [release(107), release(108, "inProgress", userFraction=0.1)]
        self.send(COMPLETE)
        self.assertEqual(self.play.writes(), [{"track": "production", "releases": [release(108)]}])

    def test_validation_or_commit_error_discards_the_edit(self):
        for fail in (":validate", ":commit"):
            self.play = Play()
            self.play.fail = fail
            with self.assertRaises(RuntimeError):
                self.send(PROMOTE)
            self.assertEqual(self.play.calls[-1][0], "DELETE")
            self.assertEqual(sum(":commit" in path for _, path, _ in self.play.calls), int(fail == ":commit"))
