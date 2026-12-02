import { useState } from 'react';
import type { EvaluationMetricsSummary } from '../types';

const TAXONOMY_LABELS = [
  'COMPLIANT_PROTOCOL_BEHAVIOR',
  'NON_IDEMPOTENT_RESUBMISSION',
  'PREMATURE_RETRY',
  'UNBOUNDED_POLLING',
  'TERMINAL_STATE_OMISSION',
  'MISSING_CACHE_REVALIDATION',
  'UNSAFE_CACHE_REUSE',
  'CLAIMS_ONLY_JWT_VALIDATION',
  'MISSING_AUDIENCE_CHECK',
  'INSUFFICIENT_EVIDENCE'
];

interface ResearchMetricsPanelProps {
  sessionId: string | null;
  metrics: EvaluationMetricsSummary | null;
  onRefreshMetrics: () => Promise<void>;
  onSubmitAnnotation: (payload: { reviewerId: string; labels: string[]; notes: string }) => Promise<void>;
}

export function ResearchMetricsPanel({
  sessionId,
  metrics,
  onRefreshMetrics,
  onSubmitAnnotation
}: ResearchMetricsPanelProps) {
  const [reviewerId, setReviewerId] = useState('reviewer-1');
  const [selectedLabels, setSelectedLabels] = useState<string[]>(['NON_IDEMPOTENT_RESUBMISSION']);
  const [notes, setNotes] = useState('');

  function toggleLabel(label: string) {
    setSelectedLabels((prev) =>
      prev.includes(label) ? prev.filter((item) => item !== label) : [...prev, label]
    );
  }

  return (
    <div className="grid-2">
      <section className="panel-card" aria-labelledby="metrics-heading">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
          <h2 id="metrics-heading" style={{ margin: 0 }}>Research Evaluation Metrics (RQ2 / RQ3)</h2>
          <button type="button" className="btn btn-secondary" onClick={() => void onRefreshMetrics()}>
            Refresh Metrics
          </button>
        </div>
        {metrics ? (
          <>
            <div className="grid-4" style={{ marginTop: '1rem' }}>
              <div className="stat-card">
                <div className="stat-label">Evaluated Sessions</div>
                <div className="stat-value">{metrics.totalEvaluatedSessions}</div>
              </div>
              <div className="stat-card">
                <div className="stat-label">Abstention Coverage</div>
                <div className="stat-value">{Math.round(metrics.abstentionCoverage * 100)}%</div>
              </div>
              <div className="stat-card">
                <div className="stat-label">Rule vs ML Agreement</div>
                <div className="stat-value">{Math.round(metrics.ruleVsMlAgreementRate * 100)}%</div>
              </div>
              <div className="stat-card">
                <div className="stat-label">2-Reviewer Agreement</div>
                <div className="stat-value">{Math.round(metrics.exactReviewerAgreementRate * 100)}%</div>
              </div>
            </div>
            <h3>ML Label Distribution</h3>
            <pre className="code-block">{JSON.stringify(metrics.labelDistribution, null, 2)}</pre>
          </>
        ) : (
          <p>Metrics will appear after evaluating at least one session.</p>
        )}

        <div className="btn-row">
          <a className="btn" href="/api/v1/ledger/export/jsonl" download="skillverge-traces.jsonl">
            Export Anonymized JSONL Dataset
          </a>
        </div>
      </section>

      <section className="panel-card" aria-labelledby="annotation-heading">
        <h2 id="annotation-heading">Independent Reviewer Annotation (Blinded)</h2>
        {!sessionId ? (
          <p>Select an active session to submit an independent reviewer label.</p>
        ) : (
          <form
            className="form-grid"
            onSubmit={(e) => {
              e.preventDefault();
              if (selectedLabels.length === 0) return;
              void onSubmitAnnotation({ reviewerId, labels: selectedLabels, notes });
            }}
          >
            <p style={{ margin: 0 }}>Session: <strong>{sessionId}</strong></p>
            <div className="field">
              <label htmlFor="reviewer-id-input">Reviewer ID</label>
              <input
                id="reviewer-id-input"
                value={reviewerId}
                onChange={(e) => setReviewerId(e.target.value)}
                required
              />
            </div>

            <fieldset style={{ border: '1px solid var(--border)', borderRadius: '8px', padding: '0.75rem' }}>
              <legend style={{ fontWeight: 700, fontSize: '0.88rem' }}>Taxonomy Labels (select applicable)</legend>
              <div style={{ display: 'grid', gap: '0.35rem' }}>
                {TAXONOMY_LABELS.map((label) => (
                  <label key={label} style={{ display: 'flex', alignItems: 'center', gap: '0.45rem', fontSize: '0.84rem' }}>
                    <input
                      type="checkbox"
                      checked={selectedLabels.includes(label)}
                      onChange={() => toggleLabel(label)}
                    />
                    <code>{label}</code>
                  </label>
                ))}
              </div>
            </fieldset>

            <div className="field">
              <label htmlFor="reviewer-notes-input">Adjudication Notes</label>
              <textarea
                id="reviewer-notes-input"
                rows={3}
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
              />
            </div>

            <button type="submit" className="btn">Submit Reviewer Label</button>
          </form>
        )}
      </section>
    </div>
  );
}
