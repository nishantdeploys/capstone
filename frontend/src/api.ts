import type {
  ChallengeDefinition,
  EvaluationMetricsSummary,
  EvaluationReport,
  GatewaySession,
  LedgerEvent
} from './types';

async function requestJson<T>(url: string, init?: RequestInit): Promise<T> {
  const response = await fetch(url, {
    headers: { 'Content-Type': 'application/json', ...(init?.headers ?? {}) },
    ...init
  });
  if (!response.ok) {
    const text = await response.text();
    throw new Error(`${response.status} ${response.statusText}: ${text || 'Request failed'}`);
  }
  return response.json() as Promise<T>;
}

export const api = {
  fetchCatalog: (): Promise<ChallengeDefinition[]> =>
    requestJson('/api/v1/gateway/catalog'),

  listGatewaySessions: (): Promise<GatewaySession[]> =>
    requestJson('/api/v1/gateway/sessions'),

  createSession: (payload: {
    participantPseudonym: string;
    challengeFamily: string;
    challengeVariant: string;
    scenarioSeed: number;
  }): Promise<GatewaySession> =>
    requestJson('/api/v1/gateway/sessions', {
      method: 'POST',
      body: JSON.stringify(payload)
    }),

  simulateClient: (
    sessionId: string,
    clientProfile: string
  ): Promise<{ sessionId: string; clientProfile: string; stepsExecuted: number }> =>
    requestJson(`/api/v1/gateway/sessions/${encodeURIComponent(sessionId)}/simulate-client`, {
      method: 'POST',
      body: JSON.stringify({ clientProfile })
    }),

  fetchLedgerEvents: (sessionId: string): Promise<LedgerEvent[]> =>
    requestJson(`/api/v1/ledger/sessions/${encodeURIComponent(sessionId)}/events`),

  evaluateSession: (sessionId: string): Promise<EvaluationReport> =>
    requestJson(`/api/v1/evaluations/sessions/${encodeURIComponent(sessionId)}/evaluate`, {
      method: 'POST'
    }),

  submitAnnotation: (
    sessionId: string,
    payload: { reviewerId: string; labels: string[]; notes: string }
  ): Promise<unknown> =>
    requestJson(`/api/v1/evaluations/sessions/${encodeURIComponent(sessionId)}/annotations`, {
      method: 'POST',
      body: JSON.stringify(payload)
    }),

  fetchMetrics: (): Promise<EvaluationMetricsSummary> =>
    requestJson('/api/v1/evaluations/metrics')
};
