import React, { useEffect, useState, useCallback } from 'react';
import { Search, Plus, X, Ban } from 'lucide-react';
import { apiFetch } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

export const TokensPage: React.FC<{ refreshTick: number }> = ({ refreshTick }) => {
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [deptCode, setDeptCode] = useState('');
  const [status, setStatus] = useState('');
  const [departments, setDepartments] = useState<any[]>([]);
  const [showBook, setShowBook] = useState(false);
  const [bookForm, setBookForm] = useState({ patientId: '1', departmentCode: 'GEN', bookingDate: new Date().toISOString().slice(0, 10), notes: '' });
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    const q = new URLSearchParams({ page: String(page), size: '15' });
    if (search) q.set('search', search);
    if (deptCode) q.set('deptCode', deptCode);
    if (status) q.set('status', status);
    const res = await apiFetch(`/api/tokens?${q}`);
    setRows(res.content || []);
    setTotal(res.totalElements || 0);
  }, [page, search, deptCode, status]);

  useEffect(() => { load(); }, [load, refreshTick]);
  useEffect(() => { apiFetch('/api/departments').then(setDepartments).catch(() => {}); }, []);

  const book = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    try {
      await apiFetch('/api/tokens', { method: 'POST', body: JSON.stringify({ ...bookForm, patientId: Number(bookForm.patientId) }) });
      setShowBook(false);
      load();
    } catch (err: any) {
      setError(err.message);
    }
  };

  const cancel = async (id: number) => {
    const reason = window.prompt('Reason for cancelling this token:', 'Patient requested reschedule');
    if (!reason) return;
    try {
      await apiFetch(`/api/tokens/${id}/cancel`, { method: 'POST', body: JSON.stringify({ reason }) });
      load();
    } catch (err: any) {
      alert(err.message);
    }
  };

  const setTokenStatus = async (id: number, next: string) => {
    try {
      await apiFetch(`/api/tokens/${id}/status`, { method: 'PATCH', body: JSON.stringify({ status: next }) });
      load();
    } catch (err: any) {
      alert(err.message);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">OPD Token Management</h1>
          <p className="text-sm text-slate-500">{total} tokens · concurrency-safe queue numbering with duplicate booking protection.</p>
        </div>
        <button onClick={() => setShowBook(true)} className="btn-primary">
          <Plus className="h-4 w-4" /> Book OPD Token
        </button>
      </div>

      <div className="card p-4 flex flex-wrap gap-3">
        <div className="relative flex-1 min-w-[220px]">
          <Search className="absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
          <input className="input-field pl-9" placeholder="Search token number or patient name..." value={search} onChange={(e) => { setPage(0); setSearch(e.target.value); }} />
        </div>
        <select className="input-field w-auto" value={deptCode} onChange={(e) => { setPage(0); setDeptCode(e.target.value); }}>
          <option value="">All Departments</option>
          {departments.map((d) => <option key={d.code} value={d.code}>{d.name}</option>)}
        </select>
        <select className="input-field w-auto" value={status} onChange={(e) => { setPage(0); setStatus(e.target.value); }}>
          <option value="">All Statuses</option>
          {['BOOKED', 'CHECKED_IN', 'IN_CONSULTATION', 'COMPLETED', 'CANCELLED', 'NO_SHOW'].map((s) => (
            <option key={s} value={s}>{s.replace(/_/g, ' ')}</option>
          ))}
        </select>
      </div>

      <div className="card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr>
                <th className="th-cell">Token #</th>
                <th className="th-cell">Patient</th>
                <th className="th-cell">Department / Doctor</th>
                <th className="th-cell">Date</th>
                <th className="th-cell">Queue</th>
                <th className="th-cell">Source</th>
                <th className="th-cell">Status</th>
                <th className="th-cell">Actions</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((t) => (
                <tr key={t.id} className="hover:bg-slate-50/70">
                  <td className="td-cell font-mono text-xs font-semibold text-teal-800">{t.tokenNumber}</td>
                  <td className="td-cell">
                    <div className="font-medium text-slate-900">{t.patientName}</div>
                    <div className="text-[11px] font-mono text-slate-400">{t.patientCode}</div>
                  </td>
                  <td className="td-cell">
                    <div>{t.departmentName}</div>
                    <div className="text-[11px] text-slate-500">{t.doctorName}</div>
                  </td>
                  <td className="td-cell text-xs">{t.bookingDate}</td>
                  <td className="td-cell font-semibold">#{t.queuePosition}</td>
                  <td className="td-cell text-xs">{t.bookingSource}</td>
                  <td className="td-cell"><StatusBadge value={t.status} /></td>
                  <td className="td-cell">
                    <div className="flex items-center gap-1.5">
                      {t.status === 'BOOKED' && (
                        <button onClick={() => setTokenStatus(t.id, 'CHECKED_IN')} className="rounded bg-teal-50 px-2 py-1 text-[11px] font-semibold text-teal-700 hover:bg-teal-100">Check In</button>
                      )}
                      {t.status === 'CHECKED_IN' && (
                        <button onClick={() => setTokenStatus(t.id, 'IN_CONSULTATION')} className="rounded bg-sky-50 px-2 py-1 text-[11px] font-semibold text-sky-700 hover:bg-sky-100">Consult</button>
                      )}
                      {t.status === 'IN_CONSULTATION' && (
                        <button onClick={() => setTokenStatus(t.id, 'COMPLETED')} className="rounded bg-emerald-50 px-2 py-1 text-[11px] font-semibold text-emerald-700 hover:bg-emerald-100">Complete</button>
                      )}
                      {['BOOKED', 'CHECKED_IN'].includes(t.status) && (
                        <button onClick={() => cancel(t.id)} title="Cancel Token" className="rounded p-1 text-rose-500 hover:bg-rose-50"><Ban className="h-3.5 w-3.5" /></button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="flex items-center justify-between border-t border-slate-100 px-4 py-3 text-xs text-slate-500">
          <span>Page {page + 1} · {total} tokens</span>
          <div className="flex gap-2">
            <button disabled={page === 0} onClick={() => setPage(page - 1)} className="btn-secondary py-1 text-xs">Prev</button>
            <button disabled={(page + 1) * 15 >= total} onClick={() => setPage(page + 1)} className="btn-secondary py-1 text-xs">Next</button>
          </div>
        </div>
      </div>

      {showBook && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/30 p-4">
          <form onSubmit={book} className="w-full max-w-md card p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-bold text-slate-900">Book OPD Token</h2>
              <button type="button" onClick={() => setShowBook(false)}><X className="h-5 w-5 text-slate-400" /></button>
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-600">Patient Numeric ID</label>
              <input className="input-field mt-1" type="number" required value={bookForm.patientId} onChange={(e) => setBookForm({ ...bookForm, patientId: e.target.value })} />
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-600">Department</label>
              <select className="input-field mt-1" value={bookForm.departmentCode} onChange={(e) => setBookForm({ ...bookForm, departmentCode: e.target.value })}>
                {departments.map((d) => <option key={d.code} value={d.code}>{d.name} ({d.remainingToday} left today)</option>)}
              </select>
            </div>
            <div>
              <label className="text-xs font-semibold text-slate-600">Booking Date</label>
              <input className="input-field mt-1" type="date" required value={bookForm.bookingDate} onChange={(e) => setBookForm({ ...bookForm, bookingDate: e.target.value })} />
            </div>
            <input className="input-field" placeholder="Notes (optional)" value={bookForm.notes} onChange={(e) => setBookForm({ ...bookForm, notes: e.target.value })} />
            {error && <div className="rounded bg-rose-50 p-2 text-xs text-rose-700 border border-rose-200">{error}</div>}
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setShowBook(false)} className="btn-secondary">Cancel</button>
              <button type="submit" className="btn-primary">Generate Token</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
