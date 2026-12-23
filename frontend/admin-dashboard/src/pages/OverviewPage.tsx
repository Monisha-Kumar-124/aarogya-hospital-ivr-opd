import React, { useEffect, useState, useCallback } from 'react';
import { Users, Ticket, PhoneCall, XCircle, Clock, ShieldCheck, RefreshCw } from 'lucide-react';
import {
  ResponsiveContainer, BarChart, Bar, AreaChart, Area, XAxis, YAxis, CartesianGrid, Tooltip,
} from 'recharts';
import { apiFetch, fmtDateTime } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

export const OverviewPage: React.FC<{ refreshTick: number }> = ({ refreshTick }) => {
  const [data, setData] = useState<any>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    try {
      const res = await apiFetch('/api/overview');
      setData(res);
      setError('');
    } catch (e: any) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load, refreshTick]);

  if (loading) return <div className="py-16 text-center text-sm text-slate-500">Loading live hospital overview...</div>;
  if (error) return <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-700">{error}</div>;

  const k = data?.kpis || {};
  const cards = [
    { label: 'Total Patients', value: k.totalPatients ?? 0, sub: `+${k.newRegistrationsToday ?? 0} registered today`, icon: Users, color: 'text-teal-700 bg-teal-50' },
    { label: "Today's OPD Tokens", value: k.todayGeneratedTokens ?? 0, sub: `${k.todayCompletedTokens ?? 0} completed`, icon: Ticket, color: 'text-sky-700 bg-sky-50' },
    { label: 'Active Queue', value: k.activeQueueCount ?? 0, sub: 'Booked & waiting now', icon: Clock, color: 'text-amber-700 bg-amber-50' },
    { label: 'IVR Calls', value: k.completedIvrCalls ?? 0, sub: `${k.activeIvrCalls ?? 0} active · ${k.failedIvrCalls ?? 0} failed`, icon: PhoneCall, color: 'text-emerald-700 bg-emerald-50' },
    { label: 'Cancelled Today', value: k.todayCancelledTokens ?? 0, sub: 'Released back to capacity', icon: XCircle, color: 'text-rose-700 bg-rose-50' },
    { label: 'Security Blocked', value: k.securityEventsBlocked ?? 0, sub: `${k.ragQueriesFlagged ?? 0} flagged RAG queries`, icon: ShieldCheck, color: 'text-slate-700 bg-slate-100' },
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Hospital Overview</h1>
          <p className="text-sm text-slate-500">Live OPD bookings, queue status, multilingual IVR activity, and security health.</p>
        </div>
        <button onClick={load} className="btn-secondary">
          <RefreshCw className="h-4 w-4" /> Refresh
        </button>
      </div>

      {/* KPI Strip */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-4">
        {cards.map((c) => {
          const Icon = c.icon;
          return (
            <div key={c.label} className="card p-5 flex items-start justify-between">
              <div>
                <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">{c.label}</p>
                <p className="mt-2 text-3xl font-bold tracking-tight text-slate-900">{c.value.toLocaleString()}</p>
                <p className="mt-1 text-xs text-slate-500">{c.sub}</p>
              </div>
              <div className={`rounded-xl p-2.5 ${c.color}`}>
                <Icon className="h-5 w-5" />
              </div>
            </div>
          );
        })}
      </div>

      {/* Charts */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="card p-5">
          <h2 className="text-sm font-bold text-slate-900">30-Day OPD Token Trend</h2>
          <p className="text-xs text-slate-500 mb-4">Daily bookings vs cancellations from MySQL</p>
          <div className="h-64">
            <ResponsiveContainer>
              <AreaChart data={data?.tokenTrend || []}>
                <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" />
                <XAxis dataKey="label" tick={{ fontSize: 11, fill: '#64748B' }} tickFormatter={(v) => String(v).slice(5)} />
                <YAxis tick={{ fontSize: 11, fill: '#64748B' }} />
                <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                <Area type="monotone" dataKey="bookings" name="Bookings" stroke="#0F766E" fill="#0F766E" fillOpacity={0.12} strokeWidth={2} />
                <Area type="monotone" dataKey="cancellations" name="Cancellations" stroke="#E11D48" fill="#E11D48" fillOpacity={0.1} strokeWidth={2} />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="card p-5">
          <h2 className="text-sm font-bold text-slate-900">Department-Wise Patient Load (30 Days)</h2>
          <p className="text-xs text-slate-500 mb-4">Non-cancelled OPD consultations per department</p>
          <div className="h-64">
            <ResponsiveContainer>
              <BarChart data={data?.departmentLoad || []} layout="vertical" margin={{ left: 16 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" horizontal={false} />
                <XAxis type="number" tick={{ fontSize: 11, fill: '#64748B' }} />
                <YAxis type="category" dataKey="code" width={42} tick={{ fontSize: 11, fill: '#334155', fontWeight: 600 }} />
                <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                <Bar dataKey="value" name="Tokens" fill="#0F766E" radius={[0, 5, 5, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>

      {/* Live Queue & Activity */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="card lg:col-span-2 overflow-hidden">
          <div className="border-b border-slate-100 px-5 py-4 flex items-center justify-between">
            <h2 className="text-sm font-bold text-slate-900">Today's Active OPD Queue</h2>
            <span className="text-xs text-slate-500">{(data?.liveQueue || []).length} shown</span>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full">
              <thead>
                <tr>
                  <th className="th-cell">Token</th>
                  <th className="th-cell">Patient</th>
                  <th className="th-cell">Department</th>
                  <th className="th-cell">Queue #</th>
                  <th className="th-cell">Source</th>
                  <th className="th-cell">Status</th>
                </tr>
              </thead>
              <tbody>
                {(data?.liveQueue || []).map((q: any) => (
                  <tr key={q.id} className="hover:bg-slate-50/70">
                    <td className="td-cell font-mono text-xs font-semibold text-teal-800">{q.tokenNumber}</td>
                    <td className="td-cell font-medium text-slate-900">{q.patientName}</td>
                    <td className="td-cell">{q.departmentName}</td>
                    <td className="td-cell font-semibold">#{q.queuePosition}</td>
                    <td className="td-cell text-xs">{q.bookingSource}</td>
                    <td className="td-cell"><StatusBadge value={q.status} /></td>
                  </tr>
                ))}
                {(data?.liveQueue || []).length === 0 && (
                  <tr><td colSpan={6} className="py-8 text-center text-sm text-slate-400">No active queue items right now.</td></tr>
                )}
              </tbody>
            </table>
          </div>
        </div>

        <div className="card overflow-hidden">
          <div className="border-b border-slate-100 px-5 py-4">
            <h2 className="text-sm font-bold text-slate-900">Recent Hospital Activity</h2>
          </div>
          <div className="divide-y divide-slate-100 max-h-[420px] overflow-y-auto">
            {(data?.recentActivity || []).map((a: any) => (
              <div key={a.id} className="px-5 py-3">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-slate-800">{a.action.replace(/_/g, ' ')}</span>
                  <span className="text-[11px] text-slate-400">{fmtDateTime(a.createdAt)}</span>
                </div>
                <p className="mt-0.5 text-xs text-slate-500 line-clamp-2">{a.details || a.entityId}</p>
                <div className="mt-0.5 text-[11px] text-teal-700 font-medium">by {a.actor}</div>
              </div>
            ))}
            {(data?.recentActivity || []).length === 0 && (
              <div className="p-6 text-center text-xs text-slate-400">No audit events yet.</div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
