#!/usr/bin/env python3
"""Render docs/migration/pipeline-map.json as a self-contained HTML migration report."""

import argparse
import json
import sys
from html import escape
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_INPUT = REPO_ROOT / "docs" / "migration" / "pipeline-map.json"
DEFAULT_OUTPUT = REPO_ROOT / "docs" / "migration" / "index.html"

PIPELINE_STATUSES = ("migrated", "partial", "pending", "needs-approval")
STAGE_STATUSES = ("migrated", "replaced", "dropped", "manual")
CREDENTIAL_MECHANISMS = ("secret", "oidc", "github-token")
PARITY_GHA = ("success", "failure", "not_run")
FILTER_STATUSES = PIPELINE_STATUSES + tuple(s for s in STAGE_STATUSES if s not in PIPELINE_STATUSES)
MIGRATED_STAGE_STATUSES = ("migrated", "replaced")


def validate(data):
    """Return a list of contract violations (empty when valid)."""
    errors = []
    if not isinstance(data, dict):
        return ["top level must be an object"]
    for key in ("generatedAt", "source", "target", "pipelines", "sharedLibrary"):
        if key not in data:
            errors.append(f"missing top-level field '{key}'")
    for i, p in enumerate(data.get("pipelines") or []):
        where = f"pipelines[{p.get('id', i)}]"
        for key in ("id", "jenkinsfile", "workflow", "status", "stages", "credentials", "parity"):
            if key not in p:
                errors.append(f"{where}: missing '{key}'")
        if p.get("status") not in PIPELINE_STATUSES:
            errors.append(f"{where}: invalid status {p.get('status')!r}")
        for j, s in enumerate(p.get("stages") or []):
            for key in ("jenkinsStage", "sharedLibStep", "ghaJob", "ghaStep", "uses", "status", "notes"):
                if key not in s:
                    errors.append(f"{where}.stages[{j}]: missing '{key}'")
            if s.get("status") not in STAGE_STATUSES:
                errors.append(f"{where}.stages[{j}]: invalid status {s.get('status')!r}")
        for j, c in enumerate(p.get("credentials") or []):
            if c.get("mechanism") not in CREDENTIAL_MECHANISMS:
                errors.append(f"{where}.credentials[{j}]: invalid mechanism {c.get('mechanism')!r}")
        parity = p.get("parity") or {}
        if parity.get("gha") not in PARITY_GHA:
            errors.append(f"{where}.parity.gha: invalid value {parity.get('gha')!r}")
    steps = {e.get("step") for e in data.get("sharedLibrary") or []}
    for i, e in enumerate(data.get("sharedLibrary") or []):
        for key in ("step", "file", "usedBy", "replacement", "duplicateOf"):
            if key not in e:
                errors.append(f"sharedLibrary[{i}]: missing '{key}'")
        dup = e.get("duplicateOf")
        if dup is not None and dup not in steps:
            errors.append(f"sharedLibrary[{e.get('step', i)}]: duplicateOf {dup!r} is not a known step")
    return errors


def summarize(data):
    pipelines = data.get("pipelines") or []
    stages = [s for p in pipelines for s in p.get("stages") or []]
    lib = data.get("sharedLibrary") or []
    creds = {}
    for p in pipelines:
        for c in p.get("credentials") or []:
            creds[(c.get("jenkinsId"), c.get("ghaSecret"), c.get("mechanism"))] = c
    mechanisms = [c.get("mechanism") for c in creds.values()]
    return {
        "pipelines": len(pipelines),
        "pipelinesMigrated": sum(1 for p in pipelines if p.get("status") == "migrated"),
        "stages": len(stages),
        "stagesMigrated": sum(1 for s in stages if s.get("status") in MIGRATED_STAGE_STATUSES),
        "libSteps": len(lib),
        "libReplacements": len({e["replacement"] for e in lib if e.get("replacement")}),
        "libDuplicates": sum(1 for e in lib if e.get("duplicateOf")),
        "libRetired": sum(1 for e in lib if not e.get("replacement")),
        "credentials": len(creds),
        "credentialsSecretOidc": sum(1 for m in mechanisms if m in ("secret", "oidc")),
        "credentialsGithubToken": sum(1 for m in mechanisms if m == "github-token"),
    }


def group_shared_library(entries):
    """Group shared-library steps under their canonical step; returns (groups, standalone)."""
    by_step = {e.get("step"): e for e in entries}
    children = {}
    for e in entries:
        dup = e.get("duplicateOf")
        if dup:
            children.setdefault(dup, []).append(e)
    groups, standalone = [], []
    for e in entries:
        if e.get("duplicateOf"):
            continue
        if e.get("step") in children:
            groups.append((e, children[e.get("step")]))
        else:
            standalone.append(e)
    for dup, kids in children.items():
        if dup not in by_step:
            groups.append(({"step": dup, "file": None, "usedBy": [], "replacement": None, "duplicateOf": None}, kids))
    return groups, standalone


def _t(value, empty="—"):
    if value is None or value == "":
        return f'<span class="muted">{empty}</span>'
    return escape(str(value))


def _code(value, empty="—"):
    if value is None or value == "":
        return f'<span class="muted">{empty}</span>'
    return f"<code>{escape(str(value))}</code>"


def _badge(status):
    s = escape(str(status))
    return f'<span class="badge badge-{s}" data-status="{s}">{s}</span>'


def _tile(tile_id, value, label, sub):
    return (
        f'<div class="tile" data-tile="{tile_id}"><div class="tile-value">{value}</div>'
        f'<div class="tile-label">{label}</div><div class="tile-sub">{sub}</div></div>'
    )


def render_tiles(summary):
    s = summary
    return "".join([
        _tile("pipelines", s["pipelines"], "Pipelines",
              f'{s["pipelinesMigrated"]} fully migrated'),
        _tile("stages-migrated", f'{s["stagesMigrated"]}<small> / {s["stages"]}</small>',
              "Stages migrated", "migrated or replaced by a GHA step"),
        _tile("shared-lib", f'{s["libSteps"]}<small> → {s["libReplacements"]}</small>',
              "Shared-lib steps consolidated",
              f'{s["libDuplicates"]} duplicates merged, {s["libRetired"]} retired'),
        _tile("credentials", f'{s["credentialsSecretOidc"]}<small> / {s["credentials"]}</small>',
              "Credentials moved to secrets/OIDC",
              f'{s["credentialsGithubToken"]} replaced by GITHUB_TOKEN'),
    ])


def render_stage_table(pipeline):
    stages = pipeline.get("stages") or []
    if not stages:
        return '<p class="empty">No stage mapping yet.</p>'
    rows = []
    for i, s in enumerate(stages, 1):
        job, step = s.get("ghaJob"), s.get("ghaStep")
        gha = f'{_code(job)}<span class="arrow">/</span>{_t(step)}' if job or step else _t(None, "not mapped")
        rows.append(
            f'<tr class="stage-row" data-stage="{escape(str(s.get("jenkinsStage", "")))}" '
            f'data-status="{escape(str(s.get("status", "")))}">'
            f'<td class="num">{i}</td>'
            f'<td>{_t(s.get("jenkinsStage"))}</td>'
            f'<td>{_code(s.get("sharedLibStep"), "built-in")}</td>'
            f'<td>{gha}</td>'
            f'<td>{_code(s.get("uses"), "inline run")}</td>'
            f'<td>{_badge(s.get("status"))}</td>'
            f'<td class="notes">{_t(s.get("notes"), "")}</td></tr>'
        )
    return (
        '<table class="stages"><thead><tr><th>#</th><th>Jenkins stage</th><th>Shared-lib step</th>'
        '<th>GHA job / step</th><th>Uses</th><th>Status</th><th>Notes</th></tr></thead>'
        f'<tbody>{"".join(rows)}</tbody></table>'
    )


def render_credentials(pipeline):
    creds = pipeline.get("credentials") or []
    if not creds:
        return ""
    items = "".join(
        f'<li data-mechanism="{escape(str(c.get("mechanism", "")))}">{_code(c.get("jenkinsId"))}'
        f'<span class="arrow">→</span>{_code(c.get("ghaSecret"))} '
        f'<span class="mech">{_t(c.get("mechanism"))}</span></li>'
        for c in creds
    )
    return f'<div class="creds"><h4>Credentials</h4><ul>{items}</ul></div>'


def render_pipelines(data):
    rows = []
    for p in data.get("pipelines") or []:
        pid = escape(str(p.get("id", "")))
        stages = p.get("stages") or []
        stage_statuses = " ".join(sorted({escape(str(s.get("status"))) for s in stages}))
        done = sum(1 for s in stages if s.get("status") in MIGRATED_STAGE_STATUSES)
        parity = p.get("parity") or {}
        parity_notes = f'<div class="parity-notes">{_t(parity.get("notes"), "")}</div>' if parity.get("notes") else ""
        rows.append(
            f'<tr class="pipeline-row" id="pipeline-{pid}" data-pipeline-id="{pid}" '
            f'data-status="{escape(str(p.get("status", "")))}" data-stage-statuses="{stage_statuses}" '
            f'tabindex="0" role="button" aria-expanded="false" aria-controls="stages-{pid}">'
            f'<td><span class="chevron" aria-hidden="true">▸</span><strong>{pid}</strong></td>'
            f'<td>{_code(p.get("jenkinsfile"))}</td>'
            f'<td>{_code(p.get("workflow"), "not created")}</td>'
            f'<td>{_badge(p.get("status"))}</td>'
            f'<td class="num">{done} / {len(stages)}</td>'
            f'<td>Jenkins {_t(parity.get("jenkins"))} · GHA {_t(parity.get("gha"))}</td></tr>'
            f'<tr class="stage-detail" id="stages-{pid}" data-pipeline-id="{pid}" hidden>'
            f'<td colspan="6">{render_stage_table(p)}{render_credentials(p)}{parity_notes}</td></tr>'
        )
    return (
        '<table class="pipelines"><thead><tr><th>Pipeline</th><th>Jenkinsfile</th><th>Workflow</th>'
        '<th>Status</th><th>Stages migrated</th><th>Parity</th></tr></thead>'
        f'<tbody>{"".join(rows)}</tbody></table>'
    )


def _lib_item(e, role):
    used = e.get("usedBy") or []
    used_html = "used by " + ", ".join(_code(u) for u in used) if used else "unused"
    tag = {"canonical": "keep", "duplicate": "duplicate"}.get(role, "")
    retired = '' if e.get("replacement") else '<span class="tag tag-retired">retired</span>'
    return (
        f'<li class="lib-step lib-{role}" data-step="{escape(str(e.get("step", "")))}" data-role="{role}">'
        f'<div class="lib-head"><code class="step">{escape(str(e.get("step", "")))}</code>'
        f'{f"<span class=tag>{tag}</span>" if tag else ""}{retired}</div>'
        f'<div class="lib-meta">{_code(e.get("file"), "missing file")} · {used_html}</div>'
        f'<div class="lib-meta">→ {_code(e.get("replacement"), "no replacement")}</div></li>'
    )


def render_shared_library(data):
    groups, standalone = group_shared_library(data.get("sharedLibrary") or [])
    cards = []
    for canonical, dups in groups:
        cid = escape(str(canonical.get("step", "")))
        items = _lib_item(canonical, "canonical") + "".join(_lib_item(d, "duplicate") for d in dups)
        cards.append(
            f'<div class="lib-group" data-group="{cid}"><h4>{cid} <span class="muted">'
            f'+{len(dups)} duplicate{"s" if len(dups) != 1 else ""}</span></h4><ul>{items}</ul></div>'
        )
    single = "".join(_lib_item(e, "standalone") for e in standalone)
    return (
        f'<h3>Duplicate groups</h3><div class="lib-groups">{"".join(cards) or "<p class=empty>None.</p>"}</div>'
        f'<h3>Standalone steps</h3><ul class="lib-standalone">{single}</ul>'
    )


def render_filters():
    chips = ['<button type="button" class="filter-chip active" data-filter="all" aria-pressed="true">All</button>']
    chips += [
        f'<button type="button" class="filter-chip" data-filter="{s}" aria-pressed="false">{s}</button>'
        for s in FILTER_STATUSES
    ]
    return f'<div class="filters" role="toolbar" aria-label="Status filter">{"".join(chips)}</div>'


CSS = """
:root{--bg:#f6f7f9;--card:#fff;--text:#1d2330;--muted:#6b7385;--line:#e3e6ec;--accent:#2563eb}
*{box-sizing:border-box}body{margin:0;font:14px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;background:var(--bg);color:var(--text)}
main{max-width:1200px;margin:0 auto;padding:32px 24px 64px}
h1{margin:0 0 4px;font-size:24px}h2{font-size:17px;margin:0 0 12px}h3{font-size:14px;margin:16px 0 8px;color:var(--muted);text-transform:uppercase;letter-spacing:.04em}h4{margin:0 0 8px;font-size:14px}
.sub{color:var(--muted);margin:0 0 24px}
.tiles{display:grid;grid-template-columns:repeat(4,1fr);gap:16px;margin-bottom:24px}
.tile,.panel{background:var(--card);border:1px solid var(--line);border-radius:10px}
.tile{padding:16px}.tile-value{font-size:28px;font-weight:700}.tile-value small{font-size:16px;color:var(--muted);font-weight:500}
.tile-label{font-weight:600}.tile-sub{color:var(--muted);font-size:12px}
.panel{padding:20px;margin-bottom:24px}
.filters{display:flex;flex-wrap:wrap;gap:6px;margin-bottom:12px}
.filter-chip{border:1px solid var(--line);background:#fff;border-radius:999px;padding:4px 12px;cursor:pointer;font:inherit;font-size:12px}
.filter-chip.active{background:var(--accent);border-color:var(--accent);color:#fff}
table{width:100%;border-collapse:collapse}th,td{text-align:left;padding:8px 10px;border-bottom:1px solid var(--line);vertical-align:top}
th{font-size:12px;color:var(--muted);font-weight:600}
.pipeline-row{cursor:pointer}.pipeline-row:hover{background:#f1f5ff}.pipeline-row:focus{outline:2px solid var(--accent);outline-offset:-2px}
.chevron{display:inline-block;width:16px;transition:transform .15s}.pipeline-row[aria-expanded=true] .chevron{transform:rotate(90deg)}
.stage-detail>td{background:#fafbfc;padding:12px 16px 16px}
table.stages{background:#fff;border:1px solid var(--line);border-radius:8px}table.stages td{font-size:13px}
.num{color:var(--muted);white-space:nowrap}.notes{color:var(--muted);max-width:280px;overflow-wrap:anywhere}
.arrow{color:var(--muted);margin:0 6px}.muted{color:var(--muted)}.empty{color:var(--muted);font-style:italic}
code{font:12px ui-monospace,SFMono-Regular,Menlo,monospace;background:#f1f3f6;padding:1px 5px;border-radius:4px}
.badge{display:inline-block;padding:1px 8px;border-radius:999px;font-size:12px;font-weight:600;white-space:nowrap}
.badge-migrated{background:#dcfce7;color:#166534}.badge-replaced{background:#dbeafe;color:#1e40af}
.badge-partial{background:#fef3c7;color:#92400e}.badge-manual{background:#ffedd5;color:#9a3412}
.badge-pending{background:#e5e7eb;color:#374151}.badge-dropped{background:#f3f4f6;color:#6b7280;text-decoration:line-through}
.badge-needs-approval{background:#fee2e2;color:#991b1b}
.creds{margin-top:12px}.creds ul{list-style:none;margin:0;padding:0;display:flex;flex-wrap:wrap;gap:8px 20px}.mech{color:var(--muted);font-size:12px}
.parity-notes{margin-top:8px;color:var(--muted);font-size:12px}
.lib-groups{display:grid;grid-template-columns:repeat(auto-fill,minmax(260px,1fr));gap:12px}
.lib-group{border:1px solid var(--line);border-radius:8px;padding:12px}
.lib-group ul,.lib-standalone{list-style:none;margin:0;padding:0}
.lib-standalone{display:grid;grid-template-columns:repeat(auto-fill,minmax(260px,1fr));gap:8px 12px}
.lib-step{padding:6px 0}.lib-group .lib-duplicate{border-top:1px dashed var(--line);opacity:.8}
.lib-head{display:flex;gap:6px;align-items:center}.step{font-weight:600}.lib-meta{color:var(--muted);font-size:12px}
.tag{font-size:11px;padding:0 6px;border-radius:4px;background:#e0e7ff;color:#3730a3}.lib-duplicate .tag{background:#fde68a;color:#78350f}
.tag-retired{background:#f3f4f6!important;color:#6b7280!important}
footer{color:var(--muted);font-size:12px}
@media(max-width:800px){.tiles{grid-template-columns:repeat(2,1fr)}}
"""

JS = """
(function(){
  function toggle(row, open){
    var detail = document.getElementById('stages-' + row.dataset.pipelineId);
    if (!detail) return;
    if (open === undefined) open = detail.hidden;
    detail.hidden = !open;
    row.setAttribute('aria-expanded', String(open));
  }
  var rows = document.querySelectorAll('.pipeline-row');
  rows.forEach(function(row){
    row.addEventListener('click', function(){ toggle(row); });
    row.addEventListener('keydown', function(e){
      if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); toggle(row); }
    });
  });
  function applyFilter(status){
    document.querySelectorAll('.filter-chip').forEach(function(c){
      var on = c.dataset.filter === status;
      c.classList.toggle('active', on); c.setAttribute('aria-pressed', String(on));
    });
    rows.forEach(function(row){
      var detail = document.getElementById('stages-' + row.dataset.pipelineId);
      var own = row.dataset.status === status;
      var stageHit = (' ' + row.dataset.stageStatuses + ' ').indexOf(' ' + status + ' ') !== -1;
      var show = status === 'all' || own || stageHit;
      row.hidden = !show;
      if (detail) {
        detail.querySelectorAll('.stage-row').forEach(function(s){
          s.hidden = !(status === 'all' || own || s.dataset.status === status);
        });
        if (!show) { detail.hidden = true; row.setAttribute('aria-expanded', 'false'); }
        else if (stageHit && !own) toggle(row, true);
      }
    });
    var visible = Array.prototype.some.call(rows, function(r){ return !r.hidden; });
    document.getElementById('no-match').hidden = visible;
  }
  document.querySelectorAll('.filter-chip').forEach(function(c){
    c.addEventListener('click', function(){ applyFilter(c.dataset.filter); });
  });
  var hash = decodeURIComponent(location.hash.slice(1));
  rows.forEach(function(row){ if (row.dataset.pipelineId === hash) toggle(row, true); });
})();
"""


def build_html(data, source_label="docs/migration/pipeline-map.json"):
    summary = summarize(data)
    meta = (
        f'{_t(data.get("source"))} → {_t(data.get("target"))} · generated {_t(data.get("generatedAt"))}'
    )
    return f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Pipeline Migration Report</title>
<style>{CSS}</style>
</head>
<body>
<main>
<h1>Pipeline Migration Report</h1>
<p class="sub">{meta}</p>
<section class="tiles" id="summary">{render_tiles(summary)}</section>
<section class="panel" id="pipelines">
<h2>Pipelines</h2>
{render_filters()}
{render_pipelines(data)}
<p class="empty" id="no-match" hidden>No pipelines or stages match this status.</p>
</section>
<section class="panel" id="shared-library">
<h2>Jenkins shared library (vars/)</h2>
{render_shared_library(data)}
</section>
<footer>Generated by scripts/migration-report/build_report.py from {escape(source_label)}.</footer>
</main>
<script>{JS}</script>
</body>
</html>
"""


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, default=DEFAULT_INPUT, help="pipeline-map JSON (default: %(default)s)")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT, help="HTML report path (default: %(default)s)")
    args = parser.parse_args(argv)

    try:
        data = json.loads(args.input.read_text(encoding="utf-8"))
    except FileNotFoundError:
        print(f"error: input not found: {args.input}", file=sys.stderr)
        return 2
    except json.JSONDecodeError as exc:
        print(f"error: invalid JSON in {args.input}: {exc}", file=sys.stderr)
        return 2

    errors = validate(data)
    if errors:
        for e in errors:
            print(f"error: {e}", file=sys.stderr)
        return 1

    args.output.parent.mkdir(parents=True, exist_ok=True)
    try:
        label = args.input.resolve().relative_to(REPO_ROOT).as_posix()
    except ValueError:
        label = args.input.name
    args.output.write_text(build_html(data, label), encoding="utf-8")
    print(f"wrote {args.output}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
