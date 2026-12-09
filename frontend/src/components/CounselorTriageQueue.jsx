import { useCallback, useEffect, useState } from 'react';
import { chatTriageApi, connectRealtimeSocket } from '../api/chatTriageApi';
import { extractErrorMessage } from '../api/axiosClient';
import {
  formatAlertDeliveryStatus,
  formatIncidentStatus,
  formatSeverityLabel,
  formatTriageSource,
} from '../utils/validators';

export default function CounselorTriageQueue({ onSummaryChanged }) {
  const [incidents, setIncidents] = useState([]);
  const [pageInfo, setPageInfo] = useState({ page: 0, totalPages: 1, totalElements: 0, hasNext: false, hasPrevious: false });
  const [selectedId, setSelectedId] = useState(null);
  const [detail, setDetail] = useState(null);

  const [statusFilter, setStatusFilter] = useState('');
  const [severityFilter, setSeverityFilter] = useState('');
  const [page, setPage] = useState(0);
  const [loadingList, setLoadingList] = useState(true);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [wsStatus, setWsStatus] = useState('disconnected');

  const [interventionDraft, setInterventionDraft] = useState('');
  const [resolutionNotes, setResolutionNotes] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [feedback, setFeedback] = useState({ type: '', text: '' });

  const loadIncidents = useCallback(async () => {
    setLoadingList(true);
    try {
      const params = { page, size: 10 };
      if (statusFilter) params.status = statusFilter;
      if (severityFilter) params.severity = severityFilter;
      const res = await chatTriageApi.listCounselorIncidents(params);
      const list = Array.isArray(res) ? res : res.items || [];
      setIncidents(list);
      setPageInfo({
        page: res.page ?? 0,
        totalPages: res.totalPages ?? 1,
        totalElements: res.totalElements ?? list.length,
        hasNext: Boolean(res.hasNext),
        hasPrevious: Boolean(res.hasPrevious),
      });
      setSelectedId((prev) =>
        prev && list.some((i) => i.incidentId === prev) ? prev : list[0]?.incidentId || null
      );
    } catch (err) {
      setFeedback({ type: 'error', text: extractErrorMessage(err, 'Failed to load crisis queue.') });
    } finally {
      setLoadingList(false);
    }
  }, [statusFilter, severityFilter, page]);

  const loadDetail = useCallback(async (incidentId) => {
    if (!incidentId) {
      setDetail(null);
      return;
    }
    setLoadingDetail(true);
    try {
      const res = await chatTriageApi.getIncidentDetail(incidentId);
      setDetail(res);
      setResolutionNotes(res.incident?.resolutionNotes || '');
    } catch (err) {
      setFeedback({ type: 'error', text: extractErrorMessage(err, 'Failed to load incident details.') });
    } finally {
      setLoadingDetail(false);
    }
  }, []);

  useEffect(() => {
    loadIncidents();
  }, [loadIncidents]);

  useEffect(() => {
    loadDetail(selectedId);
  }, [selectedId, loadDetail]);

  useEffect(() => {
    const disconnect = connectRealtimeSocket({
      channel: 'triage',
      onStatusChange: setWsStatus,
      onEvent: (event) => {
        if (
          event.type === 'NEW_INCIDENT' ||
          event.type === 'INCIDENT_UPDATED' ||
          event.type === 'NEW_INTERVENTION_MESSAGE'
        ) {
          loadIncidents();
          if (selectedId) {
            loadDetail(selectedId);
          }
          if (onSummaryChanged) onSummaryChanged();
        }
      },
    });
    return () => disconnect();
  }, [loadIncidents, loadDetail, selectedId, onSummaryChanged]);

  async function handleAcknowledge() {
    if (!selectedId) return;
    setSubmitting(true);
    setFeedback({ type: '', text: '' });
    try {
      await chatTriageApi.acknowledgeIncident(selectedId);
      setFeedback({ type: 'success', text: 'Incident acknowledged and assigned to you.' });
      await Promise.all([loadIncidents(), loadDetail(selectedId)]);
      if (onSummaryChanged) onSummaryChanged();
    } catch (err) {
      setFeedback({ type: 'error', text: extractErrorMessage(err, 'Could not acknowledge incident.') });
    } finally {
      setSubmitting(false);
    }
  }

  async function handleStatusUpdate(nextStatus) {
    if (!selectedId) return;
    setSubmitting(true);
    setFeedback({ type: '', text: '' });
    try {
      await chatTriageApi.updateIncidentStatus(selectedId, {
        status: nextStatus,
        resolutionNotes: resolutionNotes.trim(),
      });
      setFeedback({ type: 'success', text: `Case status updated to ${nextStatus}.` });
      await Promise.all([loadIncidents(), loadDetail(selectedId)]);
      if (onSummaryChanged) onSummaryChanged();
    } catch (err) {
      setFeedback({ type: 'error', text: extractErrorMessage(err, 'Could not update case status.') });
    } finally {
      setSubmitting(false);
    }
  }

  async function handleSendIntervention(e) {
    e.preventDefault();
    if (!selectedId || !interventionDraft.trim()) return;
    setSubmitting(true);
    setFeedback({ type: '', text: '' });
    try {
      await chatTriageApi.sendCounselorIntervention(selectedId, interventionDraft.trim());
      setInterventionDraft('');
      setFeedback({ type: 'success', text: 'Private supportive check-in sent to student.' });
      await Promise.all([loadIncidents(), loadDetail(selectedId)]);
      if (onSummaryChanged) onSummaryChanged();
    } catch (err) {
      setFeedback({ type: 'error', text: extractErrorMessage(err, 'Could not send check-in message.') });
    } finally {
      setSubmitting(false);
    }
  }

  const incident = detail?.incident;

  return (
    <div className="card">
      <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.75rem', marginBottom: '1rem' }}>
        <div>
          <h3 style={{ margin: 0 }}>Student Support &amp; Crisis Queue</h3>
          <p className="card-subtitle" style={{ margin: '0.2rem 0 0' }}>
            Real-time student distress alerts appear here while keeping personal student identities
            completely private.
          </p>
        </div>
        <div className="actions-row">
          <span className={`badge ${wsStatus === 'connected' ? 'badge-success' : 'badge-neutral'}`}>
            {wsStatus === 'connected' ? '● Live Updates' : '○ Connecting...'}
          </span>
          <select
            id="triage-severity-filter"
            name="severityFilter"
            className="form-select"
            style={{ width: 'auto', padding: '0.4rem 0.65rem', fontSize: '0.82rem' }}
            value={severityFilter}
            onChange={(e) => {
              setPage(0);
              setSeverityFilter(e.target.value);
            }}
          >
            <option value="">All Priority Levels</option>
            <option value="ACUTE_RED">Urgent Priority</option>
            <option value="MODERATE_AMBER">Elevated Concern</option>
          </select>
          <select
            id="triage-status-filter"
            name="statusFilter"
            className="form-select"
            style={{ width: 'auto', padding: '0.4rem 0.65rem', fontSize: '0.82rem' }}
            value={statusFilter}
            onChange={(e) => {
              setPage(0);
              setStatusFilter(e.target.value);
            }}
          >
            <option value="">All Statuses</option>
            <option value="OPEN">Open</option>
            <option value="ACKNOWLEDGED">Acknowledged</option>
            <option value="IN_PROGRESS">In Progress</option>
            <option value="RESOLVED">Resolved</option>
          </select>
          <button type="button" className="btn btn-secondary btn-sm" onClick={loadIncidents}>
            Refresh
          </button>
        </div>
      </div>

      {feedback.text && (
        <div className={`alert ${feedback.type === 'success' ? 'alert-success' : 'alert-error'}`}>
          {feedback.text}
        </div>
      )}

      {loadingList ? (
        <div style={{ color: 'var(--text-muted)' }}>Loading student support alerts...</div>
      ) : incidents.length === 0 ? (
        <div className="alert alert-info" style={{ marginBottom: 0 }}>
          No support alerts match the selected filters right now. New elevated or urgent student
          alerts from campus rooms will appear here automatically.
        </div>
      ) : (
        <div className="triage-layout">
          <div style={{ display: 'grid', gap: '0.65rem', maxHeight: '640px', overflowY: 'auto' }}>
            {incidents.map((item) => (
              <button
                key={item.incidentId}
                type="button"
                className={`incident-item ${item.severity === 'ACUTE_RED' ? 'acute' : 'amber'} ${
                  selectedId === item.incidentId ? 'selected' : ''
                }`}
                onClick={() => setSelectedId(item.incidentId)}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.4rem', flexWrap: 'wrap' }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
                    <span
                      className={`badge ${
                        item.severity === 'ACUTE_RED' ? 'badge-danger' : 'badge-warning'
                      }`}
                    >
                      {formatSeverityLabel(item.severity)} · {item.riskScore}/100
                    </span>
                    <span className="badge badge-neutral">{formatIncidentStatus(item.status)}</span>
                  </div>
                  <span style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>
                    {new Date(item.createdAt).toLocaleTimeString([], {
                      hour: '2-digit',
                      minute: '2-digit',
                    })}
                  </span>
                </div>

                <div style={{ fontWeight: 700, marginTop: '0.45rem', fontSize: '0.92rem' }}>
                  {item.studentHandle}{' '}
                  <span style={{ fontWeight: 400, color: 'var(--text-muted)' }}>
                    in {item.roomName}
                  </span>
                </div>
                <div
                  style={{
                    fontSize: '0.82rem',
                    color: 'var(--text-muted)',
                    marginTop: '0.25rem',
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                    display: '-webkit-box',
                    WebkitLineClamp: 2,
                    WebkitBoxOrient: 'vertical',
                  }}
                >
                  “{item.messageExcerpt}”
                </div>
                <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)', marginTop: '0.4rem' }}>
                  {formatTriageSource(item.triageSource)}
                  {item.smsDispatched && ` · SMS Alert Sent (${item.smsRecipientCount})`}
                  {item.assignedCounselorName && ` · Assigned: ${item.assignedCounselorName}`}
                </div>
              </button>
            ))}

            {pageInfo.totalPages > 1 && (
              <div className="actions-row" style={{ justifyContent: 'space-between', paddingTop: '0.4rem' }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  disabled={!pageInfo.hasPrevious || loadingList}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  ← Previous
                </button>
                <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>
                  Page {pageInfo.page + 1} of {pageInfo.totalPages} ({pageInfo.totalElements} total)
                </span>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  disabled={!pageInfo.hasNext || loadingList}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Next →
                </button>
              </div>
            )}
          </div>

          <div className="card" style={{ padding: '1.1rem', boxShadow: 'none' }}>
            {loadingDetail || !incident ? (
              <div style={{ color: 'var(--text-muted)' }}>Select an incident to inspect details...</div>
            ) : (
              <div style={{ display: 'grid', gap: '1rem' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
                  <div>
                    <h4 style={{ margin: 0, fontSize: '1rem' }}>
                      Case: {incident.studentHandle} ({incident.roomName})
                    </h4>
                    <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                      {formatTriageSource(incident.triageSource)} · {new Date(incident.createdAt).toLocaleString()}
                    </div>
                  </div>
                  <span
                    className={`badge ${
                      incident.severity === 'ACUTE_RED' ? 'badge-danger' : 'badge-warning'
                    }`}
                  >
                    {formatSeverityLabel(incident.severity)} ({incident.riskScore}/100)
                  </span>
                </div>

                <div className="alert alert-info" style={{ margin: 0 }}>
                  <strong>Assessment Summary:</strong> {incident.aiRationale}
                </div>

                <div>
                  <div className="form-label">Recent Room Conversation</div>
                  <div style={{ display: 'grid', gap: '0.4rem' }}>
                    {(detail.roomContext || []).map((msg) => (
                      <div
                        key={msg.messageId}
                        className={`context-msg ${msg.isTriggerMessage ? 'trigger' : ''}`}
                      >
                        <strong>{msg.senderDisplayName}:</strong> {msg.content}
                      </div>
                    ))}
                  </div>
                </div>

                {(detail.smsAlerts || []).length > 0 && (
                  <div>
                    <div className="form-label">On-Call Alert History</div>
                    <div style={{ display: 'grid', gap: '0.35rem' }}>
                      {detail.smsAlerts.map((alert) => (
                        <div key={alert.alertId} className="context-msg">
                          <strong>{alert.counselorName}</strong> ({alert.recipientMobile}) —{' '}
                          <span
                            className={`badge ${
                              alert.deliveryStatus === 'TWILIO_FAILED_FALLBACK' ||
                              alert.deliveryStatus === 'NO_ON_CALL_RECIPIENT'
                                ? 'badge-warning'
                                : 'badge-primary'
                            }`}
                          >
                            {formatAlertDeliveryStatus(alert.deliveryStatus)}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>
                )}

                <div>
                  <div className="form-label">
                    Private 1-on-1 Supportive Check-In ({(detail.interventions || []).length})
                  </div>
                  <div
                    className="chat-messages"
                    style={{
                      maxHeight: '200px',
                      minHeight: '90px',
                      border: '1px solid var(--border)',
                      borderRadius: '10px',
                      padding: '0.65rem',
                      marginBottom: '0.5rem',
                    }}
                  >
                    {(detail.interventions || []).length === 0 ? (
                      <div style={{ fontSize: '0.82rem', color: 'var(--text-muted)' }}>
                        No private check-in messages sent yet. Reach out directly below.
                      </div>
                    ) : (
                      detail.interventions.map((m) => (
                        <div
                          key={m.interventionId}
                          className={`chat-bubble ${
                            m.senderRole === 'ROLE_COUNSELOR' ? 'counselor own' : ''
                          }`}
                          style={{ padding: '0.55rem 0.75rem' }}
                        >
                          <div className="chat-bubble-meta">
                            <strong>{m.senderDisplayName}</strong>
                            <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                              {new Date(m.createdAt).toLocaleTimeString([], {
                                hour: '2-digit',
                                minute: '2-digit',
                              })}
                            </span>
                          </div>
                          <div className="chat-bubble-content" style={{ fontSize: '0.86rem' }}>
                            {m.content}
                          </div>
                        </div>
                      ))
                    )}
                  </div>

                  <form className="chat-composer" onSubmit={handleSendIntervention} style={{ borderTop: 'none', paddingTop: 0 }}>
                    <textarea
                      id="counselor-intervention-input"
                      name="interventionMessage"
                      rows={2}
                      maxLength={1000}
                      className="form-textarea"
                      value={interventionDraft}
                      onChange={(e) => setInterventionDraft(e.target.value)}
                      placeholder="Send a warm, confidential check-in message directly to this student..."
                    />
                    <button
                      type="submit"
                      className="btn btn-primary btn-sm"
                      disabled={submitting || !interventionDraft.trim()}
                    >
                      Send Check-In
                    </button>
                  </form>
                </div>

                <div style={{ borderTop: '1px solid var(--border)', paddingTop: '0.85rem' }}>
                  <div className="form-group" style={{ marginBottom: '0.65rem' }}>
                    <label className="form-label" htmlFor="resolutionNotes">
                      Clinical Case / Resolution Notes
                    </label>
                    <textarea
                      id="resolutionNotes"
                      rows={2}
                      maxLength={1000}
                      className="form-textarea"
                      value={resolutionNotes}
                      onChange={(e) => setResolutionNotes(e.target.value)}
                      placeholder="Document intervention steps taken before resolving..."
                    />
                  </div>
                  <div className="actions-row">
                    {incident.status === 'OPEN' && (
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={submitting}
                        onClick={handleAcknowledge}
                      >
                        Acknowledge Case
                      </button>
                    )}
                    {incident.status !== 'IN_PROGRESS' && incident.status !== 'RESOLVED' && (
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        disabled={submitting}
                        onClick={() => handleStatusUpdate('IN_PROGRESS')}
                      >
                        Mark In Progress
                      </button>
                    )}
                    {incident.status !== 'RESOLVED' && (
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={submitting}
                        onClick={() => handleStatusUpdate('RESOLVED')}
                      >
                        Resolve Case
                      </button>
                    )}
                  </div>
                </div>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
