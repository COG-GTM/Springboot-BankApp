#!/usr/bin/env python3
"""Render docs/migration/pipeline-map.json as a self-contained HTML Pipeline Migration Report.

Usage: python3 scripts/migration-report/build_report.py [--input PATH] [--output PATH]
"""
import argparse
import json
import re
import sys
from collections import Counter, OrderedDict
from html import escape
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_INPUT = REPO_ROOT / "docs" / "migration" / "pipeline-map.json"
DEFAULT_OUTPUT = REPO_ROOT / "docs" / "migration" / "index.html"

PIPELINE_STATUSES = ("migrated", "partial", "pending", "needs-approval")
STAGE_STATUSES = ("migrated", "replaced", "dropped", "manual")
MECHANISMS = ("secret", "oidc", "github-token")
PARITY_JENKINS = ("not_run",)
PARITY_GHA = ("success", "failure", "not_run")
DONE_STAGE_STATUSES = ("migrated", "replaced")

STR, NULLABLE_STR, STR_LIST, LIST, DICT = "string", "string or null", "list of strings", "list", "object"

TOP_FIELDS = OrderedDict([("generatedAt", STR), ("source", STR), ("target", STR),
                          ("pipelines", LIST), ("sharedLibrary", LIST)])
PIPELINE_FIELDS = OrderedDict([("id", STR), ("jenkinsfile", STR), ("workflow", NULLABLE_STR),
                               ("status", STR), ("stages", LIST), ("credentials", LIST),
                               ("parity", DICT)])
STAGE_FIELDS = OrderedDict([("jenkinsStage", STR), ("sharedLibStep", NULLABLE_STR),
                            ("ghaJob", NULLABLE_STR), ("ghaStep", NULLABLE_STR),
                            ("uses", NULLABLE_STR), ("status", STR), ("notes", STR)])
CREDENTIAL_FIELDS = OrderedDict([("jenkinsId", STR), ("ghaSecret", STR), ("mechanism", STR)])
PARITY_FIELDS = OrderedDict([("jenkins", STR), ("gha", STR), ("notes", STR)])
SHARED_LIB_FIELDS = OrderedDict([("step", STR), ("file", STR), ("usedBy", STR_LIST),
                                 ("replacement", STR), ("duplicateOf", NULLABLE_STR)])


class ValidationError(ValueError):
    """Raised when the pipeline map does not match the PAR-41 contract."""


def _type_ok(value, kind):
    if kind == STR:
        return isinstance(value, str)
    if kind == NULLABLE_STR:
        return value is None or isinstance(value, str)
    if kind == STR_LIST:
        return isinstance(value, list) and all(isinstance(v, str) for v in value)
    if kind == LIST:
        return isinstance(value, list)
    return isinstance(value, dict)


def _check_object(obj, fields, path, warnings):
    if not isinstance(obj, dict):
        raise ValidationError("%s: expected an object, got %s" % (path, type(obj).__name__))
    for name, kind in fields.items():
        if name not in obj:
            raise ValidationError("%s: missing required field '%s'" % (path, name))
        if not _type_ok(obj[name], kind):
            raise ValidationError("%s.%s: expected %s, got %r" % (path, name, kind, obj[name]))
    for name in obj:
        if name not in fields:
            warnings.append("%s: unknown field %r ignored" % (path, name))  # %r escapes control chars


def _check_enum(value, allowed, path):
    if value not in allowed:
        raise ValidationError("%s: %r is not one of %s" % (path, value, ", ".join(allowed)))


def validate(data):
    """Validate the map against the contract. Returns a list of non-fatal warnings."""
    warnings = []
    _check_object(data, TOP_FIELDS, "$", warnings)
    _check_enum(data["source"], ("jenkins",), "$.source")
    _check_enum(data["target"], ("github-actions",), "$.target")
    if not data["pipelines"]:
        raise ValidationError("$.pipelines: must contain at least one pipeline")

    seen_ids = set()
    for i, p in enumerate(data["pipelines"]):
        path = "$.pipelines[%d]" % i
        _check_object(p, PIPELINE_FIELDS, path, warnings)
        if slug(p["id"]) in seen_ids:
            raise ValidationError("%s.id: duplicate pipeline id %r (ids must differ after slugging, "
                                  "they become HTML ids)" % (path, p["id"]))
        seen_ids.add(slug(p["id"]))
        _check_enum(p["status"], PIPELINE_STATUSES, path + ".status")
        for j, s in enumerate(p["stages"]):
            spath = "%s.stages[%d]" % (path, j)
            _check_object(s, STAGE_FIELDS, spath, warnings)
            _check_enum(s["status"], STAGE_STATUSES, spath + ".status")
        for j, c in enumerate(p["credentials"]):
            cpath = "%s.credentials[%d]" % (path, j)
            _check_object(c, CREDENTIAL_FIELDS, cpath, warnings)
            _check_enum(c["mechanism"], MECHANISMS, cpath + ".mechanism")
        _check_object(p["parity"], PARITY_FIELDS, path + ".parity", warnings)
        _check_enum(p["parity"]["jenkins"], PARITY_JENKINS, path + ".parity.jenkins")
        _check_enum(p["parity"]["gha"], PARITY_GHA, path + ".parity.gha")

    steps = {}
    for i, e in enumerate(data["sharedLibrary"]):
        path = "$.sharedLibrary[%d]" % i
        _check_object(e, SHARED_LIB_FIELDS, path, warnings)
        if e["step"] in steps:
            raise ValidationError("%s.step: duplicate step %r" % (path, e["step"]))
        steps[e["step"]] = e
    for i, e in enumerate(data["sharedLibrary"]):
        target = e["duplicateOf"]
        if target is None:
            continue
        path = "$.sharedLibrary[%d].duplicateOf" % i
        if target not in steps:
            raise ValidationError("%s: %r is not a step in sharedLibrary" % (path, target))
        if steps[target]["duplicateOf"] is not None:
            raise ValidationError("%s: %r is itself a duplicate; point at its canonical step" % (path, target))
    return warnings


def summarize(data):
    stages = [s for p in data["pipelines"] for s in p["stages"]]
    lib = data["sharedLibrary"]
    creds = [c for p in data["pipelines"] for c in p["credentials"]]
    return {
        "pipelines": len(data["pipelines"]),
        "pipelines_migrated": sum(1 for p in data["pipelines"] if p["status"] == "migrated"),
        "pipeline_status": Counter(p["status"] for p in data["pipelines"]),
        "stages_total": len(stages),
        "stages_migrated": sum(1 for s in stages if s["status"] in DONE_STAGE_STATUSES),
        "stage_status": Counter(s["status"] for s in stages),
        "lib_files": len(lib),
        "lib_duplicates": sum(1 for e in lib if e["duplicateOf"] is not None),
        "lib_canonical": sum(1 for e in lib if e["duplicateOf"] is None),
        "lib_replacements": len({e["replacement"] for e in lib}),
        "credentials": len(creds),
        "credential_mechanism": Counter(c["mechanism"] for c in creds),
    }


def group_shared_library(lib):
    """Canonical steps in file order, each with the duplicates that point at it."""
    groups = OrderedDict((e["step"], {"canonical": e, "duplicates": []})
                         for e in lib if e["duplicateOf"] is None)
    for e in lib:
        if e["duplicateOf"] is not None:
            groups[e["duplicateOf"]]["duplicates"].append(e)
    return list(groups.values())


def slug(value):
    return re.sub(r"[^A-Za-z0-9_-]+", "-", value).strip("-") or "x"


def h(value):
    return escape("" if value is None else str(value), quote=True)


def cell(value, code=True):
    if value is None:
        return '<span class="null">&mdash;</span>'
    return "<code>%s</code>" % h(value) if code else h(value)


def badge(status):
    return '<span class="badge b-%s">%s</span>' % (slug(status), h(status))


def _breakdown(counter, order):
    parts = ["%d %s" % (counter[k], k) for k in order if counter.get(k)]
    return " &middot; ".join(h(p) for p in parts) or "none"


def render_tiles(sm):
    tiles = [
        ("tile-pipelines", "Pipelines", str(sm["pipelines"]),
         _breakdown(sm["pipeline_status"], PIPELINE_STATUSES)),
        ("tile-stages", "Stages migrated", "%d / %d" % (sm["stages_migrated"], sm["stages_total"]),
         _breakdown(sm["stage_status"], STAGE_STATUSES)),
        ("tile-shared-lib", "Shared-lib steps consolidated",
         "%d &rarr; %d" % (sm["lib_files"], sm["lib_replacements"]),
         "%d vars files &rarr; %d replacements &middot; %d duplicates merged"
         % (sm["lib_files"], sm["lib_replacements"], sm["lib_duplicates"])),
        ("tile-credentials", "Credentials moved to secrets/OIDC", str(sm["credentials"]),
         _breakdown(sm["credential_mechanism"], MECHANISMS)),
    ]
    out = []
    for tid, label, value, sub in tiles:
        out.append('<div class="tile" id="%s"><div class="tile-label">%s</div>'
                   '<div class="tile-value">%s</div><div class="tile-sub">%s</div></div>'
                   % (tid, h(label), value, sub))
    return '<section class="tiles" aria-label="Summary">%s</section>' % "".join(out)


def render_filter(pipelines):
    counts = Counter(p["status"] for p in pipelines)
    buttons = ['<button type="button" class="filter-btn active" id="filter-all" data-filter="all" '
               'aria-pressed="true">All <span class="count">%d</span></button>' % len(pipelines)]
    for st in PIPELINE_STATUSES:
        buttons.append('<button type="button" class="filter-btn" id="filter-%s" data-filter="%s" '
                       'aria-pressed="false">%s <span class="count">%d</span></button>'
                       % (slug(st), h(st), h(st), counts.get(st, 0)))
    return ('<div class="filter" role="group" aria-label="Filter pipelines by status" id="status-filter">'
            '<span class="filter-label">Status:</span>%s</div>' % "".join(buttons))


def render_stage_table(p):
    rows = []
    for n, s in enumerate(p["stages"], 1):
        gha = cell(s["ghaJob"])
        if s["ghaStep"] is not None:
            gha += ' <span class="arrow">&rsaquo;</span> ' + cell(s["ghaStep"], code=False)
        rows.append('<tr class="stage-row" data-stage-status="%s"><td class="num">%d</td>'
                    '<td class="jstage">%s</td><td>%s</td><td>%s</td><td>%s</td><td>%s</td>'
                    '<td class="notes">%s</td></tr>'
                    % (h(s["status"]), n, h(s["jenkinsStage"]), cell(s["sharedLibStep"]), gha,
                       cell(s["uses"]), badge(s["status"]), h(s["notes"])))
    return ('<table class="stages"><thead><tr><th>#</th><th>Jenkins stage</th><th>Shared-lib step</th>'
            '<th>GHA job &rsaquo; step</th><th>Uses</th><th>Status</th><th>Notes</th></tr></thead>'
            '<tbody>%s</tbody></table>' % "".join(rows))


def render_pipeline_creds(p):
    if not p["credentials"]:
        return '<p class="muted">No credentials mapped.</p>'
    rows = "".join('<tr><td><code>%s</code></td><td><code>%s</code></td><td>%s</td></tr>'
                   % (h(c["jenkinsId"]), h(c["ghaSecret"]), badge(c["mechanism"]))
                   for c in p["credentials"])
    return ('<table class="creds"><thead><tr><th>Jenkins credential</th><th>GHA secret</th>'
            '<th>Mechanism</th></tr></thead><tbody>%s</tbody></table>' % rows)


def render_pipelines(pipelines):
    rows = []
    for p in pipelines:
        pid = slug(p["id"])
        done = sum(1 for s in p["stages"] if s["status"] in DONE_STAGE_STATUSES)
        par = p["parity"]
        rows.append(
            '<tr class="pipeline-row" id="pipeline-row-%(pid)s" data-pipeline="%(pid)s" data-status="%(st)s" '
            'tabindex="0" role="button" aria-expanded="false" aria-controls="pipeline-detail-%(pid)s" '
            'aria-label="Toggle stage mapping for %(name)s">'
            '<td><span class="chev" aria-hidden="true">&#9656;</span> <strong>%(name)s</strong></td>'
            '<td><code>%(jf)s</code></td><td>%(wf)s</td><td>%(badge)s</td>'
            '<td>%(done)d / %(total)d</td><td>Jenkins %(pj)s &middot; GHA %(pg)s</td></tr>'
            % {"pid": pid, "st": h(p["status"]), "name": h(p["id"]), "jf": h(p["jenkinsfile"]),
               "wf": cell(p["workflow"]), "badge": badge(p["status"]), "done": done,
               "total": len(p["stages"]), "pj": badge(par["jenkins"]), "pg": badge(par["gha"])})
        rows.append(
            '<tr class="pipeline-detail" id="pipeline-detail-%(pid)s" data-pipeline="%(pid)s" '
            'data-status="%(st)s" hidden><td colspan="6"><div class="detail">'
            '<h3>Stage mapping &mdash; %(name)s</h3>%(stages)s'
            '<div class="detail-cols"><div><h4>Credentials</h4>%(creds)s</div>'
            '<div><h4>Parity</h4><p>Jenkins %(pj)s &nbsp; GHA %(pg)s</p><p class="notes">%(pn)s</p></div>'
            '</div></div></td></tr>'
            % {"pid": pid, "st": h(p["status"]), "name": h(p["id"]), "stages": render_stage_table(p),
               "creds": render_pipeline_creds(p), "pj": badge(par["jenkins"]), "pg": badge(par["gha"]),
               "pn": h(par["notes"])})
    return ('<table class="pipelines" id="pipeline-table"><thead><tr><th>Pipeline</th><th>Jenkinsfile</th>'
            '<th>Workflow</th><th>Status</th><th>Stages done</th><th>Parity</th></tr></thead>'
            '<tbody>%s</tbody></table><p class="muted" id="filter-empty" hidden>'
            'No pipelines match this status.</p>' % "".join(rows))


def render_shared_library(lib):
    cards = []
    for g in group_shared_library(lib):
        c = g["canonical"]
        dups = "".join(
            '<li class="dup" data-step="%s"><code>%s</code> <span class="muted">(%s)</span> '
            '<span class="dup-tag">duplicate</span> used by %s</li>'
            % (h(d["step"]), h(d["step"]), h(d["file"]), _used_by(d["usedBy"])) for d in g["duplicates"])
        cards.append(
            '<div class="lib-card%s" id="lib-%s" data-step="%s"><div class="lib-head"><code class="step">%s</code>'
            '%s</div><div class="lib-meta"><span class="muted">%s</span></div>'
            '<div class="lib-meta">Used by %s</div><div class="lib-meta">&rarr; <code>%s</code></div>%s</div>'
            % (" has-dups" if g["duplicates"] else "", slug(c["step"]), h(c["step"]), h(c["step"]),
               ' <span class="dup-count">+%d duplicate%s</span>'
               % (len(g["duplicates"]), "" if len(g["duplicates"]) == 1 else "s") if g["duplicates"] else "",
               h(c["file"]), _used_by(c["usedBy"]), h(c["replacement"]),
               '<ul class="dups">%s</ul>' % dups if dups else ""))
    return '<div class="lib-grid" id="shared-library">%s</div>' % "".join(cards)


def _used_by(used):
    return ", ".join("<code>%s</code>" % h(u) for u in used) if used else '<span class="muted">unused</span>'


def render_credentials(pipelines):
    rows = [(p["id"], c) for p in pipelines for c in p["credentials"]]
    if not rows:
        return '<p class="muted">No credentials mapped.</p>'
    body = "".join('<tr><td>%s</td><td><code>%s</code></td><td><code>%s</code></td><td>%s</td></tr>'
                   % (h(pid), h(c["jenkinsId"]), h(c["ghaSecret"]), badge(c["mechanism"]))
                   for pid, c in rows)
    return ('<table class="creds" id="credentials-table"><thead><tr><th>Pipeline</th><th>Jenkins credential</th>'
            '<th>GHA secret</th><th>Mechanism</th></tr></thead><tbody>%s</tbody></table>' % body)


CSS = """
:root{--bg:#f6f7f9;--card:#fff;--ink:#1d2330;--muted:#6b7280;--line:#e3e6eb;--accent:#2563eb}
*{box-sizing:border-box}body{margin:0;font:14px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;background:var(--bg);color:var(--ink)}
header{background:#111827;color:#fff;padding:20px 32px}header h1{margin:0;font-size:22px}header p{margin:4px 0 0;color:#cbd5e1}
main{max-width:1280px;margin:0 auto;padding:24px 32px 48px}section{margin-bottom:28px}h2{font-size:17px;margin:0 0 12px}
h3{font-size:15px;margin:0 0 10px}h4{font-size:13px;margin:16px 0 6px;color:var(--muted);text-transform:uppercase;letter-spacing:.04em}
code{font:12px/1.4 ui-monospace,SFMono-Regular,Menlo,monospace;background:#eef1f5;padding:1px 5px;border-radius:4px}
.tiles{display:grid;grid-template-columns:repeat(4,1fr);gap:16px}.tile{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:16px}
.tile-label{color:var(--muted);font-size:12px;text-transform:uppercase;letter-spacing:.04em}.tile-value{font-size:28px;font-weight:700;margin:4px 0}.tile-sub{color:var(--muted);font-size:12px}
.card{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:16px}
table{width:100%;border-collapse:collapse}th,td{text-align:left;padding:8px 10px;border-bottom:1px solid var(--line);vertical-align:top}
th{font-size:12px;color:var(--muted);font-weight:600;text-transform:uppercase;letter-spacing:.03em}
.pipeline-row{cursor:pointer}.pipeline-row:hover,.pipeline-row:focus{background:#f0f5ff;outline:none}
.pipeline-row[aria-expanded=true] .chev{display:inline-block;transform:rotate(90deg)}.chev{display:inline-block;transition:transform .15s;color:var(--muted)}
.pipeline-detail>td{background:#fafbfc;padding:16px}.detail-cols{display:grid;grid-template-columns:2fr 1fr;gap:24px}
.stages td.num{color:var(--muted);width:28px}.stages td.jstage{font-weight:600}.notes{color:var(--muted);font-size:13px}.null{color:#9ca3af}.arrow{color:var(--muted)}
.badge{display:inline-block;padding:1px 8px;border-radius:999px;font-size:12px;font-weight:600;white-space:nowrap;background:#e5e7eb;color:#374151}
.b-migrated,.b-success{background:#dcfce7;color:#166534}.b-replaced{background:#dbeafe;color:#1e40af}.b-partial{background:#fef3c7;color:#92400e}
.b-pending,.b-not_run{background:#e5e7eb;color:#374151}.b-needs-approval,.b-manual{background:#ffedd5;color:#9a3412}.b-dropped,.b-failure{background:#fee2e2;color:#991b1b}
.b-secret{background:#ede9fe;color:#5b21b6}.b-oidc{background:#cffafe;color:#155e75}.b-github-token{background:#e0e7ff;color:#3730a3}
.filter{display:flex;gap:8px;align-items:center;margin-bottom:12px;flex-wrap:wrap}.filter-label{color:var(--muted);font-weight:600}
.filter-btn{border:1px solid var(--line);background:#fff;border-radius:999px;padding:4px 12px;cursor:pointer;font:inherit}
.filter-btn.active{background:var(--accent);border-color:var(--accent);color:#fff}.filter-btn .count{opacity:.7;margin-left:4px}
.lib-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(280px,1fr));gap:12px}
.lib-card{background:var(--card);border:1px solid var(--line);border-radius:10px;padding:12px}.lib-card.has-dups{border-left:4px solid #f59e0b}
.lib-head{display:flex;justify-content:space-between;align-items:center;margin-bottom:4px}.step{font-weight:700;font-size:13px}
.dup-count{font-size:12px;color:#92400e;font-weight:600}.lib-meta{font-size:12px;margin-top:2px}.dups{margin:8px 0 0;padding:8px 0 0 16px;border-top:1px dashed var(--line);font-size:12px}
.dup-tag{background:#fef3c7;color:#92400e;border-radius:4px;padding:0 5px;font-size:11px}.muted{color:var(--muted)}
footer{color:var(--muted);font-size:12px;text-align:center;padding:16px}
@media(max-width:900px){.tiles{grid-template-columns:repeat(2,1fr)}.detail-cols{grid-template-columns:1fr}}
"""

JS = """
(function(){
  function setExpanded(row, open){
    var detail=document.getElementById(row.getAttribute('aria-controls'));
    row.setAttribute('aria-expanded', open?'true':'false');
    if(detail){detail.hidden=!open;}
  }
  document.querySelectorAll('.pipeline-row').forEach(function(row){
    row.addEventListener('click',function(){setExpanded(row,row.getAttribute('aria-expanded')!=='true');});
    row.addEventListener('keydown',function(e){if(e.key==='Enter'||e.key===' '){e.preventDefault();row.click();}});
  });
  function applyFilter(status){
    var shown=0;
    document.querySelectorAll('.filter-btn').forEach(function(b){
      var on=b.getAttribute('data-filter')===status;b.classList.toggle('active',on);b.setAttribute('aria-pressed',on?'true':'false');
    });
    document.querySelectorAll('.pipeline-row').forEach(function(row){
      var match=status==='all'||row.getAttribute('data-status')===status;
      row.hidden=!match;if(match){shown++;}
      var detail=document.getElementById(row.getAttribute('aria-controls'));
      if(detail){detail.hidden=!match||row.getAttribute('aria-expanded')!=='true';}
    });
    document.getElementById('filter-empty').hidden=shown>0;
  }
  document.querySelectorAll('.filter-btn').forEach(function(b){
    b.addEventListener('click',function(){applyFilter(b.getAttribute('data-filter'));});
  });
  var hash=decodeURIComponent((location.hash||'').slice(1));
  var target=hash&&document.getElementById('pipeline-row-'+hash);
  if(target){setExpanded(target,true);target.scrollIntoView();}
})();
"""


def render(data):
    sm = summarize(data)
    return """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Pipeline Migration Report &mdash; Jenkins to GitHub Actions</title><style>%(css)s</style></head>
<body><header><h1>Pipeline Migration Report</h1>
<p>%(source)s &rarr; %(target)s &middot; generated <time id="generated-at">%(gen)s</time></p></header>
<main>%(tiles)s
<section aria-labelledby="h-pipelines"><h2 id="h-pipelines">Pipelines</h2><div class="card">%(filter)s%(pipelines)s</div></section>
<section aria-labelledby="h-lib"><h2 id="h-lib">Shared library consolidation</h2>
<p class="muted">Each <code>vars/*.groovy</code> step grouped under its canonical step, with the GitHub Actions replacement.</p>%(lib)s</section>
<section aria-labelledby="h-creds"><h2 id="h-creds">Credentials</h2><div class="card">%(creds)s</div></section>
</main><footer>Generated by scripts/migration-report/build_report.py from docs/migration/pipeline-map.json</footer>
<script>%(js)s</script></body></html>
""" % {"css": CSS, "js": JS, "source": h(data["source"]), "target": h(data["target"]),
       "gen": h(data["generatedAt"]), "tiles": render_tiles(sm), "filter": render_filter(data["pipelines"]),
       "pipelines": render_pipelines(data["pipelines"]), "lib": render_shared_library(data["sharedLibrary"]),
       "creds": render_credentials(data["pipelines"])}


def load(path):
    try:
        with open(path, encoding="utf-8") as fh:
            return json.load(fh)
    except FileNotFoundError:
        raise ValidationError("input file not found: %s" % path)
    except json.JSONDecodeError as exc:
        raise ValidationError("%s is not valid JSON: %s" % (path, exc))


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--input", default=str(DEFAULT_INPUT), help="pipeline-map.json (default: %(default)s)")
    parser.add_argument("--output", default=str(DEFAULT_OUTPUT), help="HTML output (default: %(default)s)")
    args = parser.parse_args(argv)
    try:
        data = load(args.input)
        warnings = validate(data)
    except ValidationError as exc:
        print("error: invalid pipeline map: %s" % exc, file=sys.stderr)
        return 2
    for w in warnings:
        print("warning: %s" % w, file=sys.stderr)
    out = Path(args.output)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(render(data), encoding="utf-8")
    sm = summarize(data)
    print("wrote %s (%d pipelines, %d/%d stages migrated, %d shared-lib files)"
          % (out, sm["pipelines"], sm["stages_migrated"], sm["stages_total"], sm["lib_files"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
