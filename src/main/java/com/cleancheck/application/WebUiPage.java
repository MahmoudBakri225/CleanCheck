package com.cleancheck.application;

import com.cleancheck.report.ReportFormat;

import java.nio.file.Path;

/**
 * Renders the upgraded CleanCheck Web Console ({@code GET /}) with live server health,
 * Bearer authentication controls, interactive analysis/history/baseline workflows,
 * and a dark JSON response inspector — with zero external CDN dependencies.
 */
final class WebUiPage {

    private WebUiPage() {
    }

    static String renderHome(Path project, String query, boolean invalidProject, String rawInput) {
        String notice = invalidProject
                ? "<div class=\"notice-error\">That folder was not found. Enter the full path of an existing Java project directory.</div>"
                : "";
        String escapedProject = ReportFormat.escapeHtml(project.toString());
        String escapedInput = ReportFormat.escapeHtml(rawInput);
        String escapedQuery = ReportFormat.escapeHtml(query);

        return TEMPLATE
                .replace("{{PROJECT}}", escapedProject)
                .replace("{{QUERY}}", escapedQuery)
                .replace("{{NOTICE}}", notice)
                .replace("{{INPUT}}", escapedInput);
    }

    private static final String TEMPLATE = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1"/>
            <title>CleanCheck Web</title>
            <style>
            :root{
              --bg:#F4F7FE;--card:#FFFFFF;--ink:#0F172A;--muted:#64748B;--border:#E2E8F0;
              --primary:#2563EB;--primary-dark:#1D4ED8;--nav:#0F172A;--code-bg:#0F172A;
              --ok:#059669;--ok-bg:#ECFDF5;--warn:#D97706;--warn-bg:#FFFBEB;
              --err:#DC2626;--err-bg:#FEF2F2;--info:#2563EB;--info-bg:#EFF6FF;
            }
            *{box-sizing:border-box}
            body{font-family:'Segoe UI',system-ui,-apple-system,sans-serif;margin:0;background:var(--bg);color:var(--ink);line-height:1.5}
            header{background:var(--nav);color:#fff;padding:18px 28px;border-bottom:1px solid #1E293B}
            .hdr-inner{max-width:1240px;margin:0 auto;display:flex;align-items:center;justify-content:space-between;gap:16px;flex-wrap:wrap}
            .brand h1{margin:0;font-size:22px;font-weight:700;letter-spacing:-0.01em}
            .brand p{margin:2px 0 0;color:#94A3B8;font-size:13px}
            .hdr-actions{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
            .pill{display:inline-flex;align-items:center;gap:6px;padding:5px 12px;border-radius:999px;font-size:12px;font-weight:700;background:#1E293B;color:#E2E8F0}
            .pill.up{background:rgba(16,185,129,.18);color:#34D399}
            .pill.down{background:rgba(239,68,68,.2);color:#FCA5A5}
            .pill.auth-on{background:rgba(37,99,235,.25);color:#93C5FD}
            main{max-width:1240px;margin:22px auto 40px;padding:0 18px;display:grid;grid-template-columns:1fr;gap:16px}
            .grid-2{display:grid;grid-template-columns:repeat(auto-fit,minmax(360px,1fr));gap:16px}
            .card{background:var(--card);border:1px solid var(--border);border-radius:16px;padding:20px;box-shadow:0 6px 20px rgba(15,23,42,.05)}
            .card h2{margin:0 0 10px;font-size:17px;display:flex;align-items:center;justify-content:space-between;gap:8px;flex-wrap:wrap}
            .card h3{margin:14px 0 8px;font-size:14px;color:var(--muted);text-transform:uppercase;letter-spacing:.04em}
            .muted{color:var(--muted);font-size:13px;margin:6px 0}
            code{background:#E2E8F0;color:#0F172A;padding:2px 7px;border-radius:6px;font-family:Consolas,'Cascadia Mono',monospace;font-size:12.5px}
            .path-box{display:block;background:#F8FAFC;border:1px solid var(--border);padding:10px 12px;border-radius:10px;word-break:break-all;margin:8px 0 14px}
            .row{display:flex;gap:8px;flex-wrap:wrap;align-items:center}
            .field-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(145px,1fr));gap:8px;margin-bottom:10px}
            label.lbl{display:block;font-size:12px;font-weight:600;color:var(--muted);margin-bottom:4px}
            input[type=text],input[type=password],input[type=number],select{width:100%;padding:9px 11px;border:1px solid #CBD5E1;border-radius:10px;font-size:14px;background:#fff;color:var(--ink)}
            input:focus,select:focus{outline:2px solid rgba(37,99,235,.25);border-color:var(--primary)}
            a.btn,button{display:inline-flex;align-items:center;justify-content:center;gap:6px;background:var(--primary);color:#fff;text-decoration:none;border:0;padding:9px 15px;border-radius:10px;font-weight:600;font-size:13.5px;cursor:pointer;transition:background .15s}
            a.btn:hover,button:hover{background:var(--primary-dark)}
            button.secondary,a.btn.secondary{background:#F1F5F9;color:#0F172A;border:1px solid #CBD5E1}
            button.secondary:hover,a.btn.secondary:hover{background:#E2E8F0}
            button.success{background:var(--ok)}
            button.success:hover{background:#047857}
            button.danger{background:var(--err)}
            button.danger:hover{background:#B91C1C}
            button:disabled{opacity:.5;cursor:not-allowed}
            .notice-error{background:var(--err-bg);color:var(--err);border:1px solid #FECACA;padding:10px 12px;border-radius:10px;font-weight:600;font-size:13px;margin-bottom:10px}
            .notice-info{background:var(--info-bg);color:var(--info);border:1px solid #BFDBFE;padding:10px 12px;border-radius:10px;font-size:13px;margin-top:10px}
            .kpis{display:grid;grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:10px;margin:12px 0}
            .kpi{background:#F8FAFC;border:1px solid var(--border);border-radius:12px;padding:12px}
            .kpi .k-lbl{font-size:11px;font-weight:700;text-transform:uppercase;color:var(--muted)}
            .kpi .k-val{font-size:24px;font-weight:800;margin-top:2px}
            .badge{display:inline-block;padding:2px 8px;border-radius:999px;font-size:11px;font-weight:700}
            .sev-CRITICAL{background:var(--err-bg);color:var(--err)}
            .sev-WARNING{background:var(--warn-bg);color:var(--warn)}
            .sev-INFO{background:var(--info-bg);color:var(--info)}
            .m-GET{background:#DCFCE7;color:#166534}.m-POST{background:#DBEAFE;color:#1E40AF}
            .m-PUT{background:#FEF3C7;color:#92400E}.m-PATCH{background:#F3E8FF;color:#6B21A8}
            .m-DELETE{background:#FEE2E2;color:#991B1B}
            .table-wrap{max-height:320px;overflow:auto;border:1px solid var(--border);border-radius:12px;margin-top:10px}
            table{width:100%;border-collapse:collapse;font-size:13px}
            th,td{padding:8px 10px;border-bottom:1px solid var(--border);text-align:left;vertical-align:top}
            th{background:#F8FAFC;font-size:11.5px;text-transform:uppercase;color:var(--muted);position:sticky;top:0}
            tr.clickable:hover{background:#F8FAFC;cursor:pointer}
            pre.json{background:var(--code-bg);color:#E2E8F0;padding:14px;border-radius:12px;overflow:auto;max-height:360px;font-family:Consolas,'Cascadia Mono',monospace;font-size:12.5px;margin:8px 0 0;white-space:pre-wrap;word-break:break-word}
            .hidden{display:none}
            </style>
            </head>
            <body data-query="{{QUERY}}">
            <header>
              <div class="hdr-inner">
                <div class="brand">
                  <h1>CleanCheck Web UI</h1>
                  <p>Local Web Console &amp; Authenticated REST API Workspace</p>
                </div>
                <div class="hdr-actions">
                  <span id="healthPill" class="pill">Checking API...</span>
                  <span id="authPill" class="pill">Signed out</span>
                  <a class="btn secondary" href="/api/v1/openapi.json">OpenAPI JSON</a>
                  <a class="btn" href="/dashboard{{QUERY}}">HTML report</a>
                </div>
              </div>
            </header>

            <main>
              <div class="grid-2">
                <section class="card">
                  <h2>Project Workspace</h2>
                  <p class="muted">Active Java project directory analyzed by the server:</p>
                  <code class="path-box">{{PROJECT}}</code>
                  {{NOTICE}}
                  <form method="get" action="/" class="row" style="margin-bottom:12px">
                    <input type="text" name="project" value="{{INPUT}}" placeholder="D:\\Projects\\MyApp" aria-label="Project folder" style="flex:1;min-width:220px"/>
                    <button type="submit">Select project</button>
                  </form>
                  <div class="row">
                    <a class="btn" href="/dashboard{{QUERY}}">Open HTML report</a>
                    <a class="btn secondary" href="/api/v1/scan{{QUERY}}" title="Direct API endpoint (requires Bearer token)">JSON analysis</a>
                  </div>
                  <p class="muted">Note: protected <code>/api/v1/*</code> endpoints require a Bearer token below; use the buttons in the console after signing in.</p>
                </section>

                <section class="card">
                  <h2>API Authentication <span id="sessionExpiry" class="muted"></span></h2>
                  <p class="muted">Configured via <code>CLEANCHECK_API_USERNAME</code> &amp; <code>CLEANCHECK_API_PASSWORD</code> (12+ chars).</p>
                  <div class="field-grid">
                    <div>
                      <label class="lbl" for="authUser">Username</label>
                      <input id="authUser" type="text" autocomplete="username" placeholder="cleancheck"/>
                    </div>
                    <div>
                      <label class="lbl" for="authPass">Password</label>
                      <input id="authPass" type="password" autocomplete="current-password" placeholder="12+ characters"/>
                    </div>
                  </div>
                  <div class="row">
                    <button type="button" id="btnLogin">Sign In</button>
                    <button type="button" id="btnMe" class="secondary" disabled>Who Am I</button>
                    <button type="button" id="btnLogout" class="danger" disabled>Logout</button>
                    <button type="button" id="btnCopyToken" class="secondary" disabled>Copy Bearer Token</button>
                  </div>
                  <div id="authNotice" class="notice-info hidden"></div>
                </section>
              </div>

              <section class="card">
                <h2>Live Code Analysis &amp; Security Overview</h2>
                <div class="row">
                  <button type="button" id="btnAnalyze" disabled>Analyze Project (Read-Only)</button>
                  <button type="button" id="btnCreateScan" class="success" disabled>Save New Scan to SQLite</button>
                </div>
                <div id="kpiRow" class="kpis hidden">
                  <div class="kpi"><div class="k-lbl">Quality Score</div><div id="kScore" class="k-val">-</div></div>
                  <div class="kpi"><div class="k-lbl">Rating</div><div id="kRating" class="k-val">-</div></div>
                  <div class="kpi"><div class="k-lbl">Security Grade</div><div id="kSec" class="k-val">-</div></div>
                  <div class="kpi"><div class="k-lbl">Files</div><div id="kFiles" class="k-val">-</div></div>
                  <div class="kpi"><div class="k-lbl">Total Issues</div><div id="kIssues" class="k-val">-</div></div>
                  <div class="kpi"><div class="k-lbl">Critical / Warn</div><div id="kCritWarn" class="k-val">-</div></div>
                </div>
                <div id="issuesPanel" class="hidden">
                  <div class="row" style="margin-top:8px">
                    <select id="sevFilter" style="width:160px">
                      <option value="ALL">All Severities</option>
                      <option value="CRITICAL">CRITICAL</option>
                      <option value="WARNING">WARNING</option>
                      <option value="INFO">INFO</option>
                    </select>
                    <input id="issueSearch" type="text" placeholder="Filter issues by file, rule, or message..." style="flex:1;min-width:220px"/>
                  </div>
                  <div class="table-wrap">
                    <table>
                      <thead><tr><th>Severity</th><th>Rule</th><th>File</th><th>Line</th><th>Message</th></tr></thead>
                      <tbody id="issuesBody"></tbody>
                    </table>
                  </div>
                </div>
              </section>

              <div class="grid-2">
                <section class="card">
                  <h2>Saved Scans, Baselines &amp; Comparison</h2>
                  <div class="field-grid">
                    <div>
                      <label class="lbl" for="inProjectId">Project ID</label>
                      <input id="inProjectId" type="number" min="1" placeholder="1"/>
                    </div>
                    <div>
                      <label class="lbl" for="inBaselineId">Baseline Scan ID</label>
                      <input id="inBaselineId" type="number" min="1" placeholder="1"/>
                    </div>
                    <div>
                      <label class="lbl" for="inScanId">Current Scan ID</label>
                      <input id="inScanId" type="number" min="1" placeholder="2"/>
                    </div>
                  </div>
                  <div class="row" style="margin-bottom:8px">
                    <button type="button" id="btnGetScan" class="secondary" disabled>Get Scan</button>
                    <button type="button" id="btnHistory" class="secondary" disabled>Project History</button>
                    <button type="button" id="btnCompare" disabled>Compare Scans</button>
                  </div>
                  <div class="row">
                    <button type="button" id="btnGetBase" class="secondary" disabled>Get Baseline</button>
                    <button type="button" id="btnPutBase" class="secondary" disabled>Set Baseline (PUT)</button>
                    <button type="button" id="btnPatchBase" class="secondary" disabled>Update Baseline (PATCH)</button>
                    <button type="button" id="btnDelBase" class="danger" disabled>Clear Baseline</button>
                  </div>
                  <div id="historyWrap" class="table-wrap hidden">
                    <table>
                      <thead><tr><th>Scan ID</th><th>Date</th><th>Score</th><th>Issues</th><th>Critical</th></tr></thead>
                      <tbody id="historyBody"></tbody>
                    </table>
                  </div>
                </section>

                <section class="card">
                  <h2>API Response Inspector
                    <span id="respMeta" class="muted">No request sent yet</span>
                  </h2>
                  <div class="row">
                    <button type="button" id="btnCopyJson" class="secondary">Copy Response</button>
                    <button type="button" id="btnClearJson" class="secondary">Clear</button>
                  </div>
                  <pre id="respJson" class="json">{
              "hint": "Sign in above, then click Analyze Project, Save New Scan, or any history/baseline action."
            }</pre>
                </section>
              </div>

              <div class="grid-2">
                <section class="card">
                  <h2>REST API Endpoints</h2>
                  <div class="table-wrap" style="max-height:none">
                    <table>
                      <thead><tr><th>Method</th><th>Endpoint</th><th>Auth</th><th>Purpose</th></tr></thead>
                      <tbody>
                        <tr><td><span class="badge m-GET">GET</span></td><td><code>/api/v1/health</code></td><td>Public</td><td>Server status check</td></tr>
                        <tr><td><span class="badge m-GET">GET</span></td><td><code>/api/v1/openapi.json</code></td><td>Public</td><td>OpenAPI 3.0.3 schema</td></tr>
                        <tr><td><span class="badge m-POST">POST</span></td><td><code>/api/v1/auth/login</code></td><td>Public</td><td>Issue Bearer token (15m)</td></tr>
                        <tr><td><span class="badge m-GET">GET</span></td><td><code>/api/v1/auth/me</code></td><td>Bearer</td><td>Current signed-in user</td></tr>
                        <tr><td><span class="badge m-POST">POST</span></td><td><code>/api/v1/auth/logout</code></td><td>Bearer</td><td>Revoke active token</td></tr>
                        <tr><td><span class="badge m-GET">GET</span></td><td><code>/api/v1/scan</code></td><td>Bearer</td><td>Read-only JSON analysis</td></tr>
                        <tr><td><span class="badge m-POST">POST</span></td><td><code>/api/v1/scans</code></td><td>Bearer</td><td>Analyze &amp; persist scan</td></tr>
                        <tr><td><span class="badge m-GET">GET</span></td><td><code>/api/v1/scans/{scanId}</code></td><td>Bearer</td><td>Get saved scan + issues</td></tr>
                        <tr><td><span class="badge m-GET">GET</span></td><td><code>/api/v1/projects/{id}/scans</code></td><td>Bearer</td><td>Project scan history</td></tr>
                        <tr><td><span class="badge m-GET">GET</span> <span class="badge m-PUT">PUT</span> <span class="badge m-PATCH">PATCH</span> <span class="badge m-DELETE">DELETE</span></td><td><code>/api/v1/projects/{id}/baseline</code></td><td>Bearer</td><td>Manage project baseline</td></tr>
                        <tr><td><span class="badge m-GET">GET</span></td><td><code>/api/v1/scans/compare/{prev}/{curr}</code></td><td>Bearer</td><td>Compare two saved scans</td></tr>
                      </tbody>
                    </table>
                  </div>
                </section>

                <section class="card">
                  <h2>How to Run</h2>
                  <p class="muted">Run from double-clicking <code>start-server.bat</code>, Maven, or the shaded JAR:</p>
                  <pre class="json">java -jar dist/cleancheck-1.0.0-all-platforms.jar web . 8080</pre>
                  <pre class="json">mvnw.cmd compile exec:java -Dexec.mainClass=com.cleancheck.application.WebServer "-Dexec.args=. 8080"</pre>
                  <p class="muted" style="margin-top:10px">First argument is the default project folder; second is the port (bound strictly to <code>127.0.0.1</code>).</p>
                </section>
              </div>
            </main>

            <script>
            (() => {
              let accessToken = null;
              let lastIssues = [];
              const q = document.body.dataset.query || '';
              const $ = (id) => document.getElementById(id);

              const authButtons = ['btnMe','btnLogout','btnCopyToken','btnAnalyze','btnCreateScan',
                'btnGetScan','btnHistory','btnCompare','btnGetBase','btnPutBase','btnPatchBase','btnDelBase'];

              function setSignedIn(user, expiresIn) {
                const pill = $('authPill');
                if (accessToken) {
                  pill.textContent = 'Signed in: ' + user;
                  pill.className = 'pill auth-on';
                  $('sessionExpiry').textContent = expiresIn ? 'TTL ' + expiresIn + 's' : '';
                } else {
                  pill.textContent = 'Signed out';
                  pill.className = 'pill';
                  $('sessionExpiry').textContent = '';
                }
                authButtons.forEach((id) => { $(id).disabled = !accessToken; });
              }

              function showAuthNotice(msg, isError) {
                const box = $('authNotice');
                box.textContent = msg;
                box.className = isError ? 'notice-error' : 'notice-info';
              }

              async function api(method, path, body, useAuth = true) {
                const headers = {};
                if (useAuth && accessToken) headers['Authorization'] = 'Bearer ' + accessToken;
                if (body !== undefined) headers['Content-Type'] = 'application/json';
                const t0 = performance.now();
                const res = await fetch(path, {
                  method,
                  headers,
                  body: body !== undefined ? JSON.stringify(body) : undefined
                });
                const ms = Math.round(performance.now() - t0);
                const text = await res.text();
                let data = null;
                try { data = text ? JSON.parse(text) : null; } catch (_) {}
                $('respMeta').textContent = method + ' ' + path + ' -> HTTP ' + res.status + ' (' + ms + ' ms)';
                $('respJson').textContent = data !== null ? JSON.stringify(data, null, 2) : (text || '(HTTP ' + res.status + ' No Content)');
                return { res, data, text };
              }

              async function checkHealth() {
                const pill = $('healthPill');
                try {
                  const r = await fetch('/api/v1/health');
                  const d = await r.json();
                  if (r.ok && d.status === 'UP') {
                    pill.textContent = 'API UP';
                    pill.className = 'pill up';
                    return;
                  }
                } catch (_) {}
                pill.textContent = 'API Unavailable';
                pill.className = 'pill down';
              }

              function renderIssues() {
                const sev = $('sevFilter').value;
                const needle = $('issueSearch').value.trim().toLowerCase();
                const tbody = $('issuesBody');
                tbody.replaceChildren();
                const matches = lastIssues.filter((it) => {
                  const sevOk = sev === 'ALL' || (it.severity || '').toUpperCase() === sev;
                  const txt = ((it.file || '') + ' ' + (it.rule || '') + ' ' + (it.message || '')).toLowerCase();
                  return sevOk && (!needle || txt.includes(needle));
                }).slice(0, 200);
                matches.forEach((it) => {
                  const tr = document.createElement('tr');
                  const tdSev = document.createElement('td');
                  const sp = document.createElement('span');
                  const sName = (it.severity || 'INFO').toUpperCase();
                  sp.className = 'badge sev-' + sName;
                  sp.textContent = sName;
                  tdSev.appendChild(sp);
                  const tdRule = document.createElement('td'); tdRule.textContent = it.rule || '';
                  const tdFile = document.createElement('td'); tdFile.textContent = it.file || '';
                  const tdLine = document.createElement('td'); tdLine.textContent = String(it.line ?? '');
                  const tdMsg = document.createElement('td'); tdMsg.textContent = it.message || '';
                  tr.append(tdSev, tdRule, tdFile, tdLine, tdMsg);
                  tbody.appendChild(tr);
                });
              }

              function showAnalysisData(data) {
                if (!data) return;
                $('kpiRow').classList.remove('hidden');
                $('kScore').textContent = (data.score ?? '-') + '/100';
                $('kRating').textContent = data.rating ?? '-';
                $('kSec').textContent = data.security ? (data.security.grade + ' (' + data.security.score + ')') : '-';
                $('kFiles').textContent = String(data.filesAnalyzed ?? '-');
                const crit = data.critical ?? 0;
                const warn = data.warning ?? 0;
                const issues = Array.isArray(data.issues) ? data.issues : [];
                $('kIssues').textContent = String(data.totalIssues ?? issues.length);
                $('kCritWarn').textContent = crit + ' / ' + warn;
                lastIssues = issues;
                $('issuesPanel').classList.remove('hidden');
                renderIssues();
                if (data.projectId) $('inProjectId').value = data.projectId;
                if (data.scanId) $('inScanId').value = data.scanId;
              }

              $('btnLogin').addEventListener('click', async () => {
                const username = $('authUser').value.trim();
                const password = $('authPass').value;
                const { res, data } = await api('POST', '/api/v1/auth/login', { username, password }, false);
                if (res.ok && data && data.accessToken) {
                  accessToken = data.accessToken;
                  setSignedIn(username, data.expiresIn);
                  showAuthNotice('Authenticated successfully. Bearer token stored in memory for this tab.', false);
                } else {
                  showAuthNotice((data && data.error) || ('Login failed (HTTP ' + res.status + ')'), true);
                }
              });

              $('btnMe').addEventListener('click', () => api('GET', '/api/v1/auth/me'));
              $('btnLogout').addEventListener('click', async () => {
                await api('POST', '/api/v1/auth/logout');
                accessToken = null;
                setSignedIn(null, null);
                showAuthNotice('Token revoked and session cleared.', false);
              });
              $('btnCopyToken').addEventListener('click', () => {
                if (accessToken && navigator.clipboard) navigator.clipboard.writeText(accessToken);
              });
              $('btnAnalyze').addEventListener('click', async () => {
                const { res, data } = await api('GET', '/api/v1/scan' + q);
                if (res.ok) showAnalysisData(data);
              });
              $('btnCreateScan').addEventListener('click', async () => {
                const { res, data } = await api('POST', '/api/v1/scans' + q);
                if (res.ok) showAnalysisData(data);
              });
              $('btnGetScan').addEventListener('click', async () => {
                const id = $('inScanId').value.trim();
                const { res, data } = await api('GET', '/api/v1/scans/' + encodeURIComponent(id));
                if (res.ok) showAnalysisData(data);
              });
              $('btnHistory').addEventListener('click', async () => {
                const pid = $('inProjectId').value.trim();
                const { res, data } = await api('GET', '/api/v1/projects/' + encodeURIComponent(pid) + '/scans');
                if (res.ok && data && Array.isArray(data.scans)) {
                  const tbody = $('historyBody');
                  tbody.replaceChildren();
                  data.scans.forEach((s) => {
                    const tr = document.createElement('tr');
                    tr.className = 'clickable';
                    tr.title = 'Click to fill Current Scan ID';
                    tr.addEventListener('click', () => { $('inScanId').value = s.scanId; });
                    [s.scanId, s.scanDate, s.score + '/100', s.totalIssues, s.critical].forEach((val) => {
                      const td = document.createElement('td');
                      td.textContent = String(val ?? '');
                      tr.appendChild(td);
                    });
                    tbody.appendChild(tr);
                  });
                  $('historyWrap').classList.remove('hidden');
                }
              });
              $('btnGetBase').addEventListener('click', async () => {
                const pid = $('inProjectId').value.trim();
                const { res, data } = await api('GET', '/api/v1/projects/' + encodeURIComponent(pid) + '/baseline');
                if (res.ok && data && data.baseline && data.baseline.scanId) {
                  $('inBaselineId').value = data.baseline.scanId;
                }
              });
              $('btnPutBase').addEventListener('click', () => {
                const pid = $('inProjectId').value.trim();
                const sid = Number($('inBaselineId').value || $('inScanId').value);
                return api('PUT', '/api/v1/projects/' + encodeURIComponent(pid) + '/baseline', { scanId: sid });
              });
              $('btnPatchBase').addEventListener('click', () => {
                const pid = $('inProjectId').value.trim();
                const sid = Number($('inScanId').value);
                return api('PATCH', '/api/v1/projects/' + encodeURIComponent(pid) + '/baseline', { scanId: sid });
              });
              $('btnDelBase').addEventListener('click', () => {
                const pid = $('inProjectId').value.trim();
                return api('DELETE', '/api/v1/projects/' + encodeURIComponent(pid) + '/baseline');
              });
              $('btnCompare').addEventListener('click', () => {
                const prev = $('inBaselineId').value.trim();
                const curr = $('inScanId').value.trim();
                return api('GET', '/api/v1/scans/compare/' + encodeURIComponent(prev) + '/' + encodeURIComponent(curr));
              });
              $('sevFilter').addEventListener('change', renderIssues);
              $('issueSearch').addEventListener('input', renderIssues);
              $('btnCopyJson').addEventListener('click', () => {
                if (navigator.clipboard) navigator.clipboard.writeText($('respJson').textContent);
              });
              $('btnClearJson').addEventListener('click', () => {
                $('respMeta').textContent = 'Cleared';
                $('respJson').textContent = '';
              });

              checkHealth();
            })();
            </script>
            </body>
            </html>
            """;
}
