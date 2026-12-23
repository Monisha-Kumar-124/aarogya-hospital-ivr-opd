import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { HeartPulse, Lock, User, ExternalLink } from 'lucide-react';
import { resolveApiUrl, setSession } from '../lib/api';

const DEMO_ACCOUNTS = [
  { label: 'Super Admin', username: 'admin', password: 'Admin@123', desc: 'Full access incl. restricted KB' },
  { label: 'Hospital Admin', username: 'ops_admin', password: 'OpsAdmin@123', desc: 'Analytics, OPD, internal KB' },
  { label: 'Receptionist', username: 'reception', password: 'Reception@123', desc: 'Patients, tokens, public KB' },
  { label: 'Security Auditor', username: 'auditor', password: 'Auditor@123', desc: 'RAG, security probes, audits' },
];

export const LoginPage: React.FC = () => {
  const [username, setUsername] = useState('admin');
  const [password, setPassword] = useState('Admin@123');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const navigate = useNavigate();

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const res = await fetch(resolveApiUrl('/api/auth/login'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username, password }),
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        throw new Error(err.message || `Login failed (${res.status})`);
      }
      const data = await res.json();
      setSession(data.token, data.user);
      navigate('/');
    } catch (err: any) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4 py-12">
      <div className="w-full max-w-4xl grid grid-cols-1 md:grid-cols-2 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
        {/* Left Clinical Brand Panel */}
        <div className="flex flex-col justify-between bg-teal-800 p-8 text-white">
          <div>
            <div className="flex items-center gap-3 mb-8">
              <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-white/15">
                <HeartPulse className="h-6 w-6 text-white" />
              </div>
              <div>
                <h1 className="text-lg font-bold tracking-tight">Aarogya Multi-Specialty</h1>
                <p className="text-xs text-teal-200">AI-Powered Hospital IVR & OPD System</p>
              </div>
            </div>
            <h2 className="text-2xl font-bold leading-snug tracking-tight mb-3">
              Unified Administration, Analytics & Secure RAG
            </h2>
            <p className="text-sm text-teal-100 leading-relaxed">
              Monitor live patient queues, multilingual English/Tamil IVR calls, mock SMS notifications, and RBAC-protected hospital knowledge retrieval in real time.
            </p>
          </div>
          <div className="mt-8 rounded-xl bg-white/10 p-4 text-xs text-teal-50 space-y-2">
            <div className="font-semibold">Patient Simulator Available Separately</div>
            <p className="text-teal-200">Test a complete voice & keypad OPD booking call without logging in here.</p>
            <a href="../simulator/" target="_blank" rel="noreferrer" className="inline-flex items-center gap-1.5 font-semibold text-white underline underline-offset-4">
              Launch Virtual Phone Simulator <ExternalLink className="h-3.5 w-3.5" />
            </a>
          </div>
        </div>

        {/* Right Form Panel */}
        <div className="p-8">
          <h2 className="text-xl font-bold text-slate-900">Staff Sign In</h2>
          <p className="mt-1 text-sm text-slate-500">Enter your hospital credentials to access the dashboard.</p>

          <form onSubmit={submit} className="mt-6 space-y-4">
            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-700">Username</label>
              <div className="relative">
                <User className="absolute left-3 top-2.5 h-4 w-4 text-slate-400 pointer-events-none" />
                <input id="login-username" className="input-field !pl-10" value={username} onChange={(e) => setUsername(e.target.value)} required />
              </div>
            </div>
            <div>
              <label className="mb-1.5 block text-xs font-semibold text-slate-700">Password</label>
              <div className="relative">
                <Lock className="absolute left-3 top-2.5 h-4 w-4 text-slate-400 pointer-events-none" />
                <input id="login-password" type="password" className="input-field !pl-10" value={password} onChange={(e) => setPassword(e.target.value)} required />
              </div>
            </div>
            {error && <div className="rounded-lg bg-rose-50 px-3 py-2 text-xs font-medium text-rose-700 border border-rose-200">{error}</div>}
            <button id="login-submit" type="submit" disabled={loading} className="btn-primary w-full py-2.5">
              {loading ? 'Signing in...' : 'Sign In to Dashboard'}
            </button>
          </form>

          <div className="mt-6 border-t border-slate-100 pt-5">
            <div className="mb-2.5 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Development Demo Accounts (Quick Fill)
            </div>
            <div className="grid grid-cols-2 gap-2">
              {DEMO_ACCOUNTS.map((acc) => (
                <button
                  key={acc.username}
                  type="button"
                  onClick={() => { setUsername(acc.username); setPassword(acc.password); }}
                  className="rounded-lg border border-slate-200 bg-slate-50 p-2 text-left transition hover:border-teal-600/40 hover:bg-teal-50/40"
                >
                  <div className="text-xs font-semibold text-slate-800">{acc.label}</div>
                  <div className="text-[11px] text-slate-500">{acc.desc}</div>
                </button>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
