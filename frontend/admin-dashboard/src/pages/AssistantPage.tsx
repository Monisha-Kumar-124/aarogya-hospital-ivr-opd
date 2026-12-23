import React, { useState, useRef, useEffect } from 'react';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { Sparkles, Send, Database, BookOpen, ShieldAlert, RotateCcw, FileText } from 'lucide-react';
import { apiFetch } from '../lib/api';
import { DynamicChart, ChartSpec } from '../components/DynamicChart';
import { StatusBadge } from '../components/StatusBadge';

interface Message {
  role: 'user' | 'assistant';
  content: string;
  dataSources?: string[];
  citations?: { docId: string; title: string; section: string; accessLevel: string; score: number }[];
  chart?: ChartSpec | null;
  securityStatus?: string;
  followUps?: string[];
}

const STARTER_PROMPTS = [
  "Summarize today's hospital activity",
  'Show department-wise patient registrations this month',
  'Generate a line chart of daily token bookings',
  'Compare cancellations across departments',
  'Show IVR calls by language',
  'Compare this week with last week',
  'What is the patient registration and ABHA linkage policy?',
  'Explain the OPD token cancellation procedure',
];

export const AssistantPage: React.FC = () => {
  const [messages, setMessages] = useState<Message[]>([]);
  const [input, setInput] = useState('');
  const [loading, setLoading] = useState(false);
  const [convId, setConvId] = useState(() => `conv-${Date.now()}`);
  const endRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, loading]);

  const send = async (textOverride?: string) => {
    const query = (textOverride ?? input).trim();
    if (!query || loading) return;
    setInput('');
    setMessages((prev) => [...prev, { role: 'user', content: query }]);
    setLoading(true);
    try {
      const res = await apiFetch('/api/assistant/chat', {
        method: 'POST',
        body: JSON.stringify({ message: query, conversationId: convId }),
      });
      setMessages((prev) => [
        ...prev,
        {
          role: 'assistant',
          content: res.answer,
          dataSources: res.dataSources || [],
          citations: res.citations || [],
          chart: res.chart || null,
          securityStatus: res.securityStatus,
          followUps: res.followUps || [],
        },
      ]);
    } catch (e: any) {
      setMessages((prev) => [
        ...prev,
        { role: 'assistant', content: `Unable to reach AI Admin Assistant: ${e.message}`, securityStatus: 'ERROR' },
      ]);
    } finally {
      setLoading(false);
    }
  };

  const resetChat = () => {
    setMessages([]);
    setConvId(`conv-${Date.now()}`);
  };

  return (
    <div className="flex flex-col h-[calc(100vh-8rem)] max-w-5xl mx-auto">
      <div className="flex items-center justify-between mb-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 flex items-center gap-2">
            <Sparkles className="h-6 w-6 text-teal-700" /> AI Admin Assistant
          </h1>
          <p className="text-sm text-slate-500">
            Ask Gemini-style analytics, dynamic charts, and RBAC-protected hospital policy RAG — zero fabricated numbers.
          </p>
        </div>
        {messages.length > 0 && (
          <button onClick={resetChat} className="btn-secondary">
            <RotateCcw className="h-4 w-4" /> New Thread
          </button>
        )}
      </div>

      {/* Chat Panel */}
      <div className="card flex-1 flex flex-col overflow-hidden">
        <div className="flex-1 overflow-y-auto p-5 space-y-5">
          {messages.length === 0 ? (
            <div className="flex flex-col items-center justify-center h-full text-center py-8">
              <div className="h-12 w-12 rounded-2xl bg-teal-50 text-teal-700 flex items-center justify-center mb-4">
                <Sparkles className="h-6 w-6" />
              </div>
              <h2 className="text-lg font-bold text-slate-900">Ask anything about Aarogya Hospital</h2>
              <p className="mt-1 max-w-lg text-sm text-slate-500">
                Backed by allow-listed read-only MySQL analytics templates and ChromaDB semantic search over hospital policies.
              </p>
              <div className="mt-6 grid grid-cols-1 sm:grid-cols-2 gap-2.5 w-full max-w-2xl text-left">
                {STARTER_PROMPTS.map((p) => (
                  <button
                    key={p}
                    onClick={() => send(p)}
                    className="rounded-xl border border-slate-200 bg-slate-50/70 px-4 py-3 text-xs font-medium text-slate-700 transition hover:border-teal-600/40 hover:bg-teal-50/40"
                  >
                    {p}
                  </button>
                ))}
              </div>
            </div>
          ) : (
            messages.map((m, idx) => (
              <div key={idx} className={`flex ${m.role === 'user' ? 'justify-end' : 'justify-start'}`}>
                {m.role === 'user' ? (
                  <div className="max-w-[80%] rounded-2xl rounded-br-sm bg-teal-700 px-4 py-2.5 text-sm text-white shadow-sm">
                    {m.content}
                  </div>
                ) : (
                  <div className="w-full max-w-[92%] rounded-2xl rounded-bl-sm border border-slate-200 bg-white p-4 shadow-sm space-y-3">
                    {/* Source & Security Pills */}
                    <div className="flex flex-wrap items-center gap-2">
                      {(m.dataSources || []).map((ds) => (
                        <span key={ds} className="inline-flex items-center gap-1 rounded-full bg-slate-100 px-2.5 py-0.5 text-[11px] font-semibold text-slate-600">
                          {ds.includes('Analytics') ? <Database className="h-3 w-3 text-teal-700" /> : ds.includes('RAG') ? <BookOpen className="h-3 w-3 text-sky-700" /> : <ShieldAlert className="h-3 w-3 text-rose-600" />}
                          {ds}
                        </span>
                      ))}
                      {m.securityStatus && m.securityStatus !== 'OK' && (
                        <StatusBadge value={m.securityStatus === 'BLOCKED' ? 'HIGH' : 'MEDIUM'} label={`Security: ${m.securityStatus}`} />
                      )}
                    </div>

                    {/* Markdown Response */}
                    <div className="prose prose-sm max-w-none text-slate-800 prose-headings:text-slate-900 prose-strong:text-slate-900 prose-li:my-0.5">
                      <ReactMarkdown remarkPlugins={[remarkGfm]}>{m.content}</ReactMarkdown>
                    </div>

                    {/* Inline Dynamic Chart */}
                    {m.chart && <DynamicChart spec={m.chart} />}

                    {/* Source Citations */}
                    {m.citations && m.citations.length > 0 && (
                      <div className="rounded-lg bg-slate-50 border border-slate-200 p-3">
                        <div className="mb-1.5 flex items-center gap-1.5 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                          <FileText className="h-3.5 w-3.5" /> Source Citations
                        </div>
                        <div className="flex flex-wrap gap-2">
                          {m.citations.map((c, ci) => (
                            <div key={ci} className="rounded-md border border-slate-200 bg-white px-2.5 py-1 text-xs">
                              <span className="font-mono text-[11px] font-semibold text-teal-700">{c.docId}</span>{' '}
                              <span className="font-medium text-slate-800">{c.title}</span>{' '}
                              <span className="text-slate-400">({c.section} · {c.accessLevel})</span>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}

                    {/* Follow-up suggestions */}
                    {idx === messages.length - 1 && m.followUps && m.followUps.length > 0 && (
                      <div className="flex flex-wrap gap-2 pt-1">
                        {m.followUps.map((f) => (
                          <button
                            key={f}
                            onClick={() => send(f)}
                            className="rounded-full border border-teal-700/25 bg-teal-50/50 px-3 py-1 text-xs font-medium text-teal-800 hover:bg-teal-100/70 transition"
                          >
                            {f}
                          </button>
                        ))}
                      </div>
                    )}
                  </div>
                )}
              </div>
            ))
          )}
          {loading && (
            <div className="flex justify-start">
              <div className="rounded-2xl border border-slate-200 bg-white px-4 py-3 text-sm text-slate-500 flex items-center gap-2">
                <span className="h-2 w-2 rounded-full bg-teal-600 animate-pulse" />
                Querying live analytics & secure knowledge base...
              </div>
            </div>
          )}
          <div ref={endRef} />
        </div>

        {/* Input Bar */}
        <form
          onSubmit={(e) => { e.preventDefault(); send(); }}
          className="border-t border-slate-200 bg-slate-50 p-3 flex items-center gap-2"
        >
          <input
            id="assistant-input"
            className="input-field bg-white"
            placeholder="Ask about today's OPD tokens, request a chart, or ask a hospital policy question..."
            value={input}
            onChange={(e) => setInput(e.target.value)}
          />
          <button id="assistant-send" type="submit" disabled={loading || !input.trim()} className="btn-primary px-4 py-2 shrink-0">
            <Send className="h-4 w-4" /> Ask
          </button>
        </form>
      </div>
    </div>
  );
};
