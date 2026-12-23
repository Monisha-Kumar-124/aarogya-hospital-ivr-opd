import React, { useEffect, useState, useCallback } from 'react';
import { Users, Ticket, PhoneCall, XCircle, Clock, ShieldCheck, RefreshCw } from 'lucide-react';
import {
  ResponsiveContainer, BarChart, Bar, AreaChart, Area, PieChart, Pie, Cell,
  XAxis, YAxis, CartesianGrid, Tooltip, Legend,
} from 'recharts';
import { apiFetch, fmtDateTime } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

const PIE_COLORS = ['#0F766E', '#0284C7', '#D97706', '#059669'];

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

  if (loading) return <div className="py-16 text-center text-sm text-slate-500">Loading hospital overview...</div>;
  if (error) return <div className="rounded-xl border border-rose-200 bg-rose-50 p-4 text-sm text-rose-700">{error}</div>;

  const k = data?.kpis || {};
  const cards = [
    { label: 'Total Patients', value: k.totalPatients ?? 0, sub: `+${k.newRegistrationsToday ?? 0} registered today`, icon: Users, color: 'text-teal-700 bg-teal-50', border: 'border-l-teal-600' },
    { label: "Today's OPD Tokens", value: k.todayGeneratedTokens ?? 0, sub: `${k.todayCompletedTokens ?? 0} completed`, icon: Ticket, color: 'text-sky-700 bg-sky-50', border: 'border-l-sky-600' },
    { label: 'Active Queue', value: k.activeQueueCount ?? 0, sub: 'Waiting or in consultation', icon: Clock, color: 'text-amber-700 bg-amber-50', border: 'border-l-amber-500' },
    { label: 'Helpline Calls', value: k.completedIvrCalls ?? 0, sub: `${k.activeIvrCalls ?? 0} active · ${k.failedIvrCalls ?? 0} failed`, icon: PhoneCall, color: 'text-emerald-700 bg-emerald-50', border: 'border-l-emerald-600' },
    { label: 'Cancelled Today', value: k.todayCancelledTokens ?? 0, sub: 'Slots returned to schedule', icon: XCircle, color: 'text-rose-700 bg-rose-50', border: 'border-l-rose-500' },
    { label: 'Compliance Alerts', value: k.securityEventsBlocked ?? 0, sub: 'Policy violations blocked', icon: ShieldCheck, color: 'text-slate-700 bg-slate-100', border: 'border-l-slate-500' },
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Hospital Overview</h1>
          <p className="text-sm text-slate-500">Outpatient appointments, live queue status, helpline activity, and operational health.</p>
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
            <div key={c.label} className={`card border-l-4 ${c.border} p-5 flex items-start justify-between`}>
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

      {/* Row 1 Charts: Trend & Department Load */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="card p-5">
          <h2 className="text-sm font-bold text-slate-900">30-Day OPD Token Trend</h2>
          <p className="text-xs text-slate-500 mb-4">Daily active bookings compared with cancellations</p>
          <div className="h-64">
            <ResponsiveContainer>
              <AreaChart data={data?.tokenTrend || []}>
                <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" />
                <XAxis dataKey="label" tick={{ fontSize: 11, fill: '#64748B' }} tickFormatter={(v) => String(v).slice(5)} />
                <YAxis tick={{ fontSize: 11, fill: '#64748B' }} allowDecimals={false} />
                <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                <Legend wrapperStyle={{ fontSize: 12 }} />
                <Area type="monotone" dataKey="activeBookings" name="Active Bookings" stroke="#0F766E" fill="#0F766E" fillOpacity={0.14} strokeWidth={2} />
                <Area type="monotone" dataKey="cancellations" name="Cancellations" stroke="#E11D48" fill="#E11D48" fillOpacity={0.1} strokeWidth={2} />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="card p-5">
          <h2 className="text-sm font-bold text-slate-900">Department-Wise Patient Load (30 Days)</h2>
          <p className="text-xs text-slate-500 mb-4">Active outpatient consultations across specialties</p>
          <div className="h-64">
            <ResponsiveContainer>
              <BarChart data={data?.departmentLoad || []} layout="vertical" margin={{ left: 10, right: 16 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" horizontal={false} />
                <XAxis type="number" tick={{ fontSize: 11, fill: '#64748B' }} allowDecimals={false} />
                <YAxis type="category" dataKey="label" width={125} tick={{ fontSize: 11, fill: '#334155' }} />
                <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                <Bar dataKey="value" name="Tokens" fill="#0F766E" radius={[0, 5, 5, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>

      {/* Row 2 Charts: Live Queue Breakdown & Helpline Languages */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="card lg:col-span-2 p-5">
          <h2 className="text-sm font-bold text-slate-900">Today's Queue Breakdown by Department</h2>
          <p className="text-xs text-slate-500 mb-4">Patients currently waiting, in consultation, and completed today</p>
          <div className="h-64">
            <ResponsiveContainer>
              <BarChart data={data?.queueStatus || []} margin={{ left: 0, right: 12 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="#E2E8F0" vertical={false} />
                <XAxis dataKey="code" tick={{ fontSize: 11, fill: '#475569', fontWeight: 600 }} />
                <YAxis tick={{ fontSize: 11, fill: '#64748B' }} allowDecimals={false} />
                <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                <Legend wrapperStyle={{ fontSize: 12 }} />
                <Bar dataKey="waiting" name="Waiting" stackId="q" fill="#D97706" />
                <Bar dataKey="inConsultation" name="In Consultation" stackId="q" fill="#0284C7" />
                <Bar dataKey="completed" name="Completed" stackId="q" fill="#059669" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="card p-5">
          <h2 className="text-sm font-bold text-slate-900">Helpline Languages</h2>
          <p className="text-xs text-slate-500 mb-4">Caller language preference distribution</p>
          <div className="h-64">
            <ResponsiveContainer>
              <PieChart>
                <Pie
                  data={data?.ivrLanguages || []}
                  dataKey="value"
                  nameKey="label"
                  cx="50%"
                  cy="46%"
                  innerRadius={50}
                  outerRadius={80}
                  paddingAngle={2}
                >
                  {(data?.ivrLanguages || []).map((_: any, i: number) => (
                    <Cell key={i} fill={PIE_COLORS[i % PIE_COLORS.length]} />
                  ))}
                </Pie>
                <Tooltip contentStyle={{ borderRadius: 8, border: '1px solid #E2E8F0', fontSize: 12 }} />
                <Legend wrapperStyle={{ fontSize: 12 }} />
              </PieChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>

      {/* Live Queue Table & Recent Activity */}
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
                  <th className="th-cell">Channel</th>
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
              <div className="p-6 text-center text-xs text-slate-400">No recent activity recorded.</div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
