import React, { useEffect, useRef, useState } from 'react';
import {
  Phone, PhoneOff, Mic, MicOff, Volume2, VolumeX, Send, MessageSquare,
  Ticket, Signal, BatteryFull, ExternalLink, HeartPulse, CheckCircle2, Play, Download,
} from 'lucide-react';

interface Turn {
  speaker: 'IVR' | 'PATIENT';
  text: string;
  stage?: string;
  intent?: string;
  language?: string;
}

interface SmsItem {
  id: number;
  messageType: string;
  status: string;
  tokenNumber?: string;
  messageBody: string;
  sentAt: string;
}

const STAGES = [
  'LANGUAGE_SELECTION',
  'PATIENT_IDENTIFICATION',
  'OTP_VERIFICATION',
  'PATIENT_REGISTRATION',
  'DEPARTMENT_SELECTION',
  'CONFIRMATION',
  'COMPLETED',
];

const STAGE_LABELS: Record<string, string> = {
  LANGUAGE_SELECTION: 'Language',
  PATIENT_IDENTIFICATION: 'Identify',
  OTP_VERIFICATION: 'OTP Verify',
  PATIENT_REGISTRATION: 'Register',
  DEPARTMENT_SELECTION: 'Department',
  CONFIRMATION: 'Confirmed',
  COMPLETED: 'Complete',
};

const KEYPAD = [
  ['1', 'EN / GEN'], ['2', 'TA / CAR'], ['3', 'MIX / ORT'],
  ['4', 'PED'], ['5', 'GYN'], ['6', 'ENT'],
  ['7', 'DER'], ['8', 'OPH'], ['9', 'NEU'],
  ['*', 'CLR'], ['0', 'DEN'], ['#', 'SEND'],
];

/**
 * Resolves '/api/...' relative to the current app directory so requests work
 * directly at /simulator/ AND behind any remote preview proxy prefix.
 */
function resolveApiUrl(path: string): string {
  const pathname = window.location.pathname;
  const dir = pathname.endsWith('/')
    ? pathname
    : `${pathname.slice(0, pathname.lastIndexOf('/') + 1)}`;
  const rel = path.startsWith('/') ? path.slice(1) : path;
  return `${dir}${rel}`;
}

export default function App() {
  const [info, setInfo] = useState<any>({ departments: [], demoProfiles: [], telephony: { displayNumber: '1800-XXX-XXXX' } });
  const [callerMobile, setCallerMobile] = useState('+91-90000-00001');
  const [language, setLanguage] = useState<'en' | 'ta' | 'en-ta'>('en');
  const [callSid, setCallSid] = useState<string | null>(null);
  const [callActive, setCallActive] = useState(false);
  const [stage, setStage] = useState('IDLE');
  const [seconds, setSeconds] = useState(0);
  const [turns, setTurns] = useState<Turn[]>([]);
  const [smsList, setSmsList] = useState<SmsItem[]>([]);
  const [textInput, setTextInput] = useState('');
  const [dtmfBuffer, setDtmfBuffer] = useState('');
  const [busy, setBusy] = useState(false);
  const [speakerOn, setSpeakerOn] = useState(true);
  const [lastAudio, setLastAudio] = useState<{ audioBase64: string; mimeType: string } | null>(null);
  const [recording, setRecording] = useState(false);
  const [confirmedToken, setConfirmedToken] = useState<any>(null);
  const [errorMsg, setErrorMsg] = useState('');
  const [activeTab, setActiveTab] = useState<'transcript' | 'sms'>('transcript');

  const mediaRef = useRef<MediaRecorder | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const bottomRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    fetch(resolveApiUrl('/api/simulator/info'))
      .then((r) => {
        if (!r.ok) throw new Error(`HTTP ${r.status}`);
        return r.json();
      })
      .then((d) => setInfo(d))
      .catch((e) => setErrorMsg(`Could not load hospital info: ${e.message}`));
  }, []);

  useEffect(() => {
    if (!callActive) return;
    const t = setInterval(() => setSeconds((s) => s + 1), 1000);
    return () => clearInterval(t);
  }, [callActive]);

  useEffect(() => {
    if (!callSid) return;
    const poll = () => {
      fetch(resolveApiUrl(`/api/simulator/call/${callSid}/sms`))
        .then((r) => r.json())
        .then((d) => Array.isArray(d) && setSmsList(d))
        .catch(() => {});
    };
    poll();
    const iv = setInterval(poll, 2500);
    return () => clearInterval(iv);
  }, [callSid, turns.length]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [turns]);

  const latestOtp = (() => {
    for (let i = smsList.length - 1; i >= 0; i--) {
      if (smsList[i].messageType === 'OTP') {
        const m = smsList[i].messageBody.match(/\b(\d{6})\b/);
        if (m) return m[1];
      }
    }
    return null;
  })();

  const playAudioPayload = (audio: any) => {
    if (!audio?.available || !audio?.audioBase64) return;
    setLastAudio({ audioBase64: audio.audioBase64, mimeType: audio.mimeType || 'audio/mpeg' });
    if (!speakerOn) return;
    try {
      const url = `data:${audio.mimeType || 'audio/mpeg'};base64,${audio.audioBase64}`;
      if (audioRef.current) {
        audioRef.current.src = url;
        audioRef.current.play().catch(() => {});
      }
    } catch {
      /* ignore autoplay restriction */
    }
  };

  const startCall = async () => {
    setErrorMsg('');
    setBusy(true);
    setTurns([]);
    setSmsList([]);
    setConfirmedToken(null);
    setDtmfBuffer('');
    setSeconds(0);
    try {
      const res = await fetch(resolveApiUrl('/api/simulator/call/start'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ callerMobile, language }),
      });
      if (!res.ok) throw new Error(`Failed to start call (${res.status})`);
      const data = await res.json();
      setCallSid(data.callSid);
      setCallActive(true);
      setStage(data.stage);
      setTurns([{ speaker: 'IVR', text: data.greeting, stage: data.stage, intent: 'GREETING', language: data.selectedLanguage }]);
      playAudioPayload(data.audio);
    } catch (e: any) {
      setErrorMsg(e.message);
    } finally {
      setBusy(false);
    }
  };

  const sendTurn = async (opts: { userText?: string; dtmfDigit?: string; lang?: string }) => {
    if (!callSid || busy) return;
    const shown = opts.userText || (opts.dtmfDigit ? `[Keypad: ${opts.dtmfDigit}]` : '');
    if (!shown) return;
    setBusy(true);
    setErrorMsg('');
    setTurns((prev) => [...prev, { speaker: 'PATIENT', text: shown, stage, language }]);
    setTextInput('');
    setDtmfBuffer('');
    try {
      const res = await fetch(resolveApiUrl('/api/simulator/call/turn'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          callSid,
          userText: opts.userText || null,
          dtmfDigit: opts.dtmfDigit || null,
          language: opts.lang || null,
        }),
      });
      if (!res.ok) throw new Error(`Call turn error (${res.status})`);
      const data = await res.json();
      setLanguage(data.language);
      setStage(data.stage);
      setTurns((prev) => [...prev, { speaker: 'IVR', text: data.reply, stage: data.stage, intent: data.intent, language: data.language }]);
      if (data.token) setConfirmedToken(data.token);
      if (data.callStatus && data.callStatus !== 'ACTIVE') setCallActive(false);
      playAudioPayload(data.audio);
    } catch (e: any) {
      setErrorMsg(e.message);
    } finally {
      setBusy(false);
    }
  };

  const endCall = async () => {
    if (!callSid) return;
    try {
      await fetch(resolveApiUrl('/api/simulator/call/end'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ callSid }),
      });
    } catch { /* ignore */ }
    setCallActive(false);
    setStage('COMPLETED');
  };

  const onKeyPress = (key: string) => {
    if (!callActive) return;
    if (key === '*') { setDtmfBuffer(''); return; }
    if (key === '#') {
      if (dtmfBuffer) sendTurn({ userText: dtmfBuffer });
      return;
    }
    if (stage === 'OTP_VERIFICATION' || (stage === 'PATIENT_IDENTIFICATION' && !callerMobile)) {
      const next = dtmfBuffer + key;
      setDtmfBuffer(next);
      if (stage === 'OTP_VERIFICATION' && next.length === 6) {
        sendTurn({ userText: next });
      }
      return;
    }
    sendTurn({ dtmfDigit: key });
  };

  const toggleRecording = async () => {
    if (!callActive || !callSid) return;
    if (recording && mediaRef.current) {
      mediaRef.current.stop();
      setRecording(false);
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const mr = new MediaRecorder(stream);
      chunksRef.current = [];
      mr.ondataavailable = (ev) => { if (ev.data.size > 0) chunksRef.current.push(ev.data); };
      mr.onstop = async () => {
        stream.getTracks().forEach((t) => t.stop());
        const blob = new Blob(chunksRef.current, { type: 'audio/webm' });
        const fd = new FormData();
        fd.append('callSid', callSid);
        fd.append('language', language);
        fd.append('file', blob, 'speech.webm');
        setBusy(true);
        try {
          const res = await fetch(resolveApiUrl('/api/simulator/call/voice'), { method: 'POST', body: fd });
          const data = await res.json();
          if (data.transcript) {
            setTurns((prev) => [...prev, { speaker: 'PATIENT', text: `🎤 ${data.transcript}`, stage, language }]);
          }
          setLanguage(data.language || language);
          setStage(data.stage || stage);
          setTurns((prev) => [...prev, { speaker: 'IVR', text: data.reply, stage: data.stage, intent: data.intent, language: data.language }]);
          if (data.token) setConfirmedToken(data.token);
          playAudioPayload(data.audio);
        } catch (e: any) {
          setErrorMsg(`Voice transcription failed: ${e.message}`);
        } finally {
          setBusy(false);
        }
      };
      mediaRef.current = mr;
      mr.start();
      setRecording(true);
    } catch {
      setErrorMsg('Microphone unavailable or permission denied. You can type, click quick-action chips, or use the numeric keypad below.');
    }
  };

  const fmtTimer = (s: number) => `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
  const stageIdx = STAGES.indexOf(stage);
  const quickDepts = (info.departments || []).slice(0, 6);

  return (
    <div className="min-h-screen bg-slate-100">
      <audio ref={audioRef} className="hidden" />

      {/* Header with placeholder demo helpline */}
      <header className="bg-white border-b border-slate-200">
        <div className="max-w-7xl mx-auto px-4 py-3 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-teal-700 text-white">
              <HeartPulse className="h-5 w-5" />
            </div>
            <div>
              <h1 className="text-base font-bold text-slate-900">Aarogya Hospital — Virtual Phone IVR Simulator</h1>
              <p className="text-xs text-slate-500">Independent patient simulator sharing the live Spring Boot & AI backend</p>
            </div>
          </div>
          <div className="flex items-center gap-2">
            <a href="downloads/Aarogya_Hospital_IVR_OPD_Complete_Project.zip" download className="inline-flex items-center gap-1.5 rounded-lg border border-teal-700/25 bg-teal-50 px-3 py-1.5 text-xs font-semibold text-teal-800 hover:bg-teal-100">
              <Download className="h-3.5 w-3.5" /> Source ZIP
            </a>
            <a href="../admin/" target="_blank" rel="noreferrer" className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-100">
              Open Admin Dashboard <ExternalLink className="h-3.5 w-3.5 text-teal-700" />
            </a>
          </div>
        </div>
        <div className="bg-teal-800 text-white px-4 py-2 text-center text-xs">
          <span className="font-semibold">Call the hospital number from your mobile phone to experience our AI-powered hospital IVR:</span>{' '}
          <span className="font-mono font-bold tracking-wider bg-white/15 px-2 py-0.5 rounded ml-1">{info.telephony?.displayNumber || '1800-XXX-XXXX'}</span>{' '}
          <span className="text-teal-200 ml-1">(Demo placeholder only — use the virtual phone below for live simulation)</span>
        </div>
      </header>

      <main className="max-w-7xl mx-auto px-4 py-6 grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* LEFT COLUMN: Realistic Feature Phone Handset */}
        <div className="lg:col-span-4 flex flex-col items-center">
          {/* Caller Profile Selector */}
          <div className="w-full max-w-[360px] mb-3 rounded-xl border border-slate-200 bg-white p-3 shadow-sm space-y-2">
            <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-500">Demo Caller Profile</label>
            <select
              className="w-full rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-[11px] font-medium"
              value={callerMobile}
              disabled={callActive}
              onChange={(e) => setCallerMobile(e.target.value)}
            >
              {(info.demoProfiles || []).map((p: any) => (
                <option key={p.label} value={p.mobile}>{p.label} ({p.mobile || 'No ID'})</option>
              ))}
            </select>
            <div className="flex gap-1.5">
              {(['en', 'ta', 'en-ta'] as const).map((l) => (
                <button
                  key={l}
                  type="button"
                  onClick={() => setLanguage(l)}
                  className={`flex-1 rounded-md py-1 text-[11px] font-semibold border transition ${language === l ? 'bg-teal-700 text-white border-teal-700' : 'bg-white text-slate-600 border-slate-200'}`}
                >
                  {l === 'en' ? 'English' : l === 'ta' ? 'தமிழ்' : 'Tanglish'}
                </button>
              ))}
            </div>
          </div>

          {/* Handset Body */}
          <div className="w-full max-w-[360px] rounded-[2rem] bg-slate-900 p-4 shadow-2xl border-4 border-slate-800">
            <div className="mx-auto mb-3 h-1.5 w-14 rounded-full bg-slate-700" />

            <div className="phone-lcd rounded-xl p-2.5 text-slate-900 h-36 flex flex-col justify-between border-2 border-slate-700/60">
              <div className="flex items-center justify-between text-[10px] font-semibold text-teal-950">
                <span className="flex items-center gap-1"><Signal className="h-3 w-3" /> AAROGYA-5G</span>
                <span className="uppercase">{language}</span>
                <span className="flex items-center gap-1">{fmtTimer(seconds)} <BatteryFull className="h-3.5 w-3.5" /></span>
              </div>

              <div className="flex-1 flex flex-col items-center justify-center text-center px-1 overflow-hidden">
                {!callActive && stage === 'IDLE' ? (
                  <>
                    <div className="text-[11px] font-semibold text-teal-900/70">READY TO DIAL</div>
                    <div className="font-mono text-base font-bold mt-1">1800-XXX-XXXX</div>
                    <div className="text-[11px] text-slate-700 mt-1">Caller: {callerMobile || 'Anonymous'}</div>
                  </>
                ) : (
                  <>
                    <div className="text-[10px] font-bold uppercase tracking-wider text-teal-800">
                      {callActive ? `● CONNECTED · ${STAGE_LABELS[stage] || stage}` : 'CALL ENDED'}
                    </div>
                    <div className="mt-1.5 text-xs font-medium text-slate-900 line-clamp-3 leading-snug">
                      {turns.length > 0 ? turns[turns.length - 1].text : 'Connecting...'}
                    </div>
                    {dtmfBuffer && (
                      <div className="mt-1 font-mono text-sm font-bold bg-white/70 px-2 py-0.5 rounded">
                        {dtmfBuffer}
                      </div>
                    )}
                  </>
                )}
              </div>

              <div className="flex items-center justify-between text-[10px] text-teal-950/80 font-mono">
                <span>{callSid || 'NO SESSION'}</span>
                {lastAudio && (
                  <button type="button" onClick={() => playAudioPayload(lastAudio)} className="inline-flex items-center gap-0.5 underline font-semibold">
                    <Play className="h-2.5 w-2.5" /> Replay
                  </button>
                )}
              </div>
            </div>

            <div className="mt-4 grid grid-cols-4 gap-2">
              <button
                id="sim-call-btn"
                onClick={startCall}
                disabled={callActive || busy}
                className="flex flex-col items-center justify-center rounded-xl bg-emerald-600 py-2.5 text-white hover:bg-emerald-500 disabled:opacity-40 transition"
                title="Start Call"
              >
                <Phone className="h-5 w-5" />
                <span className="text-[9px] font-bold mt-0.5">CALL</span>
              </button>
              <button
                onClick={toggleRecording}
                disabled={!callActive || busy}
                className={`flex flex-col items-center justify-center rounded-xl py-2.5 text-white transition disabled:opacity-40 ${recording ? 'bg-amber-500 animate-pulse' : 'bg-sky-700 hover:bg-sky-600'}`}
                title="Hold / Toggle Voice Mic"
              >
                {recording ? <MicOff className="h-5 w-5" /> : <Mic className="h-5 w-5" />}
                <span className="text-[9px] font-bold mt-0.5">{recording ? 'STOP' : 'SPEAK'}</span>
              </button>
              <button
                onClick={() => setSpeakerOn((s) => !s)}
                className="flex flex-col items-center justify-center rounded-xl bg-slate-700 py-2.5 text-white hover:bg-slate-600 transition"
                title="Toggle Speaker Output"
              >
                {speakerOn ? <Volume2 className="h-5 w-5" /> : <VolumeX className="h-5 w-5" />}
                <span className="text-[9px] font-bold mt-0.5">{speakerOn ? 'SPKR' : 'MUTE'}</span>
              </button>
              <button
                id="sim-end-btn"
                onClick={endCall}
                disabled={!callActive}
                className="flex flex-col items-center justify-center rounded-xl bg-rose-600 py-2.5 text-white hover:bg-rose-500 disabled:opacity-40 transition"
                title="Disconnect"
              >
                <PhoneOff className="h-5 w-5" />
                <span className="text-[9px] font-bold mt-0.5">END</span>
              </button>
            </div>

            <div className="mt-4 grid grid-cols-3 gap-2">
              {KEYPAD.map(([num, sub]) => (
                <button key={num} onClick={() => onKeyPress(num)} disabled={!callActive} className="keypad-btn">
                  <span className="text-lg font-bold leading-none">{num}</span>
                  <span className="text-[9px] tracking-wider text-slate-400 mt-0.5">{sub}</span>
                </button>
              ))}
            </div>
          </div>
          {errorMsg && <div className="mt-3 w-full max-w-[360px] rounded-lg border border-rose-200 bg-rose-50 p-2.5 text-xs text-rose-700">{errorMsg}</div>}
        </div>

        {/* RIGHT COLUMN: Live IVR Console, Token Ticket, SMS Inbox */}
        <div className="lg:col-span-8 space-y-5">
          <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="flex items-center justify-between mb-3">
              <h2 className="text-xs font-bold uppercase tracking-wider text-slate-500">IVR Workflow Progress</h2>
              <span className="font-mono text-xs text-teal-700 font-semibold">{stage}</span>
            </div>
            <div className="grid grid-cols-4 sm:grid-cols-7 gap-2">
              {STAGES.map((st, idx) => {
                const active = st === stage;
                const done = stageIdx > idx || stage === 'COMPLETED';
                return (
                  <div key={st} className={`rounded-lg px-2 py-2 text-center text-[11px] font-semibold border ${active ? 'bg-teal-700 text-white border-teal-700' : done ? 'bg-emerald-50 text-emerald-700 border-emerald-200' : 'bg-slate-50 text-slate-400 border-slate-200'}`}>
                    {idx + 1}. {STAGE_LABELS[st]}
                  </div>
                );
              })}
            </div>
          </div>

          {confirmedToken && (
            <div id="confirmed-token-card" className="rounded-xl border-2 border-emerald-500 bg-emerald-50 p-5 shadow-sm flex flex-wrap items-center justify-between gap-4">
              <div className="flex items-start gap-3">
                <CheckCircle2 className="h-7 w-7 text-emerald-600 shrink-0 mt-0.5" />
                <div>
                  <div className="text-xs font-bold uppercase tracking-wider text-emerald-700">Confirmed Backend OPD Token</div>
                  <div className="font-mono text-2xl font-extrabold text-emerald-950 mt-0.5">{confirmedToken.tokenNumber}</div>
                  <div className="text-sm text-emerald-900 mt-1">
                    {confirmedToken.departmentName} · {confirmedToken.doctorName}
                  </div>
                  <div className="text-xs text-emerald-800">
                    Date: {confirmedToken.bookingDate} · Queue #{confirmedToken.queuePosition} · {confirmedToken.departmentLocation}
                  </div>
                </div>
              </div>
              <div className="rounded-lg bg-white px-3 py-2 text-xs font-semibold text-emerald-800 border border-emerald-200 flex items-center gap-1.5">
                <Ticket className="h-4 w-4" /> SMS Sent
              </div>
            </div>
          )}

          <div className="rounded-xl border border-slate-200 bg-white shadow-sm overflow-hidden">
            <div className="flex border-b border-slate-200 bg-slate-50">
              <button
                onClick={() => setActiveTab('transcript')}
                className={`flex-1 py-3 text-sm font-semibold flex items-center justify-center gap-2 border-b-2 transition ${activeTab === 'transcript' ? 'border-teal-700 text-teal-800 bg-white' : 'border-transparent text-slate-500'}`}
              >
                <Phone className="h-4 w-4" /> Live Conversation Transcript ({turns.length})
              </button>
              <button
                id="sim-sms-tab"
                onClick={() => setActiveTab('sms')}
                className={`flex-1 py-3 text-sm font-semibold flex items-center justify-center gap-2 border-b-2 transition ${activeTab === 'sms' ? 'border-teal-700 text-teal-800 bg-white' : 'border-transparent text-slate-500'}`}
              >
                <MessageSquare className="h-4 w-4" /> Virtual Phone SMS Inbox ({smsList.length})
              </button>
            </div>

            {activeTab === 'transcript' ? (
              <div className="flex flex-col h-[420px]">
                <div className="flex-1 overflow-y-auto p-4 space-y-3 bg-slate-50/50">
                  {turns.length === 0 ? (
                    <div className="h-full flex flex-col items-center justify-center text-center text-sm text-slate-400">
                      <Phone className="h-8 w-8 mb-2 text-slate-300" />
                      Click the green <strong>CALL</strong> button on the virtual phone to start a live IVR session.
                    </div>
                  ) : (
                    turns.map((t, i) => (
                      <div key={i} className={`flex ${t.speaker === 'PATIENT' ? 'justify-end' : 'justify-start'}`}>
                        <div className={`max-w-[82%] rounded-2xl px-4 py-2.5 text-sm shadow-sm ${t.speaker === 'PATIENT' ? 'bg-teal-700 text-white rounded-br-sm' : 'bg-white border border-slate-200 text-slate-800 rounded-bl-sm'}`}>
                          <div className={`text-[10px] font-semibold uppercase mb-0.5 ${t.speaker === 'PATIENT' ? 'text-teal-200' : 'text-slate-400'}`}>
                            {t.speaker} {t.intent ? `· ${t.intent}` : ''} {t.language ? `· ${t.language}` : ''}
                          </div>
                          <div>{t.text}</div>
                        </div>
                      </div>
                    ))
                  )}
                  <div ref={bottomRef} />
                </div>

                <div className="border-t border-slate-200 bg-white p-3 space-y-2.5">
                  {/* Contextual One-Click Quick Action Chips */}
                  {callActive && (
                    <div className="flex flex-wrap gap-1.5">
                      {stage === 'LANGUAGE_SELECTION' && (
                        <>
                          <button type="button" disabled={busy} onClick={() => sendTurn({ dtmfDigit: '1' })} className="rounded-full border border-teal-700/25 bg-teal-50 px-3 py-1 text-xs font-semibold text-teal-800 hover:bg-teal-100">1 · English</button>
                          <button type="button" disabled={busy} onClick={() => sendTurn({ dtmfDigit: '2' })} className="rounded-full border border-teal-700/25 bg-teal-50 px-3 py-1 text-xs font-semibold text-teal-800 hover:bg-teal-100">2 · தமிழ்</button>
                          <button type="button" disabled={busy} onClick={() => sendTurn({ dtmfDigit: '3' })} className="rounded-full border border-teal-700/25 bg-teal-50 px-3 py-1 text-xs font-semibold text-teal-800 hover:bg-teal-100">3 · Tanglish</button>
                        </>
                      )}
                      {stage === 'OTP_VERIFICATION' && latestOtp && (
                        <button type="button" disabled={busy} onClick={() => sendTurn({ userText: latestOtp })} className="rounded-full border border-emerald-600/30 bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-800 hover:bg-emerald-100">
                          Verify Mock OTP: {latestOtp}
                        </button>
                      )}
                      {stage === 'DEPARTMENT_SELECTION' && quickDepts.map((d: any) => (
                        <button key={d.code} type="button" disabled={busy} onClick={() => sendTurn({ userText: `${d.name} token` })} className="rounded-full border border-sky-600/25 bg-sky-50 px-3 py-1 text-xs font-semibold text-sky-800 hover:bg-sky-100">
                          {d.name}
                        </button>
                      ))}
                      {stage === 'CONFIRMATION' && (
                        <button type="button" disabled={busy} onClick={endCall} className="rounded-full border border-rose-600/25 bg-rose-50 px-3 py-1 text-xs font-semibold text-rose-700 hover:bg-rose-100">
                          End Call
                        </button>
                      )}
                    </div>
                  )}

                  <form
                    onSubmit={(e) => { e.preventDefault(); if (textInput.trim()) sendTurn({ userText: textInput.trim() }); }}
                    className="flex gap-2"
                  >
                    <input
                      id="sim-text-input"
                      className="flex-1 rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-teal-600 focus:ring-2 focus:ring-teal-600/15"
                      placeholder={callActive ? 'Type reply (English, தமிழ், or Tanglish) — e.g., OTP or "Cardiology token"...' : 'Press CALL on the virtual phone first'}
                      value={textInput}
                      disabled={!callActive || busy}
                      onChange={(e) => setTextInput(e.target.value)}
                    />
                    <button
                      id="sim-send-btn"
                      type="submit"
                      disabled={!callActive || busy || !textInput.trim()}
                      className="inline-flex items-center gap-1.5 rounded-lg bg-teal-700 px-4 py-2 text-sm font-semibold text-white hover:bg-teal-800 disabled:opacity-40"
                    >
                      <Send className="h-4 w-4" /> Send
                    </button>
                  </form>
                </div>
              </div>
            ) : (
              <div className="h-[420px] overflow-y-auto p-4 space-y-3 bg-slate-50/50">
                {smsList.length === 0 ? (
                  <div className="h-full flex items-center justify-center text-sm text-slate-400">
                    Mock OTP and token confirmation SMS messages will appear here during your call.
                  </div>
                ) : (
                  smsList.map((s) => (
                    <div key={s.id} className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                      <div className="flex items-center justify-between text-xs mb-1">
                        <span className="font-bold text-teal-800">{s.messageType.replace(/_/g, ' ')}</span>
                        <span className="rounded bg-emerald-50 text-emerald-700 px-2 py-0.5 text-[10px] font-semibold">{s.status} · mock</span>
                      </div>
                      <p className="text-sm text-slate-800 font-medium">{s.messageBody}</p>
                      <div className="mt-1 text-[11px] text-slate-400">{new Date(s.sentAt).toLocaleTimeString()}</div>
                    </div>
                  ))
                )}
              </div>
            )}
          </div>
        </div>
      </main>
    </div>
  );
}
