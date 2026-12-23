import React, { useEffect, useState, useCallback } from 'react';
import { apiFetch, fmtDateTime } from '../lib/api';

export const AuditPage: React.FC = () => {
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [actor, setActor] = useState('');

  const load = useCallback(async () => {
    const q = new URLSearchParams({ page: String(page), size: '25' });
    if (actor) q.set('actor', actor);
    const res = await apiFetch(`/api/audit?${q}`);
    setRows(res.content || []);
    setTotal(res.totalElements || 0);
  }, [page, actor]);

  useEffect(() => { load(); }, [load]);

  return (
    <div className="space-y-5">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Audit Logs</h1>
        <p className="text-sm text-slate-500">Immutable record of administrative, booking, authentication, and AI analytics events.</p>
      </div>
      <div className="card p-4">
        <input className="input-field max-w-xs" placeholder="Filter by actor username..." value={actor} onChange={(e) => { setPage(0); setActor(e.target.value); }} />
      </div>
      <div className="card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr>
                <th className="th-cell">Timestamp</th>
                <th className="th-cell">Actor</th>
                <th className="th-cell">Role</th>
                <th className="th-cell">Action</th>
                <th className="th-cell">Entity</th>
                <th className="th-cell">Details</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((a) => (
                <tr key={a.id} className="hover:bg-slate-50/70">
                  <td className="td-cell text-xs whitespace-nowrap text-slate-500">{fmtDateTime(a.createdAt)}</td>
                  <td className="td-cell text-xs font-semibold text-slate-900">{a.actorUsername}</td>
                  <td className="td-cell text-xs text-slate-500">{a.actorRole}</td>
                  <td className="td-cell font-mono text-xs text-teal-800">{a.action}</td>
                  <td className="td-cell text-xs">{a.entityType}: <span className="font-mono">{a.entityId}</span></td>
                  <td className="td-cell text-xs max-w-md">{a.details}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="flex items-center justify-between border-t border-slate-100 px-4 py-3 text-xs text-slate-500">
          <span>Page {page + 1} · {total} entries</span>
          <div className="flex gap-2">
            <button disabled={page === 0} onClick={() => setPage(page - 1)} className="btn-secondary py-1 text-xs">Prev</button>
            <button disabled={(page + 1) * 25 >= total} onClick={() => setPage(page + 1)} className="btn-secondary py-1 text-xs">Next</button>
          </div>
        </div>
      </div>
    </div>
  );
};
