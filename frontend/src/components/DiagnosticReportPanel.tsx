import { useState } from 'react';
import type { EvaluationReport } from '../types';

interface DiagnosticReportPanelProps {
  report: EvaluationReport | null;
  onJumpToEvent: (eventCode: string) => void;
}

export function DiagnosticReportPanel({ report, onJumpToEvent }: DiagnosticReportPanelProps) {
  const [studyMode, setStudyMode] = useState<'EVIDENCE_LINKED' | 'SCORE_ONLY'>('EVIDENCE_LINKED');

  if (!report) {
    return (
      <section className="panel-card" aria-labelledby="report-heading">
        <h2 id="report-heading">Evidence-Linked Diagnostic Report</h2>
        <p>Run an evaluation on an active session from the Client Lab to inspect deterministic checks, Rule vs ML diagnoses, and clickable event citations.</p>
      </section>
    );
  }

  return (
    <div aria-labelledby="report-heading">
      <div className="panel-card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
          <div>
            <h2 id="report-heading" style={{ margin: 0 }}>
              Assessment Report: {report.sessionId}
            </h2>
            <p style={{ margin: '0.2rem 0 0', color: 'var(--text-muted)' }}>
              {report.challengeFamily} / {report.challengeVariant} (v{report.challengeVersion}, seed {report.scenarioSeed})
            </p>
          </div>
          <div className="btn-row" style={{ marginTop: 0 }}>
            <button
              type="button"
              className={studyMode === 'EVIDENCE_LINKED' ? 'btn' : 'btn btn-secondary'}
              onClick={() => setStudyMode('EVIDENCE_LINKED')}
            >
              Evidence-Linked Report
            </button>
            <button
              type="button"
              className={studyMode === 'SCORE_ONLY' ? 'btn' : 'btn btn-secondary'}
              onClick={() => setStudyMode('SCORE_ONLY')}
            >
              Score-Only Baseline (RQ4)
            </button>
          </div>
        </div>

        <div className="grid-4" style={{ marginTop: '1rem' }}>
          <div className="stat-card">
            <div className="stat-label">Deterministic Score</div>
            <div className="stat-value">
              {report.infrastructureInvalidated ? 'INVALIDATED' : `${report.deterministicScore}%`}
            </div>
            <div>{report.checksPassed}/{report.checksTotal} checks passed</div>
          </div>

          <div className="stat-card">
            <div className="stat-label">Rule Baseline</div>
            <div className="stat-value" style={{ fontSize: '1.05rem' }}>
              {report.ruleBaseline.primaryLabel}
            </div>
            <div>{report.ruleBaseline.modelVersion}</div>
          </div>

          <div className="stat-card">
            <div className="stat-label">ML Diagnostic</div>
            <div className="stat-value" style={{ fontSize: '1.05rem' }}>
              {report.mlDiagnostic.abstained ? 'ABSTAINED' : report.mlDiagnostic.primaryLabel}
            </div>
            <div>
              conf={report.mlDiagnostic.confidence} ({report.mlDiagnostic.modelVersion})
            </div>
          </div>

          <div className="stat-card">
            <div className="stat-label">Claim Boundary</div>
            <div style={{ fontSize: '0.82rem', marginTop: '0.25rem' }}>{report.claimBoundaryNotice}</div>
          </div>
        </div>
      </div>

      {studyMode === 'SCORE_ONLY' ? (
        <section className="panel-card" aria-label="Score-only report mode">
          <h3>Score-Only Summary (RQ4 Control Condition)</h3>
          <p>
            Final Score: <strong>{report.deterministicScore}%</strong> ({report.checksPassed} of {report.checksTotal} protocol checks passed).
          </p>
          <p style={{ color: 'var(--text-muted)' }}>
            Switch back to Evidence-Linked Report to inspect supporting Event IDs, deterministic facts, and calibrated diagnoses.
          </p>
        </section>
      ) : (
        <>
          <section className="panel-card" aria-labelledby="det-checks-heading">
            <h3 id="det-checks-heading">Deterministic Observable Checks</h3>
            {report.deterministicChecks.map((chk) => (
              <div key={chk.checkId} style={{ padding: '0.75rem 0', borderBottom: '1px solid var(--border)' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap' }}>
                  <strong>{chk.checkId}</strong>
                  <span className={`badge ${chk.result === 'PASS' ? 'badge-pass' : chk.result === 'INVALIDATED_INFRA' ? 'badge-warn' : 'badge-fail'}`}>
                    {chk.result}
                  </span>
                </div>
                <p style={{ margin: '0.35rem 0' }}>{chk.observedFact}</p>
                <div className="btn-row">
                  {chk.supportingEventCodes.map((code) => (
                    <button
                      key={code}
                      type="button"
                      className="event-link-btn"
                      onClick={() => onJumpToEvent(code)}
                    >
                      Inspect {code}
                    </button>
                  ))}
                </div>
              </div>
            ))}
          </section>

          <section className="panel-card" aria-labelledby="claims-heading">
            <h3 id="claims-heading">Evidence-Linked Diagnostic Claims</h3>
            {report.mlDiagnostic.abstained && (
              <div className="banner banner-info">
                <strong>Diagnostic Abstention:</strong> {report.mlDiagnostic.abstentionReason}
              </div>
            )}
            {report.evidenceClaims.map((claim) => (
              <article key={claim.claimId} style={{ padding: '0.85rem', border: '1px solid var(--border)', borderRadius: '8px', marginBottom: '0.75rem' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
                  <strong>{claim.claimId}: {claim.diagnosisLabel}</strong>
                  <span className="badge badge-info">Confidence: {claim.confidence}</span>
                </div>
                <p style={{ margin: '0.4rem 0' }}><strong>Observed:</strong> {claim.observedResult}</p>
                <p style={{ margin: '0.4rem 0' }}><strong>Rule:</strong> {claim.scenarioRule}</p>
                <p style={{ margin: '0.4rem 0' }}><strong>Suggested practice:</strong> {claim.suggestedPractice}</p>
                <div className="btn-row">
                  {claim.supportingEventCodes.map((code) => (
                    <button
                      key={code}
                      type="button"
                      className="event-link-btn"
                      onClick={() => onJumpToEvent(code)}
                    >
                      Cite {code}
                    </button>
                  ))}
                </div>
              </article>
            ))}
          </section>
        </>
      )}
    </div>
  );
}
