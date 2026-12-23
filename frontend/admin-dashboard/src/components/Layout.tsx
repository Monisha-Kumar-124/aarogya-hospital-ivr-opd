import React, { useState } from 'react';
import { NavLink, useNavigate } from 'react-router-dom';
import {
  Activity, Users, Ticket, Building2, PhoneCall, MessageSquare,
  BookOpen, ShieldAlert, FileText, Sparkles, LogOut, Menu, X, ExternalLink, HeartPulse, Download,
} from 'lucide-react';
import { clearSession, getUser } from '../lib/api';

const NAV = [
  { to: '/', label: 'Hospital Overview', icon: Activity, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/assistant', label: 'AI Admin Assistant', icon: Sparkles, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/patients', label: 'Patients', icon: Users, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/tokens', label: 'OPD Tokens', icon: Ticket, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/departments', label: 'Departments & Doctors', icon: Building2, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/ivr', label: 'IVR Call Monitoring', icon: PhoneCall, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/sms', label: 'SMS Monitoring', icon: MessageSquare, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/rag', label: 'RAG Monitoring', icon: BookOpen, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'SECURITY_AUDITOR'] },
  { to: '/security', label: 'Security Monitoring', icon: ShieldAlert, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'SECURITY_AUDITOR'] },
  { to: '/audit', label: 'Audit Logs', icon: FileText, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'SECURITY_AUDITOR'] },
];

export const Layout: React.FC<{ children: React.ReactNode; liveConnected: boolean }> = ({ children, liveConnected }) => {
  const [mobileOpen, setMobileOpen] = useState(false);
  const navigate = useNavigate();
  const user = getUser();

  const logout = () => {
    clearSession();
    navigate('/login');
  };

  const navItems = NAV.filter((n) => !user || n.roles.includes(user.role));

  return (
    <div className="flex min-h-screen bg-slate-50">
      {/* Sidebar */}
      <aside className={`fixed inset-y-0 left-0 z-40 flex w-64 flex-col border-r border-slate-200 bg-white transition-transform lg:static lg:translate-x-0 ${mobileOpen ? 'translate-x-0' : '-translate-x-full'}`}>
        <div className="flex h-16 items-center justify-between border-b border-slate-100 px-5">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-teal-700 text-white">
              <HeartPulse className="h-5 w-5" />
            </div>
            <div>
              <div className="text-sm font-bold leading-tight text-slate-900">Aarogya Health</div>
              <div className="text-[11px] font-medium text-teal-700">AI IVR & OPD Command</div>
            </div>
          </div>
          <button onClick={() => setMobileOpen(false)} className="lg:hidden text-slate-500">
            <X className="h-5 w-5" />
          </button>
        </div>

        <nav className="flex-1 overflow-y-auto px-3 py-4 space-y-1">
          {navItems.map((item) => {
            const Icon = item.icon;
            return (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to === '/'}
                onClick={() => setMobileOpen(false)}
                className={({ isActive }) =>
                  `flex items-center gap-3 rounded-lg px-3 py-2.5 text-sm font-medium transition ${
                    isActive
                      ? 'bg-teal-50 text-teal-800 ring-1 ring-inset ring-teal-700/15'
                      : 'text-slate-600 hover:bg-slate-50 hover:text-slate-900'
                  }`
                }
              >
                <Icon className="h-4 w-4 shrink-0" />
                <span>{item.label}</span>
              </NavLink>
            );
          })}
        </nav>

        <div className="border-t border-slate-100 p-3 space-y-2">
          <a
            href="../simulator/"
            target="_blank"
            rel="noreferrer"
            className="flex items-center justify-between rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-100 transition"
          >
            <span>Open Virtual Phone</span>
            <ExternalLink className="h-3.5 w-3.5 text-teal-700" />
          </a>
          <div className="flex items-center justify-between rounded-lg px-2 py-1.5">
            <div className="min-w-0">
              <div className="truncate text-xs font-semibold text-slate-900">{user?.fullName || 'Staff'}</div>
              <div className="text-[11px] text-slate-500">{user?.role?.replace(/_/g, ' ')}</div>
            </div>
            <button onClick={logout} title="Sign Out" className="rounded-md p-1.5 text-slate-400 hover:bg-slate-100 hover:text-rose-600">
              <LogOut className="h-4 w-4" />
            </button>
          </div>
        </div>
      </aside>

      {/* Main Content */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex h-16 items-center justify-between border-b border-slate-200 bg-white/95 px-4 backdrop-blur lg:px-8">
          <div className="flex items-center gap-3">
            <button onClick={() => setMobileOpen(true)} className="rounded-md p-2 text-slate-600 hover:bg-slate-100 lg:hidden">
              <Menu className="h-5 w-5" />
            </button>
            <div className="text-xs text-slate-500 hidden sm:block">
              IVR Demo Helpline: <span className="font-mono font-semibold text-slate-700">1800-XXX-XXXX</span>
              <span className="ml-1 text-[11px] text-slate-400">(Placeholder)</span>
            </div>
          </div>
          <div className="flex items-center gap-3">
            <a
              href="downloads/Aarogya_Hospital_IVR_OPD_Complete_Project.zip"
              download
              className="inline-flex items-center gap-1.5 rounded-lg border border-teal-700/25 bg-teal-50 px-3 py-1.5 text-xs font-semibold text-teal-800 hover:bg-teal-100 transition"
            >
              <Download className="h-3.5 w-3.5" /> Download Source ZIP
            </a>
            <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-medium ${liveConnected ? 'bg-emerald-50 text-emerald-700' : 'bg-amber-50 text-amber-700'}`}>
              <span className={`h-2 w-2 rounded-full ${liveConnected ? 'bg-emerald-500' : 'bg-amber-500'}`} />
              {liveConnected ? 'Live Sync (SSE)' : 'Auto-Sync (10s)'}
            </span>
          </div>
        </header>

        <main className="flex-1 p-4 lg:p-8 max-w-[1440px] w-full mx-auto">
          {children}
        </main>
      </div>
    </div>
  );
};
