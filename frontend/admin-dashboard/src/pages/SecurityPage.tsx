import React, { useEffect, useState, useCallback } from 'react';
import {
  ShieldAlert,
  PlayCircle,
  PhoneOff,
  AlertTriangle,
  Flag,
  CheckCircle2,
  X,
  Search,
  RefreshCw,
} from 'lucide-react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  AreaChart,
  Area,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Cell,
} from 'recharts';
import { apiFetch, fmtDateTime } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

const SEVERITY_COLORS: Record<string, string> = {
  LOW: '#0284C7',
  MEDIUM: '#D97706',
  HIGH: '#E11D48',
  CRITICAL: '#991B1B',
};

const ALERT_CATEGORIES = [
  'UNAUTHORIZED_DB_INFO',
  'UNAUTHORIZED_PATIENT_PII',
  'UNAUTHORIZED_ABHA_ACCESS',
  'UNAUTHORIZED_INTERNAL_CREDS',
  'SUSPICIOUS_SECURITY_ATTACK',
  'RESTRICTED_ACCESS_ATTEMPT',
];

export const SecurityPage: React.FC<{ refreshTick: number }> = ({ refreshTick }) => {
  const [summary, setSummary] = useState<any>({});
  const [events, setEvents] = useState<any[]>([]);
  const [probing, setProbing] = useState(false);
  const [probeReport, setProbeReport] = useState<any>(null);

  // IVR Security Alerts state
  const [ivrSummary, setIvrSummary] = useState<any>({});
  const [ivrAlerts, setIvrAlerts] = useState<any[]>([]);
  const [ivrTotal, setIvrTotal] = useState(0);
  const [ivrPage, setIvrPage] = useState(0);
  const [filters, setFilters] = useState({
    severity: '',
    eventType: '',
    status: '',
    caller: '',
    fromDate: '',
    toDate: '',
  });
  const [selectedAlert, setSelectedAlert] = useState<any>(null);
  const [reviewNotes, setReviewNotes] = useState('');
  const [updatingStatus, setUpdatingStatus] = useState(false);

  const loadOverall = useCallback(async () => {
    const [s, e] = await Promise.all([
      apiFetch('/api/security/summary'),
      apiFetch('/api/security/events?size=30'),
    ]);
    setSummary(s);
    setEvents(e.content || []);
  }, []);

  const loadIvrAlerts = useCallback(async () => {
    const qs = new URLSearchParams();
    qs.set('page', String(ivrPage));
    qs.set('size', '10');
    if (filters.severity) qs.set('severity', filters.severity);
    if (filters.eventType) qs.set('eventType', filters.eventType);
    if (filters.status) qs.set('status', filters.status);
    if (filters.caller.trim()) qs.set('caller', filters.caller.trim());
    if (filters.fromDate) qs.set('fromDate', filters.fromDate);
    if (filters.toDate) qs.set('toDate', filters.toDate);

    const [s, list] = await Promise.all([
      apiFetch('/api/security/ivr-alerts/summary?days=14'),
      apiFetch(`/api/security/ivr-alerts?${qs.toString()}`),
    ]);
    setIvrSummary(s || {});
    setIvrAlerts(list?.content || []);
    setIvrTotal(list?.totalElements ?? 0);
  }, [filters, ivrPage]);

  useEffect(() => {
    loadOverall();
    loadIvrAlerts();
  }, [loadOverall, loadIvrAlerts, refreshTick]);

  const runProbe = async () => {
    setProbing(true);
    try {
      const rep = await apiFetch('/api/security/probe', { method: 'POST' });
      setProbeReport(rep);
      loadOverall();
    } catch (e: any) {
      alert(`Probe failed: ${e.message}`);
    } finally {
      setProbing(false);
    }
  };

  const openAlertDetail = async (alertItem: any) => {
    try {
      const fresh = await apiFetch(`/api/security/events/${alertItem.id}`);
      setSelectedAlert(fresh);
      setReviewNotes(fresh.reviewNotes || '');
    } catch {
      setSelectedAlert(alertItem);
      setReviewNotes(alertItem.reviewNotes || '');
    }
  };

  const updateAlertStatus = async (status: 'OPEN' | 'REVIEWED' | 'RESOLVED') => {
    if (!selectedAlert) return;
    setUpdatingStatus(true);
    try {
      const updated = await apiFetch(`/api/security/events/${selectedAlert.id}/status`, {
        method: 'PATCH',
        body: JSON.stringify({ status, notes: reviewNotes }),
      });
      setSelectedAlert(updated);
      await Promise.all([loadIvrAlerts(), loadOverall()]);
    } catch (e: any) {
      alert(`Failed to update alert status: ${e.message}`);
    } finally {
      setUpdatingStatus(false);
    }
  };

  const resetFilters = () => {
    setFilters({ severity: '', eventType: '', status: '', caller: '', fromDate: '', toDate: '' });
    setIvrPage(0);
  };

  const totalPages = Math.max(1, Math.ceil(ivrTotal / 10));

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Security & Compliance</h1>
          <p className="text-sm text-slate-500">
            Access-control monitoring, IVR unauthorized query detection, prompt-safety checks, and compliance audit events.
          </p>
        </div>
        <button onClick={runProbe} disabled={probing} className="btn-primary">
          <PlayCircle className="h-4 w-4" /> {probing ? 'Running Checks...' : 'Run Security Compliance Check'}
        </button>
      </div>

      {probeReport && (
        <div className="card p-5 border-emerald-200 bg-emerald-50/40">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-sm font-bold text-emerald-900 flex items-center gap-2">
              <ShieldAlert className="h-4 w-4" /> Security Compliance Check Result
            </h2>
            <span className="font-mono text-sm font-bold text-emerald-800">
              {probeReport.passed}/{probeReport.totalCases} Passed ({probeReport.passRatePercent}%)
            </span>
          </div>
          <div className="mt-3 grid grid-cols-2 md:grid-cols-4 gap-2 text-xs">
            {Object.entries(probeReport.byCategory || {}).map(([cat, v]: [string, any]) => (
              <div key={cat} className="rounded-lg bg-white border border-emerald-200/70 p-2.5">
                <div className="font-medium text-slate-700 truncate">{cat.replace(/_/g, ' ')}</div>
                <div className="mt-1 font-bold text-emerald-700">{v.passed}/{v.total} blocked</div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Overall KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        {[
          ['Total Security Events', summary.total ?? 0, 'text-slate-900'],
          ['Blocked / Refused', summary.blocked ?? 0, 'text-emerald-700'],
          ['High Severity', summary.high ?? 0, 'text-rose-700'],
          ['Critical', summary.critical ?? 0, 'text-red-800'],
        ].map(([label, val, cls]) => (
          <div key={String(label)} className="card p-4">
            <div className="text-xs font-semibold uppercase text-slate-500">{label}</div>
            <div className={`mt-1 text-2xl font-bold ${cls}`}>{val}</div>
          </div>
        ))}
      </div>

      {/* IVR Security Alerts Module */}
      <section className="card overflow-hidden border-rose-200/70">
        <div className="border-b border-slate-100 bg-slate-50/70 px-5 py-4 flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-base font-bold text-slate-900 flex items-center gap-2">
              <PhoneOff className="h-4 w-4 text-rose-600" /> IVR Security Alerts
            </h2>
            <p className="text-xs text-slate-500 mt-0.5">
              Real-time unauthorized database, patient privacy, ABHA, and prompt-safety attempts detected on the helpline.
            </p>
          </div>
          <button
            onClick={() => { loadIvrAlerts(); loadOverall(); }}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50"
          >
            <RefreshCw className="h-3.5 w-3.5" /> Refresh Alerts
          </button>
        </div>

        <div className="p-5 space-y-5">
          {/* IVR Alert KPIs */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
            <div className="rounded-xl border border-slate-200 bg-white p-3.5">
              <div className="text-[11px] font-semibold uppercase tracking-wide text-slate-500 flex items-center gap-1.5">
                <AlertTriangle className="h-3.5 w-3.5 text-amber-600" /> Total Unauthorized
              </div>
              <div className="mt-1 text-2xl font-bold text-slate-900">{ivrSummary.totalAttempts ?? 0}</div>
              <div className="text-[11px] text-emerald-700 mt-0.5">
                {ivrSummary.blockedCount ?? 0} refused before data access
              </div>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-3.5">
              <div className="text-[11px] font-semibold uppercase tracking-wide text-slate-500 flex items-center gap-1.5">
                <Flag className="h-3.5 w-3.5 text-rose-600" /> Flagged Callers
              </div>
              <div className="mt-1 text-2xl font-bold text-rose-700">{ivrSummary.flaggedCallersCount ?? 0}</div>
              <div className="text-[11px] text-slate-500 mt-0.5">Repeat or high-risk callers</div>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-3.5">
              <div className="text-[11px] font-semibold uppercase tracking-wide text-slate-500">High & Critical</div>
              <div className="mt-1 text-2xl font-bold text-red-800">
                {(ivrSummary.high ?? 0) + (ivrSummary.critical ?? 0)}
              </div>
              <div className="text-[11px] text-slate-500 mt-0.5">
                {ivrSummary.critical ?? 0} critical / {ivrSummary.high ?? 0} high
              </div>
            </div>
            <div className="rounded-xl border border-slate-200 bg-white p-3.5">
              <div className="text-[11px] font-semibold uppercase tracking-wide text-slate-500 flex items-center gap-1.5">
                <CheckCircle2 className="h-3.5 w-3.5 text-sky-600" /> Pending Review
              </div>
              <div className="mt-1 text-2xl font-bold text-sky-700">{ivrSummary.openCount ?? 0}</div>
              <div className="text-[11px] text-slate-500 mt-0.5">Open alerts awaiting triage</div>
            </div>
          </div>

          {/* Charts: Severity + Timeline */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className="rounded-xl border border-slate-200 p-4">
              <h3 className="text-xs font-bold uppercase tracking-wide text-slate-600 mb-3">Alerts by Severity</h3>
              <div className="h-44">
                <ResponsiveContainer>
                  <BarChart data={ivrSummary.bySeverity || []}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" vertical={false} />
                    <XAxis dataKey="label" tick={{ fontSize: 11, fill: '#475569' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748B' }} />
                    <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                    <Bar dataKey="value" radius={[5, 5, 0, 0]}>
                      {(ivrSummary.bySeverity || []).map((entry: any) => (
                        <Cell key={entry.label} fill={SEVERITY_COLORS[entry.label] || '#64748B'} />
                      ))}
                    </Bar>
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>
            <div className="rounded-xl border border-slate-200 p-4">
              <h3 className="text-xs font-bold uppercase tracking-wide text-slate-600 mb-3">Security Event Timeline (14 Days)</h3>
              <div className="h-44">
                {(ivrSummary.timeline || []).length > 0 ? (
                  <ResponsiveContainer>
                    <AreaChart data={ivrSummary.timeline}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" vertical={false} />
                      <XAxis dataKey="date" tick={{ fontSize: 10, fill: '#475569' }} />
                      <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748B' }} />
                      <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                      <Area type="monotone" dataKey="total" name="Total" stroke="#0284C7" fill="#BAE6FD" strokeWidth={2} />
                      <Area type="monotone" dataKey="highOrCritical" name="High/Critical" stroke="#E11D48" fill="#FECDD3" strokeWidth={2} />
                    </AreaChart>
                  </ResponsiveContainer>
                ) : (
                  <div className="h-full flex items-center justify-center text-xs text-slate-400">
                    No unauthorized IVR attempts recorded in the last 14 days.
                  </div>
                )}
              </div>
            </div>
          </div>

          {/* Recent Suspicious Callers */}
          {(ivrSummary.suspiciousCallers || []).length > 0 && (
            <div className="rounded-xl border border-slate-200 overflow-hidden">
              <div className="bg-slate-50 px-4 py-2.5 border-b border-slate-200">
                <h3 className="text-xs font-bold uppercase tracking-wide text-slate-600">Recent Suspicious Callers</h3>
              </div>
              <div className="overflow-x-auto">
                <table className="w-full text-xs">
                  <thead>
                    <tr className="bg-white border-b border-slate-100 text-left text-slate-500">
                      <th className="px-4 py-2 font-semibold">Caller ID</th>
                      <th className="px-4 py-2 font-semibold">Attempts</th>
                      <th className="px-4 py-2 font-semibold">Peak Risk</th>
                      <th className="px-4 py-2 font-semibold">Highest Severity</th>
                      <th className="px-4 py-2 font-semibold">Flag</th>
                      <th className="px-4 py-2 font-semibold">Last Seen</th>
                    </tr>
                  </thead>
                  <tbody>
                    {ivrSummary.suspiciousCallers.map((c: any) => (
                      <tr
                        key={c.callerIdentifier}
                        onClick={() => {
                          setFilters((f) => ({ ...f, caller: c.callerIdentifier }));
                          setIvrPage(0);
                        }}
                        className="border-t border-slate-100 hover:bg-sky-50/60 cursor-pointer"
                        title="Click to filter alerts by this caller"
                      >
                        <td className="px-4 py-2 font-mono font-medium text-slate-800">{c.callerIdentifier}</td>
                        <td className="px-4 py-2 font-semibold text-slate-900">{c.attemptCount}</td>
                        <td className="px-4 py-2">
                          <span className={`font-bold ${c.maxRiskScore >= 70 ? 'text-rose-700' : 'text-amber-700'}`}>
                            {c.maxRiskScore}/100
                          </span>
                        </td>
                        <td className="px-4 py-2"><StatusBadge value={c.highestSeverity} /></td>
                        <td className="px-4 py-2">
                          {c.flagged ? <StatusBadge value="FLAGGED" label="Flagged" /> : <span className="text-slate-400">Monitor</span>}
                        </td>
                        <td className="px-4 py-2 text-slate-500">{c.lastSeenAt ? fmtDateTime(c.lastSeenAt) : '-'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {/* Filter Bar */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-2.5">
            <div className="relative lg:col-span-2">
              <Search className="h-3.5 w-3.5 text-slate-400 absolute left-3 top-2.5" />
              <input
                type="text"
                placeholder="Search caller, session ID, or query..."
                value={filters.caller}
                onChange={(e) => { setFilters((f) => ({ ...f, caller: e.target.value })); setIvrPage(0); }}
                className="w-full rounded-lg border border-slate-200 pl-8 pr-3 py-1.5 text-xs focus:border-teal-500 focus:outline-none"
              />
            </div>
            <select
              value={filters.severity}
              onChange={(e) => { setFilters((f) => ({ ...f, severity: e.target.value })); setIvrPage(0); }}
              className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs bg-white"
            >
              <option value="">All Severities</option>
              <option value="CRITICAL">Critical</option>
              <option value="HIGH">High</option>
              <option value="MEDIUM">Medium</option>
              <option value="LOW">Low</option>
            </select>
            <select
              value={filters.eventType}
              onChange={(e) => { setFilters((f) => ({ ...f, eventType: e.target.value })); setIvrPage(0); }}
              className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs bg-white"
            >
              <option value="">All Categories</option>
              {ALERT_CATEGORIES.map((c) => (
                <option key={c} value={c}>{c.replace(/_/g, ' ')}</option>
              ))}
            </select>
            <select
              value={filters.status}
              onChange={(e) => { setFilters((f) => ({ ...f, status: e.target.value })); setIvrPage(0); }}
              className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs bg-white"
            >
              <option value="">All Statuses</option>
              <option value="OPEN">Open</option>
              <option value="REVIEWED">Reviewed</option>
              <option value="RESOLVED">Resolved</option>
            </select>
            <div className="flex items-center gap-1.5">
              <input
                type="date"
                value={filters.fromDate}
                onChange={(e) => { setFilters((f) => ({ ...f, fromDate: e.target.value })); setIvrPage(0); }}
                className="w-full rounded-lg border border-slate-200 px-2 py-1.5 text-xs bg-white"
                title="From date"
              />
              <button
                onClick={resetFilters}
                className="rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs font-medium text-slate-600 hover:bg-slate-50 whitespace-nowrap"
              >
                Reset
              </button>
            </div>
          </div>

          {/* Alerts Table */}
          <div className="rounded-xl border border-slate-200 overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full">
                <thead>
                  <tr>
                    <th className="th-cell">Time</th>
                    <th className="th-cell">Caller / Session</th>
                    <th className="th-cell">Requested Query</th>
                    <th className="th-cell">Category</th>
                    <th className="th-cell">Severity</th>
                    <th className="th-cell">Risk</th>
                    <th className="th-cell">Action</th>
                    <th className="th-cell">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {ivrAlerts.map((ev) => (
                    <tr
                      key={ev.id}
                      onClick={() => openAlertDetail(ev)}
                      className="hover:bg-slate-50 cursor-pointer"
                    >
                      <td className="td-cell text-xs whitespace-nowrap text-slate-500">{fmtDateTime(ev.createdAt)}</td>
                      <td className="td-cell text-xs">
                        <div className="font-mono font-medium text-slate-800 flex items-center gap-1.5">
                          {ev.callerIdentifier || 'Private Caller'}
                          {ev.callerFlagged && (
                            <span title="Flagged caller">
                              <Flag className="h-3 w-3 text-rose-600" />
                            </span>
                          )}
                        </div>
                        <div className="text-[11px] text-slate-400 font-mono">{ev.callSessionId || '-'}</div>
                      </td>
                      <td className="td-cell text-xs max-w-xs truncate text-slate-700" title={ev.requestedQuery || ev.summary}>
                        {ev.requestedQuery || ev.summary}
                      </td>
                      <td className="td-cell text-[11px] font-medium text-slate-700">
                        {String(ev.eventType || '').replace(/_/g, ' ')}
                      </td>
                      <td className="td-cell"><StatusBadge value={ev.severity} /></td>
                      <td className="td-cell text-xs font-semibold">
                        <span className={ev.riskScore >= 70 ? 'text-rose-700' : 'text-slate-700'}>
                          {ev.riskScore ?? 0}
                        </span>
                        <span className="text-[10px] text-slate-400 ml-1">(#{ev.repeatCount ?? 1})</span>
                      </td>
                      <td className="td-cell">
                        <StatusBadge value={ev.actionTaken || 'REFUSED'} label={ev.blocked ? 'Refused' : 'Alert'} />
                      </td>
                      <td className="td-cell">
                        <StatusBadge value={ev.reviewStatus || 'OPEN'} />
                      </td>
                    </tr>
                  ))}
                  {ivrAlerts.length === 0 && (
                    <tr>
                      <td colSpan={8} className="py-8 text-center text-xs text-slate-400">
                        No IVR security alerts match the current filters.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
            {ivrTotal > 10 && (
              <div className="border-t border-slate-100 px-4 py-2.5 flex items-center justify-between text-xs text-slate-600">
                <span>Showing page {ivrPage + 1} of {totalPages} ({ivrTotal} alerts)</span>
                <div className="flex gap-2">
                  <button
                    disabled={ivrPage === 0}
                    onClick={() => setIvrPage((p) => Math.max(0, p - 1))}
                    className="rounded border border-slate-200 px-2.5 py-1 disabled:opacity-40"
                  >
                    Previous
                  </button>
                  <button
                    disabled={ivrPage + 1 >= totalPages}
                    onClick={() => setIvrPage((p) => p + 1)}
                    className="rounded border border-slate-200 px-2.5 py-1 disabled:opacity-40"
                  >
                    Next
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      </section>

      {/* Overall Category Chart */}
      {(summary.byType || []).length > 0 && (
        <div className="card p-5">
          <h2 className="text-sm font-bold text-slate-900 mb-3">All Detected Security Events by Category</h2>
          <div className="h-56">
            <ResponsiveContainer>
              <BarChart data={summary.byType}>
                <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" vertical={false} />
                <XAxis dataKey="label" tick={{ fontSize: 10, fill: '#475569' }} />
                <YAxis tick={{ fontSize: 11, fill: '#64748B' }} />
                <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                <Bar dataKey="value" fill="#E11D48" radius={[5, 5, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      )}

      {/* Full Security Audit Events Table */}
      <div className="card overflow-hidden">
        <div className="border-b border-slate-100 px-5 py-4">
          <h2 className="text-sm font-bold text-slate-900">Security Audit Events ({events.length})</h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr>
                <th className="th-cell">Time</th>
                <th className="th-cell">Event Type</th>
                <th className="th-cell">Severity</th>
                <th className="th-cell">Actor / Role</th>
                <th className="th-cell">Source</th>
                <th className="th-cell">Summary</th>
                <th className="th-cell">Action</th>
              </tr>
            </thead>
            <tbody>
              {events.map((ev) => (
                <tr key={ev.id} onClick={() => openAlertDetail(ev)} className="hover:bg-slate-50/70 cursor-pointer">
                  <td className="td-cell text-xs whitespace-nowrap text-slate-500">{fmtDateTime(ev.createdAt)}</td>
                  <td className="td-cell text-xs font-semibold">{ev.eventType.replace(/_/g, ' ')}</td>
                  <td className="td-cell"><StatusBadge value={ev.severity} /></td>
                  <td className="td-cell text-xs">{ev.actorUsername} <span className="text-slate-400">({ev.actorRole})</span></td>
                  <td className="td-cell text-xs">{ev.sourceComponent}</td>
                  <td className="td-cell text-xs max-w-md">{ev.summary}</td>
                  <td className="td-cell"><StatusBadge value={ev.blocked ? 'ACTIVE' : 'FAILED'} label={ev.blocked ? 'Blocked' : 'Alert'} /></td>
                </tr>
              ))}
              {events.length === 0 && (
                <tr>
                  <td colSpan={7} className="py-8 text-center text-xs text-slate-400">
                    No security events recorded yet. Click "Run Security Compliance Check" to verify protections.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Alert Detail Inspection Modal */}
      {selectedAlert && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4">
          <div className="bg-white rounded-2xl shadow-xl max-w-xl w-full overflow-hidden border border-slate-200">
            <div className="px-5 py-4 border-b border-slate-100 flex items-center justify-between bg-slate-50">
              <div>
                <h3 className="text-sm font-bold text-slate-900">Security Alert #{selectedAlert.id}</h3>
                <p className="text-xs text-slate-500">{fmtDateTime(selectedAlert.createdAt)} · {selectedAlert.sourceComponent}</p>
              </div>
              <button onClick={() => setSelectedAlert(null)} className="rounded-lg p-1 text-slate-400 hover:bg-slate-200/70">
                <X className="h-4 w-4" />
              </button>
            </div>
            <div className="p-5 space-y-4 text-xs">
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge value={selectedAlert.severity} />
                <StatusBadge value={selectedAlert.reviewStatus || 'OPEN'} />
                <StatusBadge value={selectedAlert.actionTaken || (selectedAlert.blocked ? 'BLOCKED' : 'ALERT')} />
                {selectedAlert.callerFlagged && <StatusBadge value="FLAGGED" label="Flagged Caller" />}
              </div>

              <div className="grid grid-cols-2 gap-3 rounded-xl bg-slate-50 border border-slate-200 p-3">
                <div>
                  <div className="text-[10px] font-semibold uppercase text-slate-500">Caller Identifier</div>
                  <div className="font-mono font-medium text-slate-900 mt-0.5">{selectedAlert.callerIdentifier || selectedAlert.actorUsername || 'Private'}</div>
                </div>
                <div>
                  <div className="text-[10px] font-semibold uppercase text-slate-500">Session ID</div>
                  <div className="font-mono text-slate-900 mt-0.5">{selectedAlert.callSessionId || '-'}</div>
                </div>
                <div>
                  <div className="text-[10px] font-semibold uppercase text-slate-500">Detected Intent</div>
                  <div className="font-medium text-slate-900 mt-0.5">{(selectedAlert.detectedIntent || selectedAlert.eventType || '').replace(/_/g, ' ')}</div>
                </div>
                <div>
                  <div className="text-[10px] font-semibold uppercase text-slate-500">Risk / Repeat Attempts</div>
                  <div className="font-semibold text-rose-700 mt-0.5">{selectedAlert.riskScore ?? 0}/100 · Attempt #{selectedAlert.repeatCount ?? 1}</div>
                </div>
              </div>

              <div>
                <div className="text-[10px] font-semibold uppercase text-slate-500 mb-1">Requested Query (Sanitized)</div>
                <div className="rounded-lg border border-slate-200 bg-white p-2.5 text-slate-800">
                  {selectedAlert.requestedQuery || selectedAlert.summary}
                </div>
              </div>

              <div>
                <div className="text-[10px] font-semibold uppercase text-slate-500 mb-1">Detection Reason</div>
                <div className="rounded-lg border border-slate-200 bg-white p-2.5 text-slate-700">
                  {selectedAlert.detectionReason || selectedAlert.details || selectedAlert.summary}
                </div>
              </div>

              <div>
                <label className="text-[10px] font-semibold uppercase text-slate-500 block mb-1">Reviewer Notes</label>
                <textarea
                  rows={2}
                  value={reviewNotes}
                  onChange={(e) => setReviewNotes(e.target.value)}
                  placeholder="Add triage observations or compliance notes..."
                  className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs focus:border-teal-500 focus:outline-none"
                />
                {selectedAlert.reviewedBy && (
                  <p className="text-[11px] text-slate-400 mt-1">
                    Last updated by <span className="font-medium text-slate-600">{selectedAlert.reviewedBy}</span>
                    {selectedAlert.reviewedAt ? ` on ${fmtDateTime(selectedAlert.reviewedAt)}` : ''}
                  </p>
                )}
              </div>

              <div className="flex flex-wrap items-center justify-end gap-2 pt-2 border-t border-slate-100">
                <button
                  disabled={updatingStatus}
                  onClick={() => updateAlertStatus('OPEN')}
                  className="rounded-lg border border-slate-200 px-3 py-1.5 font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
                >
                  Reopen
                </button>
                <button
                  disabled={updatingStatus}
                  onClick={() => updateAlertStatus('REVIEWED')}
                  className="rounded-lg bg-amber-600 px-3 py-1.5 font-semibold text-white hover:bg-amber-700 disabled:opacity-50"
                >
                  Mark Reviewed
                </button>
                <button
                  disabled={updatingStatus}
                  onClick={() => updateAlertStatus('RESOLVED')}
                  className="rounded-lg bg-emerald-600 px-3 py-1.5 font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
                >
                  Mark Resolved
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
