export interface ChallengeDefinition {
  family: string;
  variant: string;
  version: string;
  title: string;
  standardReference: string;
  description: string;
  injectedConditions: string[];
  endpoints: string[];
}

export interface GatewaySession {
  sessionId: string;
  participantPseudonym: string;
  challengeFamily: string;
  challengeVariant: string;
  challengeVersion: string;
  scenarioSeed: number;
  toleranceWindowMs: number;
  requestCount: number;
  maxRequests: number;
  gatewayEndpointPrefix: string;
  startedAt: string;
}

export interface LedgerEvent {
  id: string;
  eventCode: string;
  sessionId: string;
  participantPseudonym: string;
  challengeFamily: string;
  challengeVariant: string;
  challengeVersion: string;
  scenarioSeed: number;
  sourceComponent: string;
  serverTimestamp: string;
  monotonicSeq: number;
  simulatedClockMs: number;
  toleranceWindowMs: number;
  method: string;
  normalizedPath: string;
  approvedHeaders: Record<string, string>;
  payloadLength: number;
  payloadMetadata: Record<string, unknown>;
  statusCode: number;
  responseHeaders: Record<string, string>;
  connectionOutcome: string;
  injectedCondition: string;
  stateBefore: Record<string, unknown>;
  stateAfter: Record<string, unknown>;
  logicalOperationId: string | null;
  resourceIds: string[];
  expectedTransition: string | null;
  infrastructureFailureFlag: boolean;
}

export interface DeterministicCheck {
  checkId: string;
  result: 'PASS' | 'FAIL' | 'INVALIDATED_INFRA';
  ruleVersion: string;
  supportingEventCodes: string[];
  observedFact: string;
  infrastructureFailureFlag: boolean;
}

export interface DiagnosticPrediction {
  modelName: string;
  modelVersion: string;
  predictedLabels: string[];
  primaryLabel: string;
  confidence: number;
  abstained: boolean;
  abstentionReason: string | null;
  labelProbabilities: Record<string, number>;
  extractedFeatures: Record<string, number>;
}

export interface EvidenceClaim {
  claimId: string;
  observedResult: string;
  diagnosisLabel: string;
  confidence: number;
  supportingEventCodes: string[];
  scenarioRule: string;
  suggestedPractice: string;
}

export interface EvaluationReport {
  sessionId: string;
  participantPseudonym: string;
  challengeFamily: string;
  challengeVariant: string;
  challengeVersion: string;
  scenarioSeed: number;
  deterministicScore: number;
  checksPassed: number;
  checksTotal: number;
  infrastructureInvalidated: boolean;
  deterministicChecks: DeterministicCheck[];
  ruleBaseline: DiagnosticPrediction;
  mlDiagnostic: DiagnosticPrediction;
  evidenceClaims: EvidenceClaim[];
  claimBoundaryNotice: string;
  evaluatedAt: string;
}

export interface EvaluationMetricsSummary {
  totalEvaluatedSessions: number;
  abstainedSessions: number;
  abstentionCoverage: number;
  annotatedSessionsWithTwoReviewers: number;
  exactReviewerAgreementRate: number;
  ruleVsMlAgreementRate: number;
  labelDistribution: Record<string, number>;
}
