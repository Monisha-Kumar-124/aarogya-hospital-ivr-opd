import React, { useEffect, useRef, useState } from 'react';
import {
  Phone, PhoneOff, Mic, MicOff, Volume2, VolumeX, Send, MessageSquare,
  Signal, BatteryFull, ExternalLink, HeartPulse, CheckCircle2, Play,
  ChevronDown, ChevronUp, ShieldCheck, User, Sparkles, Check,
} from 'lucide-react';

interface Turn {
  speaker: 'IVR' | 'PATIENT';
  text: string;
  stage?: string;
  intent?: string;
  language?: string;
  audio?: { available: boolean; audioBase64: string; mimeType: string; voice?: string; engine?: string; speechRate?: string } | null;
}

interface SmsItem {
  id: number;
  messageType: string;
  status: string;
  tokenNumber?: string;
  messageBody: string;
  sentAt: string;
}

interface DemoProfile {
  id: string;
  category: 'ABHA_LINKED' | 'NO_ABHA' | 'DEMO_SCENARIOS' | string;
  categoryLabel: string;
  mobile: string;
  label: string;
  scenario: string;
  language: 'en' | 'ta' | 'en-ta';
  abhaExpected?: boolean;
  hint?: string;
}

const STAGES = [
  'RECEPTION_ASSIST',
  'PATIENT_REGISTRATION',
  'TOKEN_CONFIRMED',
  'COMPLETED',
];

const STAGE_LABELS: Record<string, string> = {
  RECEPTION_ASSIST: 'Connected',
  PATIENT_REGISTRATION: 'Patient Info',
  TOKEN_CONFIRMED: 'Confirmed',
  COMPLETED: 'Complete',
};

const KEYPAD = [
  ['1', 'EN / GEN'], ['2', 'TA / CAR'], ['3', 'MIX / ORT'],
  ['4', 'PED'], ['5', 'GYN'], ['6', 'ENT'],
  ['7', 'DER'], ['8', 'OPH'], ['9', 'NEU'],
  ['*', 'CLR'], ['0', 'DEN'], ['#', 'SEND'],
];

const ENQUIRY_CHIPS: Record<'en' | 'ta' | 'en-ta', string[]> = {
  en: [
    'Hospital timings',
    'Which doctors are available in Cardiology?',
    'Check my booking',
    'Check Orthopedics queue',
    'Book General Medicine token',
    'Book Cardiology token',
  ],
  ta: [
    'மருத்துவமனை நேரங்கள் என்ன?',
    'இதய மருத்துவம் மருத்துவர் இருப்பு',
    'என் டோக்கன் நிலை என்ன?',
    'பொது மருத்துவம் டோக்கன் பதிவு',
  ],
  'en-ta': [
    'Hospital timings enna?',
    'Cardiology doctor available-aa?',
    'General Medicine token book pannanum',
    'Orthopedics queue evlo iruku?',
  ],
};

const CATEGORY_ORDER = [
  { key: 'ABHA_LINKED', title: 'Patients with ABHA Linked', badgeClass: 'bg-emerald-50 text-emerald-800 border-emerald-200' },
  { key: 'NO_ABHA', title: 'Patients without ABHA Linked', badgeClass: 'bg-slate-100 text-slate-700 border-slate-200' },
  { key: 'DEMO_SCENARIOS', title: 'Additional Scenarios', badgeClass: 'bg-sky-50 text-sky-800 border-sky-200' },
];

const LANG_BADGE: Record<string, string> = {
  en: 'EN',
  ta: 'TA',
  'en-ta': 'EN-TA',
};

function resolveApiUrl(path: string): string {
  const pathname = window.location.pathname;
  const dir = pathname.endsWith('/')
    ? pathname
    : `${pathname.slice(0, pathname.lastIndexOf('/') + 1)}`;
  const rel = path.startsWith('/') ? path.slice(1) : path;
  return `${dir}${rel}`;
}

export default function App() {
  const [info, setInfo] = useState<{ departments: any[]; demoProfiles: DemoProfile[]; telephony: { displayNumber: string } }>({
    departments: [],
    demoProfiles: [],
    telephony: { displayNumber: '1800-XXX-XXXX' },
  });
  const [selectedProfileId, setSelectedProfileId] = useState<string>('abha-1');
  const [callerMobile, setCallerMobile] = useState('+91-90000-00001');
  const [language, setLanguage] = useState<'en' | 'ta' | 'en-ta'>('en');
  const [selectorOpen, setSelectorOpen] = useState(true);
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
  const [lastAudio, setLastAudio] = useState<{ audioBase64: string; mimeType: string; voice?: string } | null>(null);
  const [tokenAudio, setTokenAudio] = useState<{ audioBase64: string; mimeType: string } | null>(null);
  const [recording, setRecording] = useState(false);
  const [confirmedToken, setConfirmedToken] = useState<any>(null);
  const [tokenAnnounced, setTokenAnnounced] = useState(false);
  const [activeTodayTokens, setActiveTodayTokens] = useState<any[]>([]);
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
      .then((d) => {
        setInfo(d);
        if (Array.isArray(d.demoProfiles) && d.demoProfiles.length > 0) {
          const first = d.demoProfiles[0] as DemoProfile;
          setSelectedProfileId(first.id);
          setCallerMobile(first.mobile);
          setLanguage(first.language || 'en');
        }
      })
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
    const iv = setInterval(poll, 3000);
    return () => clearInterval(iv);
  }, [callSid, turns.length]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [turns]);

  const stopPlaybackAndMic = () => {
    try {
      if (audioRef.current) {
        audioRef.current.pause();
        audioRef.current.currentTime = 0;
        audioRef.current.removeAttribute('src');
      }
    } catch { /* ignore */ }
    if (recording && mediaRef.current) {
      try { mediaRef.current.stop(); } catch { /* ignore */ }
      setRecording(false);
    }
  };

  const resetSessionState = () => {
    setCallSid(null);
    setCallActive(false);
    setStage('IDLE');
    setSeconds(0);
    setTurns([]);
    setSmsList([]);
    setTextInput('');
    setDtmfBuffer('');
    setLastAudio(null);
    setTokenAudio(null);
    setConfirmedToken(null);
    setTokenAnnounced(false);
    setActiveTodayTokens([]);
    setErrorMsg('');
    setActiveTab('transcript');
  };

  // Switching patient number cleanly ends any active call and isolates session state
  const selectProfile = async (profile: DemoProfile) => {
    if (profile.id === selectedProfileId && profile.mobile === callerMobile && !callActive) return;
    stopPlaybackAndMic();
    if (callSid && callActive) {
      try {
        await fetch(resolveApiUrl('/api/simulator/call/end'), {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ callSid }),
        });
      } catch { /* ignore */ }
    }
    resetSessionState();
    setSelectedProfileId(profile.id);
    setCallerMobile(profile.mobile);
    setLanguage(profile.language || 'en');
  };

  const playAudioPayload = (audio: any, forcePlay = false) => {
    if (!audio?.available || !audio?.audioBase64) return;
    setLastAudio({ audioBase64: audio.audioBase64, mimeType: audio.mimeType || 'audio/mpeg', voice: audio.voice });
    if (!speakerOn && !forcePlay) return;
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
    stopPlaybackAndMic();
    resetSessionState();
    setBusy(true);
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
      if (Array.isArray(data.activeTodayTokens)) {
        setActiveTodayTokens(data.activeTodayTokens);
      }
      setTurns([{ speaker: 'IVR', text: data.greeting, stage: data.stage, intent: 'GREETING', language: data.selectedLanguage, audio: data.audio }]);
      playAudioPayload(data.audio);
      setSelectorOpen(false);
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
      setTurns((prev) => [...prev, { speaker: 'IVR', text: data.reply, stage: data.stage, intent: data.intent, language: data.language, audio: data.audio }]);
      if (data.token) {
        setConfirmedToken(data.token);
        if (data.tokenAnnouncedAloud) setTokenAnnounced(true);
        if (data.audio?.available && data.audio?.audioBase64) {
          setTokenAudio({ audioBase64: data.audio.audioBase64, mimeType: data.audio.mimeType || 'audio/mpeg' });
        }
      }
      if (data.callStatus && data.callStatus !== 'ACTIVE') setCallActive(false);
      playAudioPayload(data.audio);
    } catch (e: any) {
      setErrorMsg(e.message);
    } finally {
      setBusy(false);
    }
  };

  const endCall = async () => {
    stopPlaybackAndMic();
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
            setTurns((prev) => [...prev, { speaker: 'PATIENT', text: data.transcript, stage, language }]);
          }
          setLanguage(data.language || language);
          setStage(data.stage || stage);
          setTurns((prev) => [...prev, { speaker: 'IVR', text: data.reply, stage: data.stage, intent: data.intent, language: data.language, audio: data.audio }]);
          if (data.token) {
            setConfirmedToken(data.token);
            if (data.tokenAnnouncedAloud) setTokenAnnounced(true);
            if (data.audio?.available && data.audio?.audioBase64) {
              setTokenAudio({ audioBase64: data.audio.audioBase64, mimeType: data.audio.mimeType || 'audio/mpeg' });
            }
          }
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
      setErrorMsg('Microphone unavailable or permission denied. You can type or tap a quick prompt below.');
    }
  };

  const fmtTimer = (s: number) => `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
  const stageIdx = STAGES.indexOf(stage);
  const chips = ENQUIRY_CHIPS[language] || ENQUIRY_CHIPS.en;
  const selectedProfile = info.demoProfiles.find((p) => p.id === selectedProfileId) || null;

  return (
    <div className="min-h-screen bg-slate-100 flex flex-col">
      <audio ref={audioRef} className="hidden" />

      {/* Clean Hospital Helpline Header */}
      <header className="bg-white border-b border-slate-200">
        <div className="max-w-7xl mx-auto px-4 py-3 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-teal-700 text-white">
              <HeartPulse className="h-5 w-5" />
            </div>
            <div>
              <h1 className="text-base font-bold text-slate-900">Aarogya Multi-Specialty Hospital</h1>
              <p className="text-xs text-slate-500">Patient Helpline & Outpatient Appointment Desk</p>
            </div>
          </div>
          <div className="flex items-center gap-3">
            <div className="hidden sm:flex items-center gap-1.5 rounded-lg bg-teal-50 border border-teal-700/20 px-3 py-1.5 text-xs font-semibold text-teal-800">
              <Phone className="h-3.5 w-3.5" />
              <span className="font-mono">{info.telephony?.displayNumber || '1800-XXX-XXXX'}</span>
            </div>
            <a href="../admin/" target="_blank" rel="noreferrer" className="inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-slate-50 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-100">
              Staff Portal <ExternalLink className="h-3.5 w-3.5 text-teal-700" />
            </a>
          </div>
        </div>
      </header>

      <main className="flex-1 max-w-7xl w-full mx-auto px-4 py-6 grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* LEFT COLUMN: Categorized Patient Number Selector + Feature Phone Handset */}
        <div className="lg:col-span-4 flex flex-col items-center">
          <div className="w-full max-w-[360px] mb-3 rounded-xl border border-slate-200 bg-white p-3 shadow-sm space-y-2.5">
            <div className="flex items-center justify-between">
              <span className="text-[11px] font-bold uppercase tracking-wider text-slate-500">Caller Line</span>
              <button
                type="button"
                id="toggle-line-selector"
                onClick={() => setSelectorOpen((o) => !o)}
                className="inline-flex items-center gap-1 text-[11px] font-semibold text-teal-700 hover:text-teal-800"
              >
                {selectorOpen ? 'Hide Numbers' : 'Switch Number'}
                {selectorOpen ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
              </button>
            </div>

            {/* Currently Selected Patient Summary (privacy-safe — no PII exposed) */}
            <div id="selected-caller-card" className="rounded-lg border border-teal-700/30 bg-teal-50/60 px-2.5 py-2">
              <div className="flex items-center justify-between gap-2">
                <span className="font-mono text-xs font-bold text-teal-950">{callerMobile || 'Private Number'}</span>
                <span className="inline-flex items-center rounded border border-teal-700/20 bg-white px-1.5 py-0.5 text-[10px] font-semibold text-teal-800">
                  {LANG_BADGE[language] || 'EN'}
                </span>
              </div>
              <div className="text-[11px] font-medium text-teal-900 mt-0.5">
                {selectedProfile?.scenario || 'Custom Test Number'}
              </div>
              {selectedProfile?.hint && (
                <div className="text-[10px] text-teal-700/90 mt-0.5">{selectedProfile.hint}</div>
              )}
            </div>

            {/* Expandable Grouped Test Numbers List */}
            {selectorOpen && (
              <div id="patient-number-groups" className="max-h-60 overflow-y-auto rounded-lg border border-slate-200 bg-slate-50/70 divide-y divide-slate-200">
                {CATEGORY_ORDER.map(({ key, title, badgeClass }) => {
                  const items = info.demoProfiles.filter((p) => p.category === key);
                  if (items.length === 0) return null;
                  const Icon = key === 'ABHA_LINKED' ? ShieldCheck : key === 'NO_ABHA' ? User : Sparkles;
                  return (
                    <div key={key} className="p-2 space-y-1">
                      <div className="flex items-center justify-between px-1 pb-0.5">
                        <h3 className="flex items-center gap-1 text-[10px] font-bold uppercase tracking-wider text-slate-600">
                          <Icon className="h-3 w-3 text-teal-700" />
                          {title}
                        </h3>
                        <span className={`rounded-full border px-1.5 py-0.2 text-[9px] font-bold ${badgeClass}`}>
                          {items.length}
                        </span>
                      </div>
                      {items.map((p) => {
                        const isSelected = p.id === selectedProfileId;
                        return (
                          <button
                            key={p.id}
                            type="button"
                            data-profile-id={p.id}
                            data-mobile={p.mobile}
                            onClick={() => selectProfile(p)}
                            className={`w-full text-left rounded-md px-2 py-1.5 border transition flex items-start justify-between gap-2 ${
                              isSelected
                                ? 'bg-teal-700 text-white border-teal-700 shadow-sm'
                                : 'bg-white text-slate-800 border-slate-200 hover:border-teal-600/50 hover:bg-teal-50/40'
                            }`}
                          >
                            <div className="min-w-0">
                              <div className="flex items-center gap-1.5">
                                <span className="font-mono text-[11px] font-bold truncate">{p.mobile}</span>
                                <span className={`rounded px-1 text-[9px] font-semibold ${isSelected ? 'bg-teal-600 text-teal-50' : 'bg-slate-100 text-slate-600'}`}>
                                  {LANG_BADGE[p.language] || 'EN'}
                                </span>
                              </div>
                              <div className={`text-[10px] truncate mt-0.5 ${isSelected ? 'text-teal-50' : 'text-slate-600'}`}>
                                {p.scenario}
                              </div>
                            </div>
                            {isSelected && <Check className="h-3.5 w-3.5 shrink-0 mt-0.5 text-white" />}
                          </button>
                        );
                      })}
                    </div>
                  );
                })}
              </div>
            )}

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
                    <div className="text-[11px] font-semibold text-teal-900/70">READY TO CALL</div>
                    <div className="font-mono text-base font-bold mt-1">{info.telephony?.displayNumber || '1800-XXX-XXXX'}</div>
                    <div className="text-[11px] text-slate-700 mt-1">Line: {callerMobile || 'Private'}</div>
                  </>
                ) : (
                  <>
                    <div className="text-[10px] font-bold uppercase tracking-wider text-teal-800">
                      {callActive ? (busy ? '● ANANYA IS RESPONDING...' : '● CONNECTED · ANANYA (RECEPTION)') : 'CALL ENDED'}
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
                <span>{callSid || 'STANDBY'}</span>
                {lastAudio && (
                  <button type="button" onClick={() => playAudioPayload(lastAudio, true)} className="inline-flex items-center gap-0.5 underline font-semibold">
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
                title="Speak to Reception"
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
                title="End Call"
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

        {/* RIGHT COLUMN: Conversation, Token Confirmation, SMS */}
        <div className="lg:col-span-8 space-y-5">
          <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="flex items-center justify-between mb-3">
              <h2 className="text-xs font-bold uppercase tracking-wider text-slate-500">Call Status</h2>
              <span className="text-xs text-teal-700 font-semibold">{STAGE_LABELS[stage] || 'Ready'}</span>
            </div>
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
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
                  <div className="text-xs font-bold uppercase tracking-wider text-emerald-700">
                    Confirmed OPD Token {tokenAnnounced ? '· Announced Aloud' : ''}
                  </div>
                  <div className="font-mono text-2xl font-extrabold text-emerald-950 mt-0.5">{confirmedToken.tokenNumber}</div>
                  <div className="text-sm text-emerald-900 mt-1">
                    {confirmedToken.departmentName} · {confirmedToken.doctorName}
                  </div>
                  <div className="text-xs text-emerald-800">
                    Date: {confirmedToken.bookingDate} · Queue #{confirmedToken.queuePosition} · {confirmedToken.departmentLocation}
                  </div>
                </div>
              </div>
              <div className="flex flex-col gap-2">
                {tokenAudio && (
                  <button
                    type="button"
                    onClick={() => playAudioPayload({ available: true, ...tokenAudio }, true)}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-700 px-3 py-2 text-xs font-semibold text-white hover:bg-emerald-800 transition"
                  >
                    <Volume2 className="h-4 w-4" /> Replay Announcement
                  </button>
                )}
                <div className="rounded-lg bg-white px-3 py-1.5 text-[11px] font-semibold text-emerald-800 border border-emerald-200 text-center">
                  SMS Copy Sent
                </div>
              </div>
            </div>
          )}

          {!confirmedToken && callActive && activeTodayTokens.length > 0 && (
            <div id="existing-booking-banner" className="rounded-xl border border-sky-200 bg-sky-50 px-4 py-3 flex flex-wrap items-center justify-between gap-2 text-xs text-sky-900">
              <div>
                <span className="font-bold">Active Booking Today: </span>
                <span className="font-mono font-semibold">{activeTodayTokens[0].tokenNumber}</span>
                <span> · {activeTodayTokens[0].departmentName} · Queue #{activeTodayTokens[0].queuePosition}</span>
              </div>
              <button
                type="button"
                disabled={busy}
                onClick={() => sendTurn({ userText: 'What is my token today?' })}
                className="rounded-md bg-sky-700 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-sky-800"
              >
                Hear Booking Details
              </button>
            </div>
          )}

          <div className="rounded-xl border border-slate-200 bg-white shadow-sm overflow-hidden">
            <div className="flex border-b border-slate-200 bg-slate-50">
              <button
                onClick={() => setActiveTab('transcript')}
                className={`flex-1 py-3 text-sm font-semibold flex items-center justify-center gap-2 border-b-2 transition ${activeTab === 'transcript' ? 'border-teal-700 text-teal-800 bg-white' : 'border-transparent text-slate-500'}`}
              >
                <Phone className="h-4 w-4" /> Conversation ({turns.length})
              </button>
              <button
                id="sim-sms-tab"
                onClick={() => setActiveTab('sms')}
                className={`flex-1 py-3 text-sm font-semibold flex items-center justify-center gap-2 border-b-2 transition ${activeTab === 'sms' ? 'border-teal-700 text-teal-800 bg-white' : 'border-transparent text-slate-500'}`}
              >
                <MessageSquare className="h-4 w-4" /> SMS Messages ({smsList.length})
              </button>
            </div>

            {activeTab === 'transcript' ? (
              <div className="flex flex-col h-[460px]">
                <div className="flex-1 overflow-y-auto p-4 space-y-3 bg-slate-50/50">
                  {turns.length === 0 ? (
                    <div className="h-full flex flex-col items-center justify-center text-center text-sm text-slate-400 max-w-md mx-auto">
                      <Phone className="h-8 w-8 mb-2 text-slate-300" />
                      Select a caller line on the left and press <strong>CALL</strong> to speak with <strong>Ananya</strong> at reception for hospital timings, doctor availability, consultation schedules, or OPD token booking.
                    </div>
                  ) : (
                    turns.map((t, i) => (
                      <div key={i} className={`flex ${t.speaker === 'PATIENT' ? 'justify-end' : 'justify-start'}`}>
                        <div className={`max-w-[82%] rounded-2xl px-4 py-2.5 text-sm shadow-sm ${t.speaker === 'PATIENT' ? 'bg-teal-700 text-white rounded-br-sm' : 'bg-white border border-slate-200 text-slate-800 rounded-bl-sm'}`}>
                          <div className={`flex items-center justify-between gap-2 text-[10px] font-semibold uppercase mb-0.5 ${t.speaker === 'PATIENT' ? 'text-teal-200' : 'text-slate-400'}`}>
                            <span>{t.speaker === 'IVR' ? 'ANANYA · RECEPTION' : 'CALLER'}</span>
                            {t.speaker === 'IVR' && t.audio?.available && (
                              <button
                                type="button"
                                onClick={() => playAudioPayload(t.audio, true)}
                                className="inline-flex items-center gap-0.5 text-teal-700 hover:underline"
                                title="Play audio"
                              >
                                <Volume2 className="h-3 w-3" /> Play
                              </button>
                            )}
                          </div>
                          <div>{t.text}</div>
                        </div>
                      </div>
                    ))
                  )}
                  {busy && (
                    <div className="flex justify-start">
                      <div className="rounded-2xl rounded-bl-sm border border-slate-200 bg-white px-4 py-2 text-xs text-slate-500 shadow-sm animate-pulse">
                        Ananya is responding...
                      </div>
                    </div>
                  )}
                  <div ref={bottomRef} />
                </div>

                <div className="border-t border-slate-200 bg-white p-3 space-y-2.5">
                  {callActive && (
                    <div className="flex flex-wrap gap-1.5">
                      {chips.map((prompt) => (
                        <button
                          key={prompt}
                          type="button"
                          disabled={busy}
                          onClick={() => sendTurn({ userText: prompt })}
                          className="rounded-full border border-teal-700/20 bg-teal-50/70 px-3 py-1 text-xs font-medium text-teal-800 hover:bg-teal-100 transition"
                        >
                          {prompt}
                        </button>
                      ))}
                      {stage === 'PATIENT_REGISTRATION' && (
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => sendTurn({ userText: 'Name Ravi Kumar, age 32, male' })}
                          className="rounded-full border border-sky-600/25 bg-sky-50 px-3 py-1 text-xs font-semibold text-sky-800 hover:bg-sky-100"
                        >
                          Sample: Ravi Kumar, 32, male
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
                      placeholder={callActive ? 'Ask about timings, doctors, queues, or book an OPD token...' : 'Press CALL to connect to reception'}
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
              <div className="h-[460px] overflow-y-auto p-4 space-y-3 bg-slate-50/50">
                {smsList.length === 0 ? (
                  <div className="h-full flex items-center justify-center text-sm text-slate-400">
                    Token confirmation and cancellation SMS copies will appear here.
                  </div>
                ) : (
                  smsList.map((s) => (
                    <div key={s.id} className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                      <div className="flex items-center justify-between text-xs mb-1">
                        <span className="font-bold text-teal-800">{s.messageType.replace(/_/g, ' ')}</span>
                        <span className="rounded bg-emerald-50 text-emerald-700 px-2 py-0.5 text-[10px] font-semibold">{s.status}</span>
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

      <footer className="py-3 text-center text-[11px] text-slate-400 border-t border-slate-200/70 bg-white/60">
        Aarogya Multi-Specialty Hospital · Simulated Patient Helpline (Mock Environment)
      </footer>
    </div>
  );
}
