import React from 'react';

const STYLE_MAP: Record<string, string> = {
  ACTIVE: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  COMPLETED: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  DELIVERED: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  OK: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  BOOKED: 'bg-sky-50 text-sky-700 ring-sky-600/20',
  CHECKED_IN: 'bg-teal-50 text-teal-700 ring-teal-600/20',
  IN_CONSULTATION: 'bg-amber-50 text-amber-700 ring-amber-600/20',
  PENDING_VERIFICATION: 'bg-amber-50 text-amber-700 ring-amber-600/20',
  SENT: 'bg-sky-50 text-sky-700 ring-sky-600/20',
  ABANDONED: 'bg-slate-100 text-slate-600 ring-slate-500/20',
  NO_SHOW: 'bg-slate-100 text-slate-600 ring-slate-500/20',
  CANCELLED: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  FAILED: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  DUPLICATE_FLAGGED: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  HIGH: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  CRITICAL: 'bg-red-100 text-red-800 ring-red-700/30',
  MEDIUM: 'bg-amber-50 text-amber-700 ring-amber-600/20',
  LOW: 'bg-sky-50 text-sky-700 ring-sky-600/20',
  OPEN: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  REVIEWED: 'bg-amber-50 text-amber-700 ring-amber-600/20',
  RESOLVED: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  REFUSED: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  BLOCKED: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  FLAGGED: 'bg-red-100 text-red-800 ring-red-700/30',
  public: 'bg-emerald-50 text-emerald-700 ring-emerald-600/20',
  internal: 'bg-sky-50 text-sky-700 ring-sky-600/20',
  restricted: 'bg-rose-50 text-rose-700 ring-rose-600/20',
  en: 'bg-slate-100 text-slate-700 ring-slate-500/20',
  ta: 'bg-teal-50 text-teal-700 ring-teal-600/20',
  'en-ta': 'bg-amber-50 text-amber-700 ring-amber-600/20',
};

export const StatusBadge: React.FC<{ value?: string | null; label?: string }> = ({ value, label }) => {
  const key = value || 'UNKNOWN';
  const cls = STYLE_MAP[key] || 'bg-slate-100 text-slate-600 ring-slate-400/20';
  return (
    <span className={`inline-flex items-center rounded-md px-2 py-0.5 text-xs font-medium ring-1 ring-inset ${cls}`}>
      {label || key.replace(/_/g, ' ')}
    </span>
  );
};
