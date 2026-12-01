import copy
import json
import re
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import build_report as br  # noqa: E402

REPO_ROOT = br.REPO_ROOT
FIXTURE = Path(__file__).resolve().parent / "fixtures" / "pipeline-map.mock.json"


def sample_data():
    def stage(name, lib, job, status, notes=""):
        return {"jenkinsStage": name, "sharedLibStep": lib, "ghaJob": job, "ghaStep": name if job else None,
                "uses": f"./.github/actions/{lib}" if lib else None, "status": status, "notes": notes}

    def pipeline(pid, status, stages, creds=(), gha="not_run"):
        return {"id": pid, "jenkinsfile": f"{pid}/Jenkinsfile", "workflow": f".github/workflows/{pid}.yml",
                "status": status, "stages": stages, "credentials": list(creds),
                "parity": {"jenkins": "not_run", "gha": gha, "notes": ""}}

    return {
        "generatedAt": "2026-12-01T10:00:00Z",
        "source": "jenkins",
        "target": "github-actions",
        "pipelines": [
            pipeline("p-migrated", "migrated", [stage("Build", "docker_build", "docker", "migrated"),
                                                stage("Checkout", "code_checkout", "build", "replaced")],
                     [{"jenkinsId": "docker", "ghaSecret": "DOCKERHUB_TOKEN", "mechanism": "secret"}], "success"),
            pipeline("p-partial", "partial", [stage("Cleanup", None, None, "dropped"),
                                              stage("Push", "docker_push", "docker", "manual")],
                     [{"jenkinsId": "docker", "ghaSecret": "DOCKERHUB_TOKEN", "mechanism": "secret"},
                      {"jenkinsId": "aws", "ghaSecret": "AWS_ROLE_ARN", "mechanism": "oidc"}], "failure"),
            pipeline("p-pending", "pending", []),
            pipeline("p-approval", "needs-approval", [stage("Deploy", None, "deploy", "manual")],
                     [{"jenkinsId": "gh", "ghaSecret": "GITHUB_TOKEN", "mechanism": "github-token"}]),
        ],
        "sharedLibrary": [
            {"step": "docker_build", "file": "vars/docker_build.groovy", "usedBy": ["Jenkinsfile"],
             "replacement": "./.github/actions/docker-build", "duplicateOf": None},
            {"step": "buildImage", "file": "vars/buildImage.groovy", "usedBy": [],
             "replacement": "./.github/actions/docker-build", "duplicateOf": "docker_build"},
            {"step": "trivy_scan", "file": "vars/trivy_scan.groovy", "usedBy": ["Jenkinsfile"],
             "replacement": "./.github/actions/trivy-scan", "duplicateOf": None},
            {"step": "greet", "file": "vars/greet.groovy", "usedBy": [], "replacement": None, "duplicateOf": None},
        ],
    }


class ValidateTest(unittest.TestCase):
    def test_valid_sample(self):
        self.assertEqual(br.validate(sample_data()), [])

    def test_rejects_unknown_enums_and_missing_fields(self):
        data = sample_data()
        data["pipelines"][0]["status"] = "done"
        data["pipelines"][0]["stages"][0]["status"] = "ok"
        data["pipelines"][1]["credentials"][0]["mechanism"] = "vault"
        data["pipelines"][1]["parity"]["gha"] = "green"
        del data["pipelines"][2]["workflow"]
        data["sharedLibrary"][1]["duplicateOf"] = "nope"
        del data["target"]
        errors = "\n".join(br.validate(data))
        for needle in ("'done'", "'ok'", "'vault'", "'green'", "missing 'workflow'", "'nope'", "'target'"):
            self.assertIn(needle, errors)


class SummaryTest(unittest.TestCase):
    def test_counts(self):
        s = br.summarize(sample_data())
        self.assertEqual((s["pipelines"], s["pipelinesMigrated"]), (4, 1))
        self.assertEqual((s["stagesMigrated"], s["stages"]), (2, 5))
        self.assertEqual((s["libSteps"], s["libReplacements"], s["libDuplicates"], s["libRetired"]), (4, 2, 1, 1))
        # DOCKERHUB_TOKEN appears in two pipelines but is one credential.
        self.assertEqual((s["credentials"], s["credentialsSecretOidc"], s["credentialsGithubToken"]), (3, 2, 1))

    def test_grouping(self):
        groups, standalone = br.group_shared_library(sample_data()["sharedLibrary"])
        self.assertEqual([(g["step"], [d["step"] for d in dups]) for g, dups in groups],
                         [("docker_build", ["buildImage"])])
        self.assertEqual([e["step"] for e in standalone], ["trivy_scan", "greet"])


class HtmlTest(unittest.TestCase):
    def setUp(self):
        self.html = br.build_html(sample_data())

    def test_self_contained(self):
        self.assertNotRegex(self.html, r'(?i)<(script|link|img)[^>]+(src|href)=')
        self.assertNotIn("http://", self.html)
        self.assertNotIn("https://", self.html)

    def test_structure(self):
        for pid in ("p-migrated", "p-partial", "p-pending", "p-approval"):
            self.assertIn(f'class="pipeline-row" id="pipeline-{pid}" data-pipeline-id="{pid}"', self.html)
            self.assertIn(f'class="stage-detail" id="stages-{pid}" data-pipeline-id="{pid}" hidden', self.html)
        for status in br.FILTER_STATUSES:
            self.assertIn(f'data-filter="{status}"', self.html)
        for tile in ("pipelines", "stages-migrated", "shared-lib", "credentials"):
            self.assertIn(f'data-tile="{tile}"', self.html)
        self.assertIn('data-group="docker_build"', self.html)
        self.assertIn('data-step="buildImage" data-role="duplicate"', self.html)
        self.assertIn('data-stage-statuses="dropped manual"', self.html)
        self.assertIn("No stage mapping yet.", self.html)

    def test_escapes_json_text(self):
        data = sample_data()
        evil = '<script>alert("x")</script>'
        data["pipelines"][0]["id"] = 'a"><img onerror=1>'
        data["pipelines"][0]["stages"][0]["jenkinsStage"] = evil
        data["pipelines"][0]["stages"][0]["notes"] = evil
        data["sharedLibrary"][0]["step"] = evil
        data["sharedLibrary"][1]["duplicateOf"] = evil
        html = br.build_html(data)
        self.assertNotIn(evil, html)
        self.assertNotIn("<img onerror", html)
        self.assertIn("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt;", html)
        self.assertEqual(html.count("<script>"), 1)


class CliTest(unittest.TestCase):
    def test_writes_report(self):
        with tempfile.TemporaryDirectory() as tmp:
            src, out = Path(tmp) / "map.json", Path(tmp) / "out" / "index.html"
            src.write_text(json.dumps(sample_data()))
            self.assertEqual(br.main(["--input", str(src), "--output", str(out)]), 0)
            self.assertIn('data-pipeline-id="p-partial"', out.read_text())
            self.assertIn("from map.json.", out.read_text())

    def test_errors(self):
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / "index.html"
            self.assertEqual(br.main(["--input", str(Path(tmp) / "missing.json"), "--output", str(out)]), 2)
            bad = copy.deepcopy(sample_data())
            bad["pipelines"][0]["status"] = "done"
            src = Path(tmp) / "bad.json"
            src.write_text(json.dumps(bad))
            self.assertEqual(br.main(["--input", str(src), "--output", str(out)]), 1)
            self.assertFalse(out.exists())


def _map_under_test():
    """Prefer the real contract file; fall back to the mock fixture while it exists."""
    for path in (br.DEFAULT_INPUT, FIXTURE):
        if path.exists():
            return path
    return None


class ContractCoverageTest(unittest.TestCase):
    """The pipeline map must cover every Jenkinsfile stage and every vars/*.groovy step in this repo."""

    @classmethod
    def setUpClass(cls):
        path = _map_under_test()
        if path is None:
            raise unittest.SkipTest("no pipeline-map.json or fixture present")
        cls.path = path
        cls.data = json.loads(path.read_text(encoding="utf-8"))
        cls.pipelines = {p["id"]: p for p in cls.data["pipelines"]}

    def test_valid(self):
        self.assertEqual(br.validate(self.data), [], self.path)

    def test_ci_covers_jenkinsfile_stages(self):
        jenkinsfile = (REPO_ROOT / "Jenkinsfile").read_text(encoding="utf-8")
        expected = re.findall(r"""stage\s*\(\s*["']([^"']+)["']\s*\)""", jenkinsfile)
        self.assertEqual(len(expected), 9)
        ci = self.pipelines["bankapp-ci"]
        self.assertEqual(ci["jenkinsfile"], "Jenkinsfile")
        self.assertEqual(sorted(s["jenkinsStage"] for s in ci["stages"]), sorted(expected))

    def test_cd_pipeline_listed(self):
        self.assertEqual(self.pipelines["bankapp-cd"]["jenkinsfile"], "GitOps/Jenkinsfile")

    def test_shared_library_covers_vars(self):
        expected = sorted(p.relative_to(REPO_ROOT).as_posix() for p in (REPO_ROOT / "vars").glob("*.groovy"))
        self.assertEqual(len(expected), 14)
        self.assertEqual(sorted(e["file"] for e in self.data["sharedLibrary"]), expected)

    def test_known_duplicates(self):
        lib = {e["step"]: e for e in self.data["sharedLibrary"]}
        for a, b in (("code_checkout", "codeCheckout"), ("docker_build", "buildImage"),
                     ("docker_push", "pushImage"), ("docker_compose", "deploy")):
            self.assertTrue(lib[a]["duplicateOf"] == b or lib[b]["duplicateOf"] == a, f"{a}/{b}")

    def test_report_renders(self):
        html = br.build_html(self.data)
        self.assertIn('data-pipeline-id="bankapp-ci"', html)
        self.assertEqual(html.count('class="stage-row"'), sum(len(p["stages"]) for p in self.data["pipelines"]))


if __name__ == "__main__":
    unittest.main()
