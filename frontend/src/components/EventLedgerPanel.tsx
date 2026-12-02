import { useState } from 'react';
import type { LedgerEvent } from '../types';

interface EventLedgerPanelProps {
  sessionId: string | null;
  events: LedgerEvent[];
  highlightedEventCode: string | null;
  onRefresh: () => Promise<void>;
}

export function EventLedgerPanel({
  sessionId,
  events,
  highlightedEventCode,
  onRefresh
}: EventLedgerPanelProps) {
  const [selectedEvent, setSelectedEvent] = useState<LedgerEvent | null>(null);

  return (
    <section className="panel-card" aria-labelledby="ledger-heading">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem', marginBottom: '0.75rem' }}>
        <div>
          <h2 id="ledger-heading" style={{ margin: 0 }}>Synchronized Event Ledger</h2>
          <p style={{ margin: '0.2rem 0 0', color: 'var(--text-muted)' }}>
            Immutable request, response, injected fault, and scenario state transitions (sensitive headers redacted).
          </p>
        </div>
        {sessionId && (
          <button type="button" className="btn btn-secondary" onClick={() => void onRefresh()}>
            Refresh Trace
          </button>
        )}
      </div>

      {!sessionId ? (
        <p>Select or create a session to inspect its synchronized event ledger.</p>
      ) : events.length === 0 ? (
        <p>No events recorded yet for session {sessionId}.</p>
      ) : (
        <>
          <div tabIndex={0} role="region" aria-labelledby="ledger-table-caption" className="table-wrapper">
            <table className="ledger-table">
              <caption id="ledger-table-caption">
                Trace events for {sessionId} ({events.length} events)
              </caption>
              <thead>
                <tr>
                  <th scope="col">Event ID</th>
                  <th scope="col">Source</th>
                  <th scope="col">Request</th>
                  <th scope="col">Outcome</th>
                  <th scope="col">Injected Fault</th>
                  <th scope="col">Resources &amp; Transition</th>
                </tr>
              </thead>
              <tbody>
                {events.map((ev) => {
                  const isHighlighted = highlightedEventCode === ev.eventCode;
                  return (
                    <tr
                      key={ev.id}
                      id={`ledger-row-${ev.eventCode}`}
                      className={isHighlighted ? 'highlighted-row' : undefined}
                    >
                      <th scope="row">
                        <button
                          type="button"
                          className="event-link-btn"
                          onClick={() => setSelectedEvent(ev)}
                        >
                          {ev.eventCode}
                        </button>
                      </th>
                      <td>{ev.sourceComponent}</td>
                      <td>
                        <code>{ev.method ?? '-'} {ev.normalizedPath ?? ''}</code>
                        <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                          t={ev.simulatedClockMs}ms (tol ±{ev.toleranceWindowMs}ms)
                        </div>
                      </td>
                      <td>
                        <span className={`badge ${ev.infrastructureFailureFlag ? 'badge-warn' : ev.statusCode >= 400 || ev.connectionOutcome === 'RESPONSE_WITHHELD' ? 'badge-fail' : 'badge-pass'}`}>
                          {ev.statusCode ?? '-'} · {ev.connectionOutcome}
                        </span>
                      </td>
                      <td>
                        {ev.injectedCondition !== 'NONE' ? (
                          <span className="badge badge-warn">{ev.injectedCondition}</span>
                        ) : (
                          'NONE'
                        )}
                      </td>
                      <td>
                        <div>{ev.resourceIds?.length ? ev.resourceIds.join(', ') : '-'}</div>
                        <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                          {ev.expectedTransition ?? ''}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          {selectedEvent && (
            <div className="panel-card" style={{ marginTop: '1rem', background: 'var(--surface-muted)' }}>
              <h3>Event Inspector: {selectedEvent.eventCode} ({selectedEvent.method} {selectedEvent.normalizedPath})</h3>
              <div className="grid-2">
                <div>
                  <h4>Approved Request Headers (Redacted)</h4>
                  <pre className="code-block">{JSON.stringify(selectedEvent.approvedHeaders, null, 2)}</pre>
                </div>
                <div>
                  <h4>Scenario State Transition</h4>
                  <pre className="code-block">
                    {JSON.stringify({ before: selectedEvent.stateBefore, after: selectedEvent.stateAfter }, null, 2)}
                  </pre>
                </div>
              </div>
            </div>
          )}
        </>
      )}
    </section>
  );
}
