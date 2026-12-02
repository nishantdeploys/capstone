import { useMemo, useState } from 'react';
import type { ChallengeDefinition, GatewaySession } from '../types';

interface SessionLabProps {
  catalog: ChallengeDefinition[];
  sessions: GatewaySession[];
  activeSession: GatewaySession | null;
  busy: boolean;
  onCreateSession: (payload: {
    participantPseudonym: string;
    challengeFamily: string;
    challengeVariant: string;
    scenarioSeed: number;
  }) => Promise<void>;
  onSelectSession: (session: GatewaySession) => Promise<void>;
  onSimulateClient: (profile: string) => Promise<void>;
  onEvaluateSession: () => Promise<void>;
}

const PROFILES_BY_VARIANT: Record<string, { id: string; label: string; kind: 'pass' | 'fail' }[]> = {
  'lost-write-idempotency': [
    { id: 'COMPLIANT', label: 'Run Compliant Client (reuses Idempotency-Key)', kind: 'pass' },
    { id: 'DUPLICATE_RETRY', label: 'Run Faulty Client (new key on retry -> J2)', kind: 'fail' },
    { id: 'OMIT_TERMINAL_POLL', label: 'Run Faulty Client (stops before COMPLETED)', kind: 'fail' },
    { id: 'UNBOUNDED_POLLING', label: 'Run Faulty Client (unbounded polling)', kind: 'fail' }
  ],
  'rate-limit-retry-after': [
    { id: 'COMPLIANT', label: 'Run Compliant Client (respects Retry-After)', kind: 'pass' },
    { id: 'PREMATURE_RETRY', label: 'Run Faulty Client (retries before Retry-After)', kind: 'fail' }
  ],
  'etag-revalidation': [
    { id: 'COMPLIANT', label: 'Run Compliant Client (If-None-Match + v2 confirm)', kind: 'pass' },
    { id: 'STALE_CACHE_NO_REVALIDATION', label: 'Run Faulty Client (no If-None-Match, stale v1)', kind: 'fail' }
  ],
  'vary-encoding-cache': [
    { id: 'COMPLIANT', label: 'Run Compliant Client (isolates Vary: Accept-Language)', kind: 'pass' },
    { id: 'VARY_COLLISION', label: 'Run Faulty Client (reuses en cache for fr)', kind: 'fail' }
  ],
  'audience-and-expiry': [
    { id: 'COMPLIANT', label: 'Run Compliant Verifier (sig + exp + aud)', kind: 'pass' },
    { id: 'JWT_CLAIMS_ONLY', label: 'Run Faulty Verifier (claims-only, skips signature)', kind: 'fail' },
    { id: 'JWT_MISSING_AUDIENCE', label: 'Run Faulty Verifier (omits audience check)', kind: 'fail' }
  ],
  'alg-none-and-encoding': [
    { id: 'COMPLIANT', label: 'Run Compliant Verifier (rejects alg=none & malformed)', kind: 'pass' },
    { id: 'JWT_CLAIMS_ONLY', label: 'Run Faulty Verifier (accepts alg=none / tampered)', kind: 'fail' }
  ]
};

export function SessionLab({
  catalog,
  sessions,
  activeSession,
  busy,
  onCreateSession,
  onSelectSession,
  onSimulateClient,
  onEvaluateSession
}: SessionLabProps) {
  const [pseudonym, setPseudonym] = useState('participant-01');
  const [family, setFamily] = useState('RELIABLE_AUTOMATION');
  const [variant, setVariant] = useState('lost-write-idempotency');
  const [seed, setSeed] = useState(42);

  const families = useMemo(
    () => Array.from(new Set(catalog.map((c) => c.family))),
    [catalog]
  );

  const variantsForFamily = useMemo(
    () => catalog.filter((c) => c.family === family),
    [catalog, family]
  );

  const selectedDef = useMemo(
    () => catalog.find((c) => c.family === family && c.variant === variant) ?? variantsForFamily[0],
    [catalog, family, variant, variantsForFamily]
  );

  const profiles = activeSession
    ? PROFILES_BY_VARIANT[activeSession.challengeVariant] ?? [{ id: 'COMPLIANT', label: 'Run Compliant Client', kind: 'pass' }]
    : [];

  function handleFamilyChange(nextFamily: string) {
    setFamily(nextFamily);
    const firstVariant = catalog.find((c) => c.family === nextFamily);
    if (firstVariant) setVariant(firstVariant.variant);
  }

  return (
    <div className="grid-2">
      <section className="panel-card" aria-labelledby="launch-heading">
        <h2 id="launch-heading">1. Launch Controlled Challenge Session</h2>
        <form
          className="form-grid"
          onSubmit={(e) => {
            e.preventDefault();
            void onCreateSession({
              participantPseudonym: pseudonym,
              challengeFamily: family,
              challengeVariant: variant,
              scenarioSeed: seed
            });
          }}
        >
          <div className="field">
            <label htmlFor="pseudonym-input">Participant Pseudonym</label>
            <input
              id="pseudonym-input"
              value={pseudonym}
              onChange={(e) => setPseudonym(e.target.value)}
              required
            />
          </div>

          <div className="field">
            <label htmlFor="family-select">Challenge Family</label>
            <select
              id="family-select"
              value={family}
              onChange={(e) => handleFamilyChange(e.target.value)}
            >
              {(families.length > 0 ? families : ['RELIABLE_AUTOMATION', 'HTTP_CACHING', 'JWT_VALIDATION']).map((f) => (
                <option key={f} value={f}>{f}</option>
              ))}
            </select>
          </div>

          <div className="field">
            <label htmlFor="variant-select">Scenario Variant</label>
            <select
              id="variant-select"
              value={variant}
              onChange={(e) => setVariant(e.target.value)}
            >
              {variantsForFamily.map((v) => (
                <option key={v.variant} value={v.variant}>{v.variant} — {v.title}</option>
              ))}
            </select>
          </div>

          <div className="field">
            <label htmlFor="seed-input">Deterministic Scenario Seed</label>
            <input
              id="seed-input"
              type="number"
              value={seed}
              onChange={(e) => setSeed(Number(e.target.value))}
              required
            />
          </div>

          {selectedDef && (
            <div className="banner banner-info">
              <strong>{selectedDef.standardReference}</strong>
              <div>{selectedDef.description}</div>
              <div>
                <strong>Injected conditions:</strong> {selectedDef.injectedConditions.join(', ')}
              </div>
            </div>
          )}

          <button className="btn" type="submit" disabled={busy}>
            {busy ? 'Working...' : 'Create Seeded Session'}
          </button>
        </form>
      </section>

      <section className="panel-card" aria-labelledby="client-lab-heading">
        <h2 id="client-lab-heading">2. Black-Box Client Lab &amp; Reference Runners</h2>
        {activeSession ? (
          <>
            <p>
              Active Session: <strong>{activeSession.sessionId}</strong> ({activeSession.challengeFamily} / {activeSession.challengeVariant}, seed {activeSession.scenarioSeed})
            </p>
            <div className="code-block" aria-label="External client curl instructions">
              {`# Any external client (Python, Go, Rust, curl) interacts via the gateway:\ncurl -i -X POST http://localhost:8081${activeSession.gatewayEndpointPrefix}/jobs \\\n  -H "Idempotency-Key: op-key-1" \\\n  -H "Content-Type: application/json" \\\n  -d '{"task":"export"}'`}
            </div>
            <h3>Run Reference Client Against Active Session</h3>
            <div className="btn-row">
              {profiles.map((p) => (
                <button
                  key={p.id}
                  type="button"
                  className={p.kind === 'pass' ? 'btn' : 'btn btn-secondary'}
                  disabled={busy}
                  onClick={() => void onSimulateClient(p.id)}
                >
                  {p.label}
                </button>
              ))}
            </div>
            <div className="btn-row">
              <button type="button" className="btn" disabled={busy} onClick={() => void onEvaluateSession()}>
                Evaluate Trace &amp; Generate Evidence Report
              </button>
            </div>
          </>
        ) : (
          <p>Create a seeded session on the left or pick a recent session below to run reference or external clients.</p>
        )}

        <h3>Recent Gateway Sessions</h3>
        {sessions.length === 0 ? (
          <p>No sessions recorded yet.</p>
        ) : (
          <ul style={{ paddingLeft: '1.1rem', margin: 0 }}>
            {sessions.slice(0, 8).map((s) => (
              <li key={s.sessionId} style={{ marginBottom: '0.4rem' }}>
                <button
                  type="button"
                  className="event-link-btn"
                  onClick={() => void onSelectSession(s)}
                >
                  {s.sessionId}
                </button>{' '}
                <span>
                  {s.participantPseudonym} · {s.challengeFamily}/{s.challengeVariant} (seed {s.scenarioSeed})
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
