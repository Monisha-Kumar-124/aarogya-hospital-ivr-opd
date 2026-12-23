import React, { useState } from 'react';
import { NavLink, useNavigate } from 'react-router-dom';
import {
  Activity, Users, Ticket, Building2, PhoneCall, MessageSquare,
  BookOpen, ShieldCheck, FileText, Sparkles, LogOut, Menu, X, ExternalLink, HeartPulse,
} from 'lucide-react';
import { clearSession, getUser } from '../lib/api';

const NAV = [
  { to: '/', label: 'Hospital Overview', icon: Activity, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/assistant', label: 'Operations Assistant', icon: Sparkles, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/patients', label: 'Patients', icon: Users, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/tokens', label: 'OPD Tokens', icon: Ticket, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/departments', label: 'Departments & Doctors', icon: Building2, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/ivr', label: 'Call Center & IVR', icon: PhoneCall, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/sms', label: 'SMS Notifications', icon: MessageSquare, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'RECEPTIONIST', 'SECURITY_AUDITOR'] },
  { to: '/rag', label: 'Knowledge Base', icon: BookOpen, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'SECURITY_AUDITOR'] },
  { to: '/security', label: 'Security & Compliance', icon: ShieldCheck, roles: ['SUPER_ADMIN', 'HOSPITAL_ADMIN', 'SECURITY_AUDITOR'] },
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
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-teal-700 text-white shadow-sm">
              <HeartPulse className="h-5 w-5" />
            </div>
            <div>
              <div className="text-sm font-bold leading-tight text-slate-900">Aarogya Health</div>
              <div className="text-[11px] font-medium text-teal-700">Hospital Operations</div>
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
            <span>Patient Call Desk</span>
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
              Hospital Helpline: <span className="font-mono font-semibold text-slate-700">1800-XXX-XXXX</span>
            </div>
          </div>
          <div className="flex items-center gap-3">
            <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-medium ${liveConnected ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'}`}>
              <span className={`h-2 w-2 rounded-full ${liveConnected ? 'bg-emerald-500' : 'bg-amber-500'}`} />
              {liveConnected ? 'Live Updates' : 'Syncing'}
            </span>
          </div>
        </header>

        <main className="flex-1 p-4 lg:p-8 max-w-[1440px] w-full mx-auto flex flex-col">
          <div className="flex-1">{children}</div>
          <footer className="mt-10 border-t border-slate-200/70 pt-4 text-center text-[11px] text-slate-400">
            Aarogya Multi-Specialty Hospital · Simulated Hospital Management Portal (Mock Environment)
          </footer>
        </main>
      </div>
    </div>
  );
};
