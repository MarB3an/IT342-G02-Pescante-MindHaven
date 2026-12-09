import { useCallback, useEffect, useState } from 'react';
import { chatTriageApi, connectRealtimeSocket } from '../api/chatTriageApi';
import { extractErrorMessage } from '../api/axiosClient';
import { formatIncidentStatus } from '../utils/validators';

export default function StudentCheckInsPanel() {
  const [threads, setThreads] = useState([]);
  const [selectedId, setSelectedId] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [replyText, setReplyText] = useState('');
  const [sending, setSending] = useState(false);

  const loadCheckIns = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const list = await chatTriageApi.listStudentCheckIns();
      setThreads(list);
      setSelectedId((prev) =>
        prev && list.some((t) => t.incidentId === prev) ? prev : list[0]?.incidentId || null
      );
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not load private support check-ins.'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadCheckIns();
    const disconnect = connectRealtimeSocket({
      channel: 'user',
      onEvent: (event) => {
        if (event.type === 'NEW_INTERVENTION_MESSAGE' || event.type === 'CHECKIN_UPDATED') {
          loadCheckIns();
        }
      },
    });
    return () => disconnect();
  }, [loadCheckIns]);

  const activeThread = threads.find((t) => t.incidentId === selectedId) || null;

  async function handleReply(e) {
    e.preventDefault();
    if (!activeThread || !replyText.trim()) return;
    setSending(true);
    setError('');
    try {
      const newMsg = await chatTriageApi.replyStudentCheckIn(
        activeThread.incidentId,
        replyText.trim()
      );
      setReplyText('');
      setThreads((prev) =>
        prev.map((t) =>
          t.incidentId === activeThread.incidentId
            ? { ...t, messages: [...(t.messages || []), newMsg] }
            : t
        )
      );
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not send reply.'));
    } finally {
      setSending(false);
    }
  }

  if (loading) {
    return <div className="card">Loading private counselor check-ins...</div>;
  }

  return (
    <div className="card">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.5rem' }}>
        <div>
          <h3 style={{ margin: 0 }}>Private Counselor Check-Ins</h3>
          <p className="card-subtitle" style={{ margin: '0.2rem 0 0' }}>
            One-on-one confidential messages between you and a campus counselor. Never visible to
            peer chatrooms; your real identity remains hidden.
          </p>
        </div>
        <button type="button" className="btn btn-secondary btn-sm" onClick={loadCheckIns}>
          Refresh
        </button>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      {threads.length === 0 ? (
        <div className="alert alert-info" style={{ marginBottom: 0 }}>
          You have no active counselor check-ins right now. If a chat message triggers crisis
          triage, a counselor can reach out to you privately right here.
        </div>
      ) : (
        <div className="triage-layout" style={{ marginTop: '1rem' }}>
          <div style={{ display: 'grid', gap: '0.6rem' }}>
            {threads.map((t) => (
              <button
                key={t.incidentId}
                type="button"
                className={`incident-item ${t.severity === 'ACUTE_RED' ? 'acute' : 'amber'} ${
                  selectedId === t.incidentId ? 'selected' : ''
                }`}
                onClick={() => setSelectedId(t.incidentId)}
              >
                <div style={{ display: 'flex', justifyContent: 'space-between', gap: '0.5rem' }}>
                  <strong style={{ fontSize: '0.9rem' }}>{t.roomName}</strong>
                  <span className={`badge ${t.status === 'RESOLVED' ? 'badge-success' : 'badge-primary'}`}>
                    {formatIncidentStatus(t.status)}
                  </span>
                </div>
                <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)', marginTop: '0.25rem' }}>
                  Counselor: {t.assignedCounselorName || 'Pending assignment'} ·{' '}
                  {(t.messages || []).length} message(s)
                </div>
              </button>
            ))}
          </div>

          {activeThread && (
            <div className="card" style={{ padding: '1rem', boxShadow: 'none' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.75rem' }}>
                <div>
                  <strong>{activeThread.roomName} — Private Support</strong>
                  <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                    Counselor: {activeThread.assignedCounselorName || 'Awaiting counselor response'}
                  </div>
                </div>
                <span className="badge badge-primary">{formatIncidentStatus(activeThread.status)}</span>
              </div>

              <div className="chat-messages" style={{ maxHeight: '320px', minHeight: '180px' }}>
                {(activeThread.messages || []).length === 0 ? (
                  <div className="alert alert-info" style={{ margin: 0 }}>
                    A campus counselor has been notified. You can also leave a private note below
                    while waiting.
                  </div>
                ) : (
                  activeThread.messages.map((m) => (
                    <div
                      key={m.interventionId}
                      className={`chat-bubble ${
                        m.senderRole === 'ROLE_STUDENT' ? 'own' : 'counselor'
                      }`}
                    >
                      <div className="chat-bubble-meta">
                        <strong>
                          {m.senderRole === 'ROLE_COUNSELOR' ? '🩺 ' : '🌿 '}
                          {m.senderDisplayName}
                        </strong>
                        <span style={{ color: 'var(--text-muted)', fontSize: '0.74rem' }}>
                          {new Date(m.createdAt).toLocaleString()}
                        </span>
                      </div>
                      <div className="chat-bubble-content">{m.content}</div>
                    </div>
                  ))
                )}
              </div>

              <form className="chat-composer" onSubmit={handleReply}>
                <textarea
                  id="checkin-reply-input"
                  name="checkinReply"
                  rows={2}
                  maxLength={1000}
                  className="form-textarea"
                  value={replyText}
                  onChange={(e) => setReplyText(e.target.value)}
                  placeholder="Write a private reply to your counselor..."
                />
                <button
                  type="submit"
                  className="btn btn-primary"
                  disabled={sending || !replyText.trim()}
                >
                  {sending ? 'Sending...' : 'Reply'}
                </button>
              </form>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
