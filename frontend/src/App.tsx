import { useEffect, useRef, useState } from 'react';
import { api } from './api';
import { DiagnosticReportPanel } from './components/DiagnosticReportPanel';
import { EventLedgerPanel } from './components/EventLedgerPanel';
import { ResearchMetricsPanel } from './components/ResearchMetricsPanel';
import { SessionLab } from './components/SessionLab';
import type {
  ChallengeDefinition,
  EvaluationMetricsSummary,
  EvaluationReport,
  GatewaySession,
  LedgerEvent
} from './types';

type TabKey = 'lab' | 'ledger' | 'report' | 'research';

const TABS: { key: TabKey; label: string }[] = [
  { key: 'lab', label: 'Challenge & Client Lab' },
  { key: 'ledger', label: 'Synchronized Event Ledger' },
  { key: 'report', label: 'Evidence-Linked Report' },
  { key: 'research', label: 'Research & Reviewer Console' }
];

export default function App() {
  const [activeTab, setActiveTab] = useState<TabKey>('lab');
  const [catalog, setCatalog] = useState<ChallengeDefinition[]>([]);
  const [sessions, setSessions] = useState<GatewaySession[]>([]);
  const [activeSession, setActiveSession] = useState<GatewaySession | null>(null);
  const [events, setEvents] = useState<LedgerEvent[]>([]);
  const [report, setReport] = useState<EvaluationReport | null>(null);
  const [metrics, setMetrics] = useState<EvaluationMetricsSummary | null>(null);
  const [highlightedEventCode, setHighlightedEventCode] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string>('');
  const [errorMessage, setErrorMessage] = useState<string>('');
  const [busy, setBusy] = useState<boolean>(false);

  const tabRefs = useRef<Record<TabKey, HTMLButtonElement | null>>({
    lab: null,
    ledger: null,
    report: null,
    research: null
  });

  useEffect(() => {
    void loadInitialData();
  }, []);

  async function loadInitialData() {
    try {
      const [cat, sess, met] = await Promise.all([
        api.fetchCatalog(),
        api.listGatewaySessions(),
        api.fetchMetrics().catch(() => null)
      ]);
      setCatalog(cat);
      setSessions(sess);
      setMetrics(met);
    } catch (err) {
      setErrorMessage(
        err instanceof Error
          ? `Backend services unreachable (${err.message}). Start the Spring Boot microservices or Docker Compose stack.`
          : 'Failed to load initial data.'
      );
    }
  }

  async function handleCreateSession(payload: {
    participantPseudonym: string;
    challengeFamily: string;
    challengeVariant: string;
    scenarioSeed: number;
  }) {
    setBusy(true);
    setErrorMessage('');
    try {
      const created = await api.createSession(payload);
      setActiveSession(created);
      setSessions((prev) => [created, ...prev]);
      setReport(null);
      setHighlightedEventCode(null);
      const trace = await api.fetchLedgerEvents(created.sessionId);
      setEvents(trace);
      setStatusMessage(`Created seeded session ${created.sessionId}. Ready for client execution.`);
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Failed to create session');
    } finally {
      setBusy(false);
    }
  }

  async function handleSelectSession(session: GatewaySession) {
    setBusy(true);
    setErrorMessage('');
    try {
      setActiveSession(session);
      const trace = await api.fetchLedgerEvents(session.sessionId);
      setEvents(trace);
      setReport(null);
      setStatusMessage(`Loaded session ${session.sessionId} (${trace.length} ledger events).`);
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Failed to load session');
    } finally {
      setBusy(false);
    }
  }

  async function handleSimulateClient(profile: string) {
    if (!activeSession) return;
    setBusy(true);
    setErrorMessage('');
    try {
      const res = await api.simulateClient(activeSession.sessionId, profile);
      const trace = await api.fetchLedgerEvents(activeSession.sessionId);
      setEvents(trace);
      setStatusMessage(`Executed ${profile} (${res.stepsExecuted} requests). Inspect Event Ledger or run Evaluation.`);
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Client simulation failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleEvaluateSession() {
    if (!activeSession) return;
    setBusy(true);
    setErrorMessage('');
    try {
      const [evaluated, trace, met] = await Promise.all([
        api.evaluateSession(activeSession.sessionId),
        api.fetchLedgerEvents(activeSession.sessionId),
        api.fetchMetrics().catch(() => null)
      ]);
      setReport(evaluated);
      setEvents(trace);
      if (met) setMetrics(met);
      setActiveTab('report');
      setStatusMessage(`Evaluated ${activeSession.sessionId}: deterministic score ${evaluated.deterministicScore}%.`);
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Evaluation failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleRefreshLedger() {
    if (!activeSession) return;
    const trace = await api.fetchLedgerEvents(activeSession.sessionId);
    setEvents(trace);
  }

  async function handleRefreshMetrics() {
    const met = await api.fetchMetrics();
    setMetrics(met);
  }

  async function handleSubmitAnnotation(payload: { reviewerId: string; labels: string[]; notes: string }) {
    if (!activeSession) return;
    setBusy(true);
    setErrorMessage('');
    try {
      await api.submitAnnotation(activeSession.sessionId, payload);
      const met = await api.fetchMetrics();
      setMetrics(met);
      setStatusMessage(`Saved blinded reviewer annotation for ${activeSession.sessionId} by ${payload.reviewerId}.`);
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Annotation failed');
    } finally {
      setBusy(false);
    }
  }

  function handleJumpToEvent(eventCode: string) {
    setHighlightedEventCode(eventCode);
    setActiveTab('ledger');
    window.setTimeout(() => {
      document.getElementById(`ledger-row-${eventCode}`)?.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }, 60);
  }

  function handleTabKeyDown(e: React.KeyboardEvent, idx: number) {
    if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
    e.preventDefault();
    const nextIdx = e.key === 'ArrowRight' ? (idx + 1) % TABS.length : (idx - 1 + TABS.length) % TABS.length;
    const nextTab = TABS[nextIdx].key;
    setActiveTab(nextTab);
    tabRefs.current[nextTab]?.focus();
  }

  return (
    <>
      <a href="#main-content" className="skip-link visually-hidden">Skip to main content</a>
      <header className="site-header">
        <div className="header-inner">
          <div className="brand">
            <h1>SkillVerge</h1>
            <p>Evidence-Centered Stateful API Client Assessment Platform</p>
          </div>
          {activeSession && (
            <div className="session-pill" aria-label="Active session summary">
              {activeSession.sessionId} · {activeSession.challengeFamily}
            </div>
          )}
        </div>
      </header>

      <main id="main-content" className="main-shell" tabIndex={-1}>
        <div aria-live="polite" className="visually-hidden">
          {statusMessage}
        </div>

        {errorMessage && (
          <div role="alert" className="banner banner-error">
            {errorMessage}
          </div>
        )}

        {statusMessage && !errorMessage && (
          <div className="banner banner-info">
            {statusMessage}
          </div>
        )}

        <div className="tablist" role="tablist" aria-label="SkillVerge workspace views">
          {TABS.map((tab, idx) => (
            <button
              key={tab.key}
              ref={(el) => { tabRefs.current[tab.key] = el; }}
              id={`tab-${tab.key}`}
              type="button"
              role="tab"
              aria-selected={activeTab === tab.key}
              tabIndex={activeTab === tab.key ? 0 : -1}
              onClick={() => setActiveTab(tab.key)}
              onKeyDown={(e) => handleTabKeyDown(e, idx)}
            >
              {tab.label}
            </button>
          ))}
        </div>

        <div role="tabpanel" aria-labelledby="tab-lab" hidden={activeTab !== 'lab'}>
          <SessionLab
            catalog={catalog}
            sessions={sessions}
            activeSession={activeSession}
            busy={busy}
            onCreateSession={handleCreateSession}
            onSelectSession={handleSelectSession}
            onSimulateClient={handleSimulateClient}
            onEvaluateSession={handleEvaluateSession}
          />
        </div>

        <div role="tabpanel" aria-labelledby="tab-ledger" hidden={activeTab !== 'ledger'}>
          <EventLedgerPanel
            sessionId={activeSession?.sessionId ?? null}
            events={events}
            highlightedEventCode={highlightedEventCode}
            onRefresh={handleRefreshLedger}
          />
        </div>

        <div role="tabpanel" aria-labelledby="tab-report" hidden={activeTab !== 'report'}>
          <DiagnosticReportPanel
            report={report}
            onJumpToEvent={handleJumpToEvent}
          />
        </div>

        <div role="tabpanel" aria-labelledby="tab-research" hidden={activeTab !== 'research'}>
          <ResearchMetricsPanel
            sessionId={activeSession?.sessionId ?? null}
            metrics={metrics}
            onRefreshMetrics={handleRefreshMetrics}
            onSubmitAnnotation={handleSubmitAnnotation}
          />
        </div>
      </main>
    </>
  );
}
