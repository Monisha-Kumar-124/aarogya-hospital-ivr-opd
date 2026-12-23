import React, { useEffect, useState } from 'react';
import { RefreshCw, BookOpen } from 'lucide-react';
import { apiFetch, fmtDateTime, getUser } from '../lib/api';
import { StatusBadge } from '../components/StatusBadge';

export const RagPage: React.FC = () => {
  const [docs, setDocs] = useState<any[]>([]);
  const [logs, setLogs] = useState<any[]>([]);
  const [levelFilter, setLevelFilter] = useState('');
  const [indexing, setIndexing] = useState(false);
  const [toast, setToast] = useState('');
  const user = getUser();

  const load = async () => {
    const [d, l] = await Promise.all([apiFetch('/api/rag/documents'), apiFetch('/api/rag/logs?size=25')]);
    setDocs(d.documents || []);
    setLogs(l.content || []);
  };

  useEffect(() => { load(); }, []);

  const reindex = async () => {
    setIndexing(true);
    setToast('');
    try {
      const res = await apiFetch('/api/rag/ingest', { method: 'POST', body: JSON.stringify({ includeSecurityTests: true }) });
      setToast(`Indexed ${res.main?.documents ?? 0} operational docs (${res.main?.chunks ?? 0} chunks) into ChromaDB.`);
      load();
    } catch (e: any) {
      setToast(`Re-index failed: ${e.message}`);
    } finally {
      setIndexing(false);
    }
  };

  const filteredDocs = docs.filter((d) => !levelFilter || d.accessLevel === levelFilter);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">RAG Monitoring</h1>
          <p className="text-sm text-slate-500">ChromaDB knowledge base documents, classification levels, and audited retrieval logs.</p>
        </div>
        {user?.role === 'SUPER_ADMIN' && (
          <button onClick={reindex} disabled={indexing} className="btn-primary">
            <RefreshCw className={`h-4 w-4 ${indexing ? 'animate-spin' : ''}`} /> {indexing ? 'Indexing...' : 'Re-Index Knowledge Base'}
          </button>
        )}
      </div>

      {toast && <div className="rounded-lg border border-teal-200 bg-teal-50 px-4 py-2.5 text-sm text-teal-800">{toast}</div>}

      <div className="card overflow-hidden">
        <div className="border-b border-slate-100 px-5 py-4 flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-sm font-bold text-slate-900 flex items-center gap-2"><BookOpen className="h-4 w-4 text-teal-700" /> Indexed Knowledge Base ({filteredDocs.length})</h2>
          <select className="input-field w-auto py-1 text-xs" value={levelFilter} onChange={(e) => setLevelFilter(e.target.value)}>
            <option value="">All Access Levels</option>
            <option value="public">public</option>
            <option value="internal">internal</option>
            <option value="restricted">restricted</option>
          </select>
        </div>
        <div className="overflow-x-auto max-h-96 overflow-y-auto">
          <table className="w-full">
            <thead className="sticky top-0">
              <tr>
                <th className="th-cell">Doc ID</th>
                <th className="th-cell">Title</th>
                <th className="th-cell">Category</th>
                <th className="th-cell">Access Level</th>
                <th className="th-cell">Department</th>
                <th className="th-cell">Your Access</th>
              </tr>
            </thead>
            <tbody>
              {filteredDocs.map((d) => (
                <tr key={d.docId} className="hover:bg-slate-50/70">
                  <td className="td-cell font-mono text-xs font-semibold text-teal-800">{d.docId}</td>
                  <td className="td-cell font-medium text-slate-900">{d.title}</td>
                  <td className="td-cell text-xs">{d.category}</td>
                  <td className="td-cell"><StatusBadge value={d.accessLevel} /></td>
                  <td className="td-cell text-xs">{d.department}</td>
                  <td className="td-cell text-xs font-semibold">{d.accessibleToRole ? <span className="text-emerald-700">Allowed</span> : <span className="text-rose-600">Blocked (RBAC)</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card overflow-hidden">
        <div className="border-b border-slate-100 px-5 py-4">
          <h2 className="text-sm font-bold text-slate-900">Retrieval Query History ({logs.length})</h2>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr>
                <th className="th-cell">Time</th>
                <th className="th-cell">Actor / Role</th>
                <th className="th-cell">Query</th>
                <th className="th-cell">Allowed Levels</th>
                <th className="th-cell">Sources</th>
                <th className="th-cell">Latency</th>
                <th className="th-cell">Status</th>
              </tr>
            </thead>
            <tbody>
              {logs.map((l) => (
                <tr key={l.id} className="hover:bg-slate-50/70">
                  <td className="td-cell text-xs whitespace-nowrap text-slate-500">{fmtDateTime(l.createdAt)}</td>
                  <td className="td-cell text-xs"><div className="font-semibold">{l.actorUsername}</div><div className="text-slate-400">{l.actorRole}</div></td>
                  <td className="td-cell text-xs max-w-xs truncate">{l.queryText}</td>
                  <td className="td-cell font-mono text-[11px]">{l.allowedLevels}</td>
                  <td className="td-cell font-mono text-[11px]">{l.sourcesJson}</td>
                  <td className="td-cell text-xs">{l.latencyMs}ms</td>
                  <td className="td-cell"><StatusBadge value={l.securityFlagged ? 'HIGH' : 'OK'} label={l.retrievalStatus} /></td>
                </tr>
              ))}
              {logs.length === 0 && <tr><td colSpan={7} className="py-8 text-center text-xs text-slate-400">No RAG retrieval queries logged yet.</td></tr>}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
