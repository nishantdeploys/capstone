import { describe, expect, it } from 'vitest';
import type { EvaluationReport } from './types';

describe('SkillVerge report contract', () => {
  it('links every diagnostic claim to observable event codes', () => {
    const sample: EvaluationReport = {
      sessionId: 'sess-1',
      participantPseudonym: 'p-1',
      challengeFamily: 'RELIABLE_AUTOMATION',
      challengeVariant: 'lost-write-idempotency',
      challengeVersion: 'v1',
      scenarioSeed: 42,
      deterministicScore: 50,
      checksPassed: 1,
      checksTotal: 2,
      infrastructureInvalidated: false,
      deterministicChecks: [],
      ruleBaseline: {
        modelName: 'RuleBaseline',
        modelVersion: 'rule-baseline-v1',
        predictedLabels: ['NON_IDEMPOTENT_RESUBMISSION'],
        primaryLabel: 'NON_IDEMPOTENT_RESUBMISSION',
        confidence: 1,
        abstained: false,
        abstentionReason: null,
        labelProbabilities: { NON_IDEMPOTENT_RESUBMISSION: 1 },
        extractedFeatures: {}
      },
      mlDiagnostic: {
        modelName: 'LogisticSequenceScorer',
        modelVersion: 'ml-logreg-v1',
        predictedLabels: ['NON_IDEMPOTENT_RESUBMISSION'],
        primaryLabel: 'NON_IDEMPOTENT_RESUBMISSION',
        confidence: 0.91,
        abstained: false,
        abstentionReason: null,
        labelProbabilities: { NON_IDEMPOTENT_RESUBMISSION: 0.91 },
        extractedFeatures: {}
      },
      evidenceClaims: [
        {
          claimId: 'C1',
          observedResult: 'Duplicate job J2 created after withheld response',
          diagnosisLabel: 'NON_IDEMPOTENT_RESUBMISSION',
          confidence: 0.91,
          supportingEventCodes: ['E2', 'E3'],
          scenarioRule: 'DET_RA_IDEMPOTENCY',
          suggestedPractice: 'Reuse Idempotency-Key across retries.'
        }
      ],
      claimBoundaryNotice: 'Formative assessment only.',
      evaluatedAt: '2026-12-02T00:00:00Z'
    };

    expect(sample.evidenceClaims[0].supportingEventCodes).toContain('E2');
    expect(sample.mlDiagnostic.abstained).toBe(false);
  });
});
