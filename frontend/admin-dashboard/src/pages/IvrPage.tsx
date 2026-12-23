import React, { useEffect, useState, useCallback } from 'react';
import { X, MessageSquareText } from 'lucide-react';
import { apiFetch, fmtDateTime, getUser } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

export const IvrPage: React.FC<{ refreshTick: number }> = ({ refreshTick }) => {
  const [stats, setStats] = useState<any>({});
  const [rows, setRows] = useState<any[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [status, setStatus] = useState('');
  const [language, setLanguage] = useState('');
  const [transcript, setTranscript] = useState<any>(null);
  const user = getUser();
  const canReadTranscript = user?.role !== 'RECEPTIONIST';

  const load = useCallback(async () => {
    const q = new URLSearchParams({ page: String(page), size: '15' });
    if (status) q.set('status', status);
    if (language) q.set('language', language);
    const [st, list] = await Promise.all([apiFetch('/api/ivr/stats'), apiFetch(`/api/ivr/sessions?${q}`)]);
    setStats(st);
    setRows(list.content || []);
    setTotal(list.totalElements || 0);
  }, [page, status, language]);

  useEffect(() => { load(); }, [load, refreshTick]);

  const viewTranscript = async (id: number) => {
    try {
      setTranscript(await apiFetch(`/api/ivr/sessions/${id}`));
    } catch (e: any) {
      alert(e.message);
    }
  };

  return (
    <div className="space-y-5">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">IVR Call Monitoring</h1>
        <p className="text-sm text-slate-500">Live and historical English, Tamil, and code-mixed calls from the simulator and telephony adapters.</p>
      </div>

      <div className="grid grid-cols-2 lg:grid-cols-5 gap-4">
        {[
          ['Total Calls', stats.total ?? 0, 'text-slate-900'],
          ['Active', stats.active ?? 0, 'text-sky-700'],
          ['Completed', stats.completed ?? 0, 'text-emerald-700'],
          ['Failed', stats.failed ?? 0, 'text-rose-700'],
          ['Avg Duration', `${stats.averageDurationSeconds ?? 0}s`, 'text-teal-700'],
        ].map(([label, val, cls]) => (
          <div key={String(label)} className="card p-4">
            <div className="text-xs font-semibold uppercase text-slate-500">{label}</div>
            <div className={`mt-1 text-2xl font-bold ${cls}`}>{val}</div>
          </div>
        ))}
      </div>

      <div className="card p-4 flex flex-wrap gap-3">
        <select className="input-field w-auto" value={status} onChange={(e) => { setPage(0); setStatus(e.target.value); }}>
          <option value="">All Call Statuses</option>
          <option value="ACTIVE">Active</option>
          <option value="COMPLETED">Completed</option>
          <option value="FAILED">Failed</option>
          <option value="ABANDONED">Abandoned</option>
        </select>
        <select className="input-field w-auto" value={language} onChange={(e) => { setPage(0); setLanguage(e.target.value); }}>
          <option value="">All Languages</option>
          <option value="en">English (en)</option>
          <option value="ta">Tamil (ta)</option>
          <option value="en-ta">Tanglish (en-ta)</option>
        </select>
      </div>

      <div className="card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr>
                <th className="th-cell">Call SID</th>
                <th className="th-cell">Caller</th>
                <th className="th-cell">Language</th>
                <th className="th-cell">Stage</th>
                <th className="th-cell">Duration</th>
                <th className="th-cell">Booked Token</th>
                <th className="th-cell">Status</th>
                <th className="th-cell">Transcript</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((s) => (
                <tr key={s.id} className="hover:bg-slate-50/70">
                  <td className="td-cell font-mono text-xs font-semibold text-teal-800">{s.callSid}</td>
                  <td className="td-cell font-mono text-xs">{s.callerMobile}</td>
                  <td className="td-cell"><StatusBadge value={s.selectedLanguage} /></td>
                  <td className="td-cell text-xs">{s.currentStage.replace(/_/g, ' ')}</td>
                  <td className="td-cell text-xs">{s.durationSeconds}s</td>
                  <td className="td-cell font-mono text-xs text-emerald-700">{s.bookedTokenNumber || '—'}</td>
                  <td className="td-cell"><StatusBadge value={s.callStatus} /></td>
                  <td className="td-cell">
                    {canReadTranscript ? (
                      <button onClick={() => viewTranscript(s.id)} className="inline-flex items-center gap-1 text-xs font-semibold text-teal-700 hover:underline">
                        <MessageSquareText className="h-3.5 w-3.5" /> View
                      </button>
                    ) : <span className="text-[11px] text-slate-400">Restricted</span>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="flex items-center justify-between border-t border-slate-100 px-4 py-3 text-xs text-slate-500">
          <span>Page {page + 1} · {total} sessions</span>
          <div className="flex gap-2">
            <button disabled={page === 0} onClick={() => setPage(page - 1)} className="btn-secondary py-1 text-xs">Prev</button>
            <button disabled={(page + 1) * 15 >= total} onClick={() => setPage(page + 1)} className="btn-secondary py-1 text-xs">Next</button>
          </div>
        </div>
      </div>

      {transcript && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/35 p-4">
          <div className="w-full max-w-2xl max-h-[85vh] flex flex-col card overflow-hidden">
            <div className="flex items-center justify-between border-b border-slate-100 px-5 py-4">
              <div>
                <h2 className="text-base font-bold text-slate-900">Call Transcript · {transcript.callSid}</h2>
                <p className="text-xs text-slate-500">{fmtDateTime(transcript.startedAt)} · {transcript.selectedLanguage} · {transcript.callStatus}</p>
              </div>
              <button onClick={() => setTranscript(null)}><X className="h-5 w-5 text-slate-400" /></button>
            </div>
            <div className="flex-1 overflow-y-auto p-5 space-y-3 bg-slate-50">
              {(transcript.turns || []).map((t: any) => (
                <div key={t.turnIndex} className={`flex ${t.speaker === 'PATIENT' ? 'justify-end' : 'justify-start'}`}>
                  <div className={`max-w-[82%] rounded-xl px-3.5 py-2.5 text-sm shadow-sm ${t.speaker === 'PATIENT' ? 'bg-teal-700 text-white' : 'bg-white border border-slate-200 text-slate-800'}`}>
                    <div className={`text-[10px] font-semibold uppercase mb-0.5 ${t.speaker === 'PATIENT' ? 'text-teal-200' : 'text-slate-400'}`}>
                      {t.speaker} · {t.stage} · {t.intent || '—'}
                    </div>
                    <div>{t.text}</div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
