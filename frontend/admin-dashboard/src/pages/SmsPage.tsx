import React, { useEffect, useState, useCallback } from 'react';
import { apiFetch, fmtDateTime } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

export const SmsPage: React.FC<{ refreshTick: number }> = ({ refreshTick }) => {
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [type, setType] = useState('');
  const [status, setStatus] = useState('');

  const load = useCallback(async () => {
    const q = new URLSearchParams({ page: String(page), size: '20' });
    if (type) q.set('type', type);
    if (status) q.set('status', status);
    const res = await apiFetch(`/api/sms?${q}`);
    setRows(res.content || []);
    setTotal(res.totalElements || 0);
  }, [page, type, status]);

  useEffect(() => { load(); }, [load, refreshTick]);

  return (
    <div className="space-y-5">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">SMS Notifications</h1>
        <p className="text-sm text-slate-500">Appointment confirmation, cancellation, and registration delivery logs.</p>
      </div>
      <div className="card p-4 flex flex-wrap gap-3">
        <select className="input-field w-auto" value={type} onChange={(e) => { setPage(0); setType(e.target.value); }}>
          <option value="">All Message Types</option>
          <option value="TOKEN_CONFIRMATION">Token Confirmation</option>
          <option value="TOKEN_CANCELLATION">Token Cancellation</option>
          <option value="REGISTRATION">Registration</option>
          <option value="OTP">Verification (Legacy)</option>
        </select>
        <select className="input-field w-auto" value={status} onChange={(e) => { setPage(0); setStatus(e.target.value); }}>
          <option value="">All Statuses</option>
          <option value="DELIVERED">Delivered</option>
          <option value="SENT">Sent</option>
          <option value="FAILED">Failed</option>
        </select>
      </div>
      <div className="card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr>
                <th className="th-cell">Timestamp</th>
                <th className="th-cell">Recipient</th>
                <th className="th-cell">Type</th>
                <th className="th-cell">Token</th>
                <th className="th-cell">Message</th>
                <th className="th-cell">Provider</th>
                <th className="th-cell">Status</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((s) => (
                <tr key={s.id} className="hover:bg-slate-50/70">
                  <td className="td-cell text-xs whitespace-nowrap text-slate-500">{fmtDateTime(s.sentAt)}</td>
                  <td className="td-cell font-mono text-xs">{s.recipientMobile}</td>
                  <td className="td-cell text-xs font-semibold">{s.messageType.replace(/_/g, ' ')}</td>
                  <td className="td-cell font-mono text-xs text-teal-800">{s.tokenNumber || '—'}</td>
                  <td className="td-cell text-xs max-w-md">{s.messageBody}</td>
                  <td className="td-cell text-xs uppercase text-slate-500">{s.provider}</td>
                  <td className="td-cell"><StatusBadge value={s.status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="flex items-center justify-between border-t border-slate-100 px-4 py-3 text-xs text-slate-500">
          <span>Page {page + 1} · {total} messages</span>
          <div className="flex gap-2">
            <button disabled={page === 0} onClick={() => setPage(page - 1)} className="btn-secondary py-1 text-xs">Prev</button>
            <button disabled={(page + 1) * 20 >= total} onClick={() => setPage(page + 1)} className="btn-secondary py-1 text-xs">Next</button>
          </div>
        </div>
      </div>
    </div>
  );
};
