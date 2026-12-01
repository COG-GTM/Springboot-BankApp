import copy
import io
import json
import os
import re
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

import build_report as br  # noqa: E402

REPO_ROOT = HERE.parents[1]
PIPELINE_MAP = REPO_ROOT / "docs" / "migration" / "pipeline-map.json"


def load_map():
    with open(PIPELINE_MAP, encoding="utf-8") as fh:
        return json.load(fh)


def jenkins_stages(path):
    if not (REPO_ROOT / path).exists():
        raise unittest.SkipTest("%s not present" % path)
    return re.findall(r"""stage\s*\(\s*["']([^"']+)["']""", (REPO_ROOT / path).read_text())


class PipelineMapTest(unittest.TestCase):
    def setUp(self):
        self.data = load_map()
        self.assertEqual(br.validate(self.data), [])

    def test_map_covers_every_jenkins_stage_in_order(self):
        ci, cd = self.data["pipelines"]
        self.assertEqual([s["jenkinsStage"] for s in ci["stages"]],
                         jenkins_stages("Jenkinsfile") + ["Post: Archive *.xml", "Post: Trigger BankApp-CD"])
        self.assertEqual([s["jenkinsStage"] for s in cd["stages"]],
                         jenkins_stages("GitOps/Jenkinsfile") + ["Post: Email notification"])

    def test_map_has_one_entry_per_vars_file(self):
        files = sorted("vars/" + p.name for p in (REPO_ROOT / "vars").glob("*.groovy"))
        self.assertEqual(len(files), 14)
        self.assertEqual(sorted(e["file"] for e in self.data["sharedLibrary"]), files)


class SummaryTest(unittest.TestCase):
    def test_counts(self):
        sm = br.summarize(load_map())
        self.assertEqual(sm["pipelines"], 2)
        self.assertEqual(sm["pipeline_status"]["pending"], 1)
        self.assertEqual(sm["stages_total"], 17)
        self.assertEqual(sm["stages_migrated"], 10)
        self.assertEqual(sm["stage_status"]["manual"], 7)
        self.assertEqual(sm["lib_files"], 14)
        self.assertEqual(sm["lib_duplicates"], 4)
        self.assertEqual(sm["lib_canonical"], 10)
        self.assertEqual(sm["lib_replacements"], 9)
        self.assertEqual(sm["credentials"], 5)
        self.assertEqual(sm["credential_mechanism"]["secret"], 4)
        self.assertEqual(sm["credential_mechanism"]["github-token"], 1)

    def test_tiles_render_counts(self):
        html = br.render(load_map())
        self.assertIn('id="tile-stages"', html)
        self.assertRegex(html, r'id="tile-stages".*?tile-value">10 / 17<')
        self.assertRegex(html, r'id="tile-shared-lib".*?tile-value">14 &rarr; 9<')
        self.assertRegex(html, r'id="tile-credentials".*?tile-value">5<')


class RenderTest(unittest.TestCase):
    def setUp(self):
        self.data = load_map()
        self.html = br.render(self.data)

    def test_every_stage_appears(self):
        for p in self.data["pipelines"]:
            for s in p["stages"]:
                self.assertIn('<td class="jstage">%s</td>' % br.h(s["jenkinsStage"]), self.html)
        self.assertEqual(self.html.count('class="stage-row"'), 17)

    def test_every_vars_file_appears(self):
        for e in self.data["sharedLibrary"]:
            self.assertIn(e["file"], self.html)
            self.assertIn('data-step="%s"' % e["step"], self.html)

    def test_duplicates_grouped_under_canonical(self):
        pairs = {"codeCheckout": "code_checkout", "buildImage": "docker_build",
                 "pushImage": "docker_push", "deploy": "docker_compose"}
        groups = {g["canonical"]["step"]: [d["step"] for d in g["duplicates"]]
                  for g in br.group_shared_library(self.data["sharedLibrary"])}
        self.assertEqual(len(groups), 10)
        for dup, canon in pairs.items():
            self.assertEqual(groups[canon], [dup])
            card = re.search(r'<div class="lib-card has-dups" id="lib-%s".*?</ul></div>' % canon, self.html, re.S)
            self.assertIsNotNone(card, canon)
            self.assertIn('<li class="dup" data-step="%s">' % dup, card.group(0))

    def test_filter_markup(self):
        self.assertIn('id="status-filter"', self.html)
        self.assertIn('id="filter-all" data-filter="all"', self.html)
        for st in br.PIPELINE_STATUSES:
            self.assertIn('id="filter-%s" data-filter="%s"' % (st, st), self.html)
        self.assertIn('id="pipeline-row-bankapp-ci" data-pipeline="bankapp-ci" data-status="partial"', self.html)
        self.assertIn('id="pipeline-row-bankapp-cd" data-pipeline="bankapp-cd" data-status="pending"', self.html)
        self.assertIn('aria-controls="pipeline-detail-bankapp-ci"', self.html)
        self.assertRegex(self.html, r'id="pipeline-detail-bankapp-ci"[^>]*hidden')

    def test_pending_pipeline_and_credentials_and_parity(self):
        row = re.search(r'<tr class="pipeline-row" id="pipeline-row-bankapp-cd".*?</tr>', self.html, re.S).group(0)
        self.assertIn('<span class="badge b-pending">pending</span>', row)
        self.assertIn("Pending PAR-40", self.html)
        self.assertIn('id="credentials-table"', self.html)
        self.assertIn("DOCKERHUB_TOKEN", self.html)
        self.assertIn('<span class="badge b-success">success</span>', self.html)

    def test_self_contained(self):
        self.assertNotRegex(self.html, r'<(script|link)[^>]+(src|href)=')
        self.assertNotIn("http://", self.html)
        self.assertNotIn("https://", self.html)

    def test_html_escaping(self):
        data = copy.deepcopy(self.data)
        evil = '<script>alert("x")</script>&'
        data["pipelines"][0]["id"] = evil
        data["pipelines"][0]["stages"][0]["notes"] = evil
        data["pipelines"][0]["stages"][1]["jenkinsStage"] = evil
        data["pipelines"][0]["credentials"][0]["ghaSecret"] = evil
        data["sharedLibrary"][0]["file"] = evil
        html = br.render(data)
        self.assertNotIn(evil, html)
        self.assertNotIn('<script>alert', html)
        self.assertIn("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt;&amp;", html)
        self.assertEqual(html.count("<script>"), 1)


class ValidationTest(unittest.TestCase):
    def assertInvalid(self, mutate, pattern):
        data = load_map()
        mutate(data)
        with self.assertRaisesRegex(br.ValidationError, pattern):
            br.validate(data)

    def test_bad_pipeline_status(self):
        self.assertInvalid(lambda d: d["pipelines"][0].update(status="done"),
                           r"\$\.pipelines\[0\]\.status: 'done' is not one of")

    def test_bad_stage_status(self):
        self.assertInvalid(lambda d: d["pipelines"][0]["stages"][2].update(status="skipped"),
                           r"\$\.pipelines\[0\]\.stages\[2\]\.status")

    def test_bad_mechanism(self):
        self.assertInvalid(lambda d: d["pipelines"][0]["credentials"][0].update(mechanism="vault"),
                           r"credentials\[0\]\.mechanism")

    def test_bad_parity(self):
        self.assertInvalid(lambda d: d["pipelines"][0]["parity"].update(gha="passed"), r"parity\.gha")

    def test_missing_field(self):
        self.assertInvalid(lambda d: d["pipelines"][1]["stages"][0].pop("ghaJob"),
                           r"stages\[0\]: missing required field 'ghaJob'")
        self.assertInvalid(lambda d: d.pop("sharedLibrary"), r"missing required field 'sharedLibrary'")

    def test_null_not_allowed(self):
        self.assertInvalid(lambda d: d["pipelines"][0]["stages"][0].update(notes=None), r"notes: expected string")
        self.assertInvalid(lambda d: d["pipelines"][0].update(jenkinsfile=None), r"jenkinsfile: expected string")

    def test_pipeline_ids_unique_after_slugging(self):
        self.assertInvalid(lambda d: d["pipelines"][1].update(id="bankapp ci"), r"duplicate pipeline id 'bankapp ci'")

    def test_dangling_duplicate(self):
        self.assertInvalid(lambda d: d["sharedLibrary"][1].update(duplicateOf="nope"), r"'nope' is not a step")

    def test_unknown_field_warns(self):
        data = load_map()
        data["pipelines"][0]["extra"] = 1
        self.assertEqual(br.validate(data), ["$.pipelines[0]: unknown field 'extra' ignored"])
        data["pipelines"][0]["\x1b[2Jx"] = 1
        self.assertNotIn("\x1b", "".join(br.validate(data)))


class CliTest(unittest.TestCase):
    def run_cli(self, *args):
        out, err = io.StringIO(), io.StringIO()
        with redirect_stdout(out), redirect_stderr(err):
            code = br.main(list(args))
        return code, out.getvalue(), err.getvalue()

    def test_writes_report(self):
        with tempfile.TemporaryDirectory() as tmp:
            target = os.path.join(tmp, "sub", "index.html")
            code, out, _ = self.run_cli("--input", str(PIPELINE_MAP), "--output", target)
            self.assertEqual(code, 0)
            self.assertIn("10/17 stages migrated", out)
            self.assertTrue(Path(target).read_text().startswith("<!DOCTYPE html>"))

    def test_invalid_input_fails_without_writing(self):
        with tempfile.TemporaryDirectory() as tmp:
            bad = os.path.join(tmp, "bad.json")
            data = load_map()
            data["pipelines"][0]["status"] = "done"
            Path(bad).write_text(json.dumps(data))
            target = os.path.join(tmp, "index.html")
            code, _, err = self.run_cli("--input", bad, "--output", target)
            self.assertEqual(code, 2)
            self.assertIn("error: invalid pipeline map", err)
            self.assertFalse(os.path.exists(target))

    def test_missing_and_malformed_input(self):
        with tempfile.TemporaryDirectory() as tmp:
            code, _, err = self.run_cli("--input", os.path.join(tmp, "nope.json"), "--output", os.path.join(tmp, "o.html"))
            self.assertEqual(code, 2)
            self.assertIn("input file not found", err)
            bad = os.path.join(tmp, "bad.json")
            Path(bad).write_text("{not json")
            code, _, err = self.run_cli("--input", bad, "--output", os.path.join(tmp, "o.html"))
            self.assertEqual(code, 2)
            self.assertIn("is not valid JSON", err)


if __name__ == "__main__":
    unittest.main()
