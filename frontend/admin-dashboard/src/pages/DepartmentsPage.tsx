import React, { useEffect, useState } from 'react';
import { apiFetch, getUser } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

export const DepartmentsPage: React.FC = () => {
  const [depts, setDepts] = useState<any[]>([]);
  const [docs, setDocs] = useState<any[]>([]);
  const [deptFilter, setDeptFilter] = useState('');
  const user = getUser();
  const canEdit = user?.role === 'SUPER_ADMIN' || user?.role === 'HOSPITAL_ADMIN';

  const load = async () => {
    const [d, dr] = await Promise.all([
      apiFetch('/api/departments'),
      apiFetch(`/api/doctors${deptFilter ? `?deptCode=${deptFilter}` : ''}`),
    ]);
    setDepts(d);
    setDocs(dr);
  };

  useEffect(() => { load(); }, [deptFilter]);

  const editCapacity = async (d: any) => {
    const val = window.prompt(`New daily capacity for ${d.name}:`, String(d.dailyCapacity));
    if (!val) return;
    await apiFetch(`/api/departments/${d.id}/capacity`, { method: 'PATCH', body: JSON.stringify({ dailyCapacity: Number(val) }) });
    load();
  };

  const toggleDoctor = async (doc: any) => {
    await apiFetch(`/api/doctors/${doc.id}/availability`, { method: 'PATCH', body: JSON.stringify({ available: !doc.available }) });
    load();
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Departments & Doctors</h1>
        <p className="text-sm text-slate-500">Live OPD daily capacity, specialist roster, and consultation session schedules.</p>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
        {depts.map((d) => {
          const pct = Math.min(100, Math.round((d.bookedToday / Math.max(1, d.dailyCapacity)) * 100));
          return (
            <div key={d.id} className="card p-5 space-y-3">
              <div className="flex items-start justify-between">
                <div>
                  <span className="font-mono text-xs font-semibold text-teal-700">{d.code}</span>
                  <h2 className="text-base font-bold text-slate-900">{d.name}</h2>
                  <p className="text-xs text-slate-500">{d.tamilName} · {d.location}</p>
                </div>
                {canEdit && (
                  <button onClick={() => editCapacity(d)} className="text-xs font-medium text-teal-700 hover:underline">Edit Cap</button>
                )}
              </div>
              <div>
                <div className="flex justify-between text-xs mb-1">
                  <span className="text-slate-600">{d.bookedToday} / {d.dailyCapacity} tokens booked today</span>
                  <span className="font-semibold text-slate-800">{pct}%</span>
                </div>
                <div className="h-2 rounded-full bg-slate-100 overflow-hidden">
                  <div className={`h-full rounded-full ${pct >= 90 ? 'bg-rose-500' : pct >= 70 ? 'bg-amber-500' : 'bg-teal-600'}`} style={{ width: `${pct}%` }} />
                </div>
              </div>
              <div className="flex items-center justify-between text-xs text-slate-500">
                <span>{d.availableDoctors}/{d.doctorCount} doctors available</span>
                <button onClick={() => setDeptFilter(deptFilter === d.code ? '' : d.code)} className="font-semibold text-teal-700 hover:underline">
                  {deptFilter === d.code ? 'Show all' : 'Filter doctors'}
                </button>
              </div>
            </div>
          );
        })}
      </div>

      <div className="card overflow-hidden">
        <div className="border-b border-slate-100 px-5 py-4 flex items-center justify-between">
          <h2 className="text-sm font-bold text-slate-900">Doctor Roster & OPD Sessions ({docs.length})</h2>
          {deptFilter && <button onClick={() => setDeptFilter('')} className="btn-secondary py-1 text-xs">Clear Filter ({deptFilter})</button>}
        </div>
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr>
                <th className="th-cell">Doctor</th>
                <th className="th-cell">Department</th>
                <th className="th-cell">Specialization</th>
                <th className="th-cell">Room</th>
                <th className="th-cell">OPD Sessions</th>
                <th className="th-cell">Availability</th>
              </tr>
            </thead>
            <tbody>
              {docs.map((doc) => (
                <tr key={doc.id} className="hover:bg-slate-50/70">
                  <td className="td-cell">
                    <div className="font-semibold text-slate-900">{doc.fullName}</div>
                    <div className="text-[11px] text-slate-500">{doc.qualification} · ₹{doc.consultationFee}</div>
                  </td>
                  <td className="td-cell text-xs">{doc.departmentName}</td>
                  <td className="td-cell text-xs">{doc.specialization}</td>
                  <td className="td-cell font-mono text-xs">{doc.roomNumber}</td>
                  <td className="td-cell text-xs space-y-1">
                    {(doc.sessions || []).map((s: any) => (
                      <div key={s.sessionCode} className="text-[11px] text-slate-600">
                        <span className="font-semibold">{s.label}</span>: {s.days} ({s.time})
                      </div>
                    ))}
                  </td>
                  <td className="td-cell">
                    <div className="flex items-center gap-2">
                      <StatusBadge value={doc.available ? 'ACTIVE' : 'CANCELLED'} label={doc.available ? 'Available' : 'Unavailable'} />
                      {canEdit && (
                        <button onClick={() => toggleDoctor(doc)} className="text-xs font-medium text-teal-700 hover:underline">Toggle</button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
