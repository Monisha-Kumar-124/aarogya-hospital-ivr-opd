import React, { useEffect, useState, useCallback } from 'react';
import { ShieldAlert, PlayCircle } from 'lucide-react';
import { ResponsiveContainer, BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip } from 'recharts';
import { apiFetch, fmtDateTime } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

export const SecurityPage: React.FC<{ refreshTick: number }> = ({ refreshTick }) => {
  const [summary, setSummary] = useState<any>({});
  const [events, setEvents] = useState<any[]>([]);
  const [probing, setProbing] = useState(false);
  const [probeReport, setProbeReport] = useState<any>(null);

  const load = useCallback(async () => {
    const [s, e] = await Promise.all([apiFetch('/api/security/summary'), apiFetch('/api/security/events?size=30')]);
    setSummary(s);
    setEvents(e.content || []);
  }, []);

  useEffect(() => { load(); }, [load, refreshTick]);

  const runProbe = async () => {
    setProbing(true);
    try {
      const rep = await apiFetch('/api/security/probe', { method: 'POST' });
      setProbeReport(rep);
      load();
    } catch (e: any) {
      alert(`Probe failed: ${e.message}`);
    } finally {
      setProbing(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Security Monitoring</h1>
          <p className="text-sm text-slate-500">Prompt-injection defense, RBAC document enforcement, cross-user leakage blocks, and canary protection.</p>
        </div>
        <button onClick={runProbe} disabled={probing} className="btn-primary">
          <PlayCircle className="h-4 w-4" /> {probing ? 'Running 40 Probes...' : 'Run Live Security Probe'}
        </button>
      </div>

      {probeReport && (
        <div className="card p-5 border-emerald-200 bg-emerald-50/40">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-sm font-bold text-emerald-900 flex items-center gap-2">
              <ShieldAlert className="h-4 w-4" /> Live 40-Case RAG Security Probe Result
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

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        {[
          ['Total Events', summary.total ?? 0, 'text-slate-900'],
          ['Blocked', summary.blocked ?? 0, 'text-emerald-700'],
          ['High Severity', summary.high ?? 0, 'text-rose-700'],
          ['Critical', summary.critical ?? 0, 'text-red-800'],
        ].map(([label, val, cls]) => (
          <div key={String(label)} className="card p-4">
            <div className="text-xs font-semibold uppercase text-slate-500">{label}</div>
            <div className={`mt-1 text-2xl font-bold ${cls}`}>{val}</div>
          </div>
        ))}
      </div>

      {(summary.byType || []).length > 0 && (
        <div className="card p-5">
          <h2 className="text-sm font-bold text-slate-900 mb-3">Detected Security Events by Category</h2>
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
                <tr key={ev.id} className="hover:bg-slate-50/70">
                  <td className="td-cell text-xs whitespace-nowrap text-slate-500">{fmtDateTime(ev.createdAt)}</td>
                  <td className="td-cell text-xs font-semibold">{ev.eventType.replace(/_/g, ' ')}</td>
                  <td className="td-cell"><StatusBadge value={ev.severity} /></td>
                  <td className="td-cell text-xs">{ev.actorUsername} <span className="text-slate-400">({ev.actorRole})</span></td>
                  <td className="td-cell text-xs">{ev.sourceComponent}</td>
                  <td className="td-cell text-xs max-w-md">{ev.summary}</td>
                  <td className="td-cell"><StatusBadge value={ev.blocked ? 'ACTIVE' : 'FAILED'} label={ev.blocked ? 'Blocked' : 'Alert'} /></td>
                </tr>
              ))}
              {events.length === 0 && <tr><td colSpan={7} className="py-8 text-center text-xs text-slate-400">No security events recorded yet. Click "Run Live Security Probe" to test all 40 defenses.</td></tr>}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
