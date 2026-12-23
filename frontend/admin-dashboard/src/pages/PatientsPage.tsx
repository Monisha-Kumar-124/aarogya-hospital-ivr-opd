import React, { useEffect, useState, useCallback } from 'react';
import { Search, Plus, X, CheckCircle2, AlertCircle } from 'lucide-react';
import { apiFetch, fmtDateTime } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

export const PatientsPage: React.FC = () => {
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('');
  const [category, setCategory] = useState('');
  const [selected, setSelected] = useState<any>(null);
  const [showNew, setShowNew] = useState(false);
  const [form, setForm] = useState({ fullName: '', age: 30, gender: 'MALE', mobileNumber: '+91-90000-00991', city: 'Chennai', abhaLinked: false, abhaId: '' });
  const [msg, setMsg] = useState('');

  const load = useCallback(async () => {
    const q = new URLSearchParams({ page: String(page), size: '15' });
    if (search) q.set('search', search);
    if (status) q.set('status', status);
    if (category) q.set('category', category);
    const res = await apiFetch(`/api/patients?${q}`);
    setRows(res.content || []);
    setTotal(res.totalElements || 0);
  }, [page, search, status, category]);

  useEffect(() => { load(); }, [load]);

  const openDetails = async (id: number) => {
    setSelected(await apiFetch(`/api/patients/${id}`));
  };

  const createPatient = async (e: React.FormEvent) => {
    e.preventDefault();
    setMsg('');
    try {
      await apiFetch('/api/patients', { method: 'POST', body: JSON.stringify(form) });
      setShowNew(false);
      setForm({ fullName: '', age: 30, gender: 'MALE', mobileNumber: '+91-90000-00991', city: 'Chennai', abhaLinked: false, abhaId: '' });
      load();
    } catch (err: any) {
      setMsg(err.message);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Patient Management</h1>
          <p className="text-sm text-slate-500">{total} synthetic patient records · role-based mobile masking enforced.</p>
        </div>
        <button onClick={() => setShowNew(true)} className="btn-primary">
          <Plus className="h-4 w-4" /> Register Patient
        </button>
      </div>

      {/* Filters */}
      <div className="card p-4 flex flex-wrap gap-3">
        <div className="relative flex-1 min-w-[220px]">
          <Search className="absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
          <input className="input-field pl-9" placeholder="Search name, PAT code, mobile, or DEMO-ABHA..." value={search} onChange={(e) => { setPage(0); setSearch(e.target.value); }} />
        </div>
        <select className="input-field w-auto" value={status} onChange={(e) => { setPage(0); setStatus(e.target.value); }}>
          <option value="">All Statuses</option>
          <option value="ACTIVE">Active</option>
          <option value="PENDING_VERIFICATION">Pending Verification</option>
          <option value="DUPLICATE_FLAGGED">Duplicate Flagged</option>
        </select>
        <select className="input-field w-auto" value={category} onChange={(e) => { setPage(0); setCategory(e.target.value); }}>
          <option value="">All Categories</option>
          <option value="GENERAL">General</option>
          <option value="SENIOR_CITIZEN">Senior Citizen</option>
          <option value="PREGNANT">Pregnant</option>
          <option value="PEDIATRIC">Pediatric</option>
          <option value="EMERGENCY_FOLLOWUP">Emergency Follow-up</option>
        </select>
      </div>

      {/* Table */}
      <div className="card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr>
                <th className="th-cell">Patient ID</th>
                <th className="th-cell">Name</th>
                <th className="th-cell">Age / Gender</th>
                <th className="th-cell">Mobile</th>
                <th className="th-cell">Verified</th>
                <th className="th-cell">ABHA</th>
                <th className="th-cell">Status</th>
                <th className="th-cell">Registered</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((p) => (
                <tr key={p.id} onClick={() => openDetails(p.id)} className="cursor-pointer hover:bg-teal-50/30 transition">
                  <td className="td-cell font-mono text-xs font-semibold text-teal-800">{p.patientCode}</td>
                  <td className="td-cell font-medium text-slate-900">{p.fullName}</td>
                  <td className="td-cell text-xs">{p.age}y · {p.gender}</td>
                  <td className="td-cell font-mono text-xs">{p.mobileNumber}</td>
                  <td className="td-cell">
                    {p.mobileVerified ? <CheckCircle2 className="h-4 w-4 text-emerald-600" /> : <AlertCircle className="h-4 w-4 text-amber-500" />}
                  </td>
                  <td className="td-cell text-xs">{p.abhaLinked ? <span className="font-mono text-emerald-700">{p.abhaId}</span> : <span className="text-slate-400">Optional / Unlinked</span>}</td>
                  <td className="td-cell"><StatusBadge value={p.registrationStatus} /></td>
                  <td className="td-cell text-xs text-slate-500">{fmtDateTime(p.registeredAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="flex items-center justify-between border-t border-slate-100 px-4 py-3 text-xs text-slate-500">
          <span>Page {page + 1} · {total} total records</span>
          <div className="flex gap-2">
            <button disabled={page === 0} onClick={() => setPage(page - 1)} className="btn-secondary py-1 text-xs">Prev</button>
            <button disabled={(page + 1) * 15 >= total} onClick={() => setPage(page + 1)} className="btn-secondary py-1 text-xs">Next</button>
          </div>
        </div>
      </div>

      {/* Detail Drawer */}
      {selected && (
        <div className="fixed inset-0 z-50 flex justify-end bg-slate-900/30">
          <div className="w-full max-w-lg bg-white h-full overflow-y-auto shadow-xl p-6 space-y-5">
            <div className="flex items-start justify-between border-b border-slate-100 pb-4">
              <div>
                <span className="font-mono text-xs font-semibold text-teal-700">{selected.patientCode}</span>
                <h2 className="text-xl font-bold text-slate-900">{selected.fullName}</h2>
                <p className="text-xs text-slate-500">{selected.age} yrs · {selected.gender} · {selected.city}</p>
              </div>
              <button onClick={() => setSelected(null)} className="text-slate-400 hover:text-slate-700"><X className="h-5 w-5" /></button>
            </div>
            <div className="grid grid-cols-2 gap-3 text-sm">
              <div className="rounded-lg bg-slate-50 p-3"><div className="text-xs text-slate-500">Mobile</div><div className="font-mono font-medium">{selected.mobileNumber}</div></div>
              <div className="rounded-lg bg-slate-50 p-3"><div className="text-xs text-slate-500">Category</div><div className="font-medium">{selected.patientCategory}</div></div>
              <div className="rounded-lg bg-slate-50 p-3"><div className="text-xs text-slate-500">ABHA Status</div><div className="font-mono text-xs font-medium">{selected.abhaLinked ? selected.abhaId : 'Not Linked'}</div></div>
              <div className="rounded-lg bg-slate-50 p-3"><div className="text-xs text-slate-500">Edge Case Tag</div><div className="text-xs font-semibold">{selected.edgeCaseTag || 'STANDARD'}</div></div>
            </div>
            <div>
              <h3 className="text-sm font-bold text-slate-900 mb-2">OPD Token History ({selected.tokenHistory?.length || 0})</h3>
              <div className="space-y-2">
                {(selected.tokenHistory || []).map((t: any) => (
                  <div key={t.id} className="rounded-lg border border-slate-200 p-3 flex items-center justify-between">
                    <div>
                      <div className="font-mono text-xs font-semibold text-teal-800">{t.tokenNumber}</div>
                      <div className="text-xs text-slate-600">{t.departmentName} · {t.doctorName}</div>
                      <div className="text-[11px] text-slate-400">{t.bookingDate} · Queue #{t.queuePosition} · {t.bookingSource}</div>
                    </div>
                    <StatusBadge value={t.status} />
                  </div>
                ))}
                {(selected.tokenHistory || []).length === 0 && <p className="text-xs text-slate-400">No OPD tokens booked yet.</p>}
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Register Modal */}
      {showNew && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/30 p-4">
          <form onSubmit={createPatient} className="w-full max-w-md card p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-bold text-slate-900">Register New Patient</h2>
              <button type="button" onClick={() => setShowNew(false)}><X className="h-5 w-5 text-slate-400" /></button>
            </div>
            <input className="input-field" placeholder="Full Name" required value={form.fullName} onChange={(e) => setForm({ ...form, fullName: e.target.value })} />
            <div className="grid grid-cols-2 gap-3">
              <input className="input-field" type="number" placeholder="Age" required value={form.age} onChange={(e) => setForm({ ...form, age: Number(e.target.value) })} />
              <select className="input-field" value={form.gender} onChange={(e) => setForm({ ...form, gender: e.target.value })}>
                <option value="MALE">Male</option><option value="FEMALE">Female</option><option value="OTHER">Other</option>
              </select>
            </div>
            <input className="input-field" placeholder="Mobile (+91-90000-XXXXX)" value={form.mobileNumber} onChange={(e) => setForm({ ...form, mobileNumber: e.target.value })} />
            <input className="input-field" placeholder="City" value={form.city} onChange={(e) => setForm({ ...form, city: e.target.value })} />
            <label className="flex items-center gap-2 text-xs text-slate-700">
              <input type="checkbox" checked={form.abhaLinked} onChange={(e) => setForm({ ...form, abhaLinked: e.target.checked })} />
              Link optional placeholder ABHA ID (DEMO-ABHA-XXXX-XXXX)
            </label>
            {form.abhaLinked && <input className="input-field font-mono" placeholder="DEMO-ABHA-9999-1234" value={form.abhaId} onChange={(e) => setForm({ ...form, abhaId: e.target.value })} />}
            {msg && <div className="text-xs text-rose-600">{msg}</div>}
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setShowNew(false)} className="btn-secondary">Cancel</button>
              <button type="submit" className="btn-primary">Save Patient</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
