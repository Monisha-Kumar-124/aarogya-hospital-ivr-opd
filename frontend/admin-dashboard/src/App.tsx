import React, { useEffect, useState } from 'react';
import { HashRouter, Routes, Route, Navigate } from 'react-router-dom';
import { getToken, subscribeEvents } from './lib/api';
import { Layout } from './components/Layout';
import { LoginPage } from './pages/LoginPage';
import { OverviewPage } from './pages/OverviewPage';
import { AssistantPage } from './pages/AssistantPage';
import { PatientsPage } from './pages/PatientsPage';
import { TokensPage } from './pages/TokensPage';
import { DepartmentsPage } from './pages/DepartmentsPage';
import { IvrPage } from './pages/IvrPage';
import { SmsPage } from './pages/SmsPage';
import { RagPage } from './pages/RagPage';
import { SecurityPage } from './pages/SecurityPage';
import { AuditPage } from './pages/AuditPage';

const ProtectedShell: React.FC = () => {
  const [refreshTick, setRefreshTick] = useState(0);
  const [liveConnected, setLiveConnected] = useState(false);
  const token = getToken();

  useEffect(() => {
    if (!token) return;
    const unsub = subscribeEvents(
      () => {
        setRefreshTick((t) => t + 1);
      },
      (connected) => setLiveConnected(connected)
    );
    // 10s polling fallback ensures live sync even if a proxy buffers SSE
    const poll = window.setInterval(() => {
      setRefreshTick((t) => t + 1);
    }, 10000);
    return () => {
      unsub();
      window.clearInterval(poll);
      setLiveConnected(false);
    };
  }, [token]);

  if (!token) return <Navigate to="/login" replace />;

  return (
    <Layout liveConnected={liveConnected}>
      <Routes>
        <Route path="/" element={<OverviewPage refreshTick={refreshTick} />} />
        <Route path="/assistant" element={<AssistantPage />} />
        <Route path="/patients" element={<PatientsPage />} />
        <Route path="/tokens" element={<TokensPage refreshTick={refreshTick} />} />
        <Route path="/departments" element={<DepartmentsPage />} />
        <Route path="/ivr" element={<IvrPage refreshTick={refreshTick} />} />
        <Route path="/sms" element={<SmsPage refreshTick={refreshTick} />} />
        <Route path="/rag" element={<RagPage />} />
        <Route path="/security" element={<SecurityPage refreshTick={refreshTick} />} />
        <Route path="/audit" element={<AuditPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Layout>
  );
};

export default function App() {
  return (
    <HashRouter>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/*" element={<ProtectedShell />} />
      </Routes>
    </HashRouter>
  );
}
