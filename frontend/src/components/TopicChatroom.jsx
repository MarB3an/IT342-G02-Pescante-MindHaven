import { useCallback, useEffect, useRef, useState } from 'react';
import { chatTriageApi, connectRealtimeSocket } from '../api/chatTriageApi';
import { extractErrorMessage } from '../api/axiosClient';
import { useAuth } from '../hooks/useAuth';
import { AVATAR_META, formatSeverityLabel } from '../utils/validators';

export default function TopicChatroom({
  initialRoomId = null,
  onOpenToolkit,
  onOpenCheckIns,
}) {
  const { user } = useAuth();
  const isCounselor = user?.role === 'ROLE_COUNSELOR';

  const [rooms, setRooms] = useState([]);
  const [selectedRoomId, setSelectedRoomId] = useState(initialRoomId);
  const [roomMeta, setRoomMeta] = useState(null);
  const [messages, setMessages] = useState([]);
  const [pagination, setPagination] = useState({ page: 0, hasNext: false, totalElements: 0 });
  const [loadingRooms, setLoadingRooms] = useState(true);
  const [loadingMessages, setLoadingMessages] = useState(false);
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [busyMessageId, setBusyMessageId] = useState(null);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const [draft, setDraft] = useState('');
  const [sending, setSending] = useState(false);
  const [wsStatus, setWsStatus] = useState('disconnected');
  const [safetyAlert, setSafetyAlert] = useState(null);

  const bottomRef = useRef(null);

  const loadRooms = useCallback(async () => {
    setLoadingRooms(true);
    setError('');
    try {
      const list = await chatTriageApi.listRooms();
      setRooms(list);
      setSelectedRoomId((prev) => {
        if (prev && list.some((r) => r.roomId === prev)) return prev;
        if (initialRoomId && list.some((r) => r.roomId === initialRoomId)) return initialRoomId;
        return list[0]?.roomId || null;
      });
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not load topic rooms.'));
    } finally {
      setLoadingRooms(false);
    }
  }, [initialRoomId]);

  useEffect(() => {
    loadRooms();
  }, [loadRooms]);

  useEffect(() => {
    if (initialRoomId) {
      setSelectedRoomId(initialRoomId);
    }
  }, [initialRoomId]);

  const loadMessages = useCallback(async (roomId) => {
    if (!roomId) return;
    setLoadingMessages(true);
    setError('');
    try {
      const data = await chatTriageApi.getRoomMessages(roomId, { page: 0, size: 30 });
      setRoomMeta(data.room);
      setMessages(data.messages || []);
      setPagination(data.pagination || { page: 0, hasNext: false, totalElements: 0 });
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not load chatroom messages.'));
    } finally {
      setLoadingMessages(false);
    }
  }, []);

  async function handleLoadEarlier() {
    if (!selectedRoomId || !pagination.hasNext || loadingOlder) return;
    setLoadingOlder(true);
    setError('');
    try {
      const nextPage = (pagination.page || 0) + 1;
      const data = await chatTriageApi.getRoomMessages(selectedRoomId, { page: nextPage, size: 30 });
      const older = data.messages || [];
      setMessages((prev) => {
        const existingIds = new Set(prev.map((m) => m.messageId));
        const uniqueOlder = older.filter((m) => !existingIds.has(m.messageId));
        return [...uniqueOlder, ...prev];
      });
      setPagination(data.pagination || { page: nextPage, hasNext: false, totalElements: 0 });
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not load earlier messages.'));
    } finally {
      setLoadingOlder(false);
    }
  }

  useEffect(() => {
    if (!selectedRoomId) return undefined;
    loadMessages(selectedRoomId);
    setSafetyAlert(null);
    setNotice('');

    const disconnect = connectRealtimeSocket({
      channel: 'room',
      roomId: selectedRoomId,
      onStatusChange: setWsStatus,
      onEvent: (event) => {
        if (event.type === 'NEW_MESSAGE' && event.payload) {
          const incoming = event.payload;
          setMessages((prev) => {
            if (prev.some((m) => m.messageId === incoming.messageId)) {
              return prev;
            }
            return [
              ...prev,
              {
                ...incoming,
                isOwnMessage: incoming.senderId === user?.id,
              },
            ];
          });
          setRooms((prev) =>
            prev.map((r) =>
              r.roomId === selectedRoomId
                ? { ...r, messageCount: (r.messageCount || 0) + 1 }
                : r
            )
          );
        } else if (event.type === 'MESSAGE_SUPPORT_UPDATED' && event.payload) {
          const { messageId, supportCount } = event.payload;
          setMessages((prev) =>
            prev.map((m) => (m.messageId === messageId ? { ...m, supportCount } : m))
          );
        } else if (event.type === 'MESSAGE_REMOVED' && event.payload) {
          const { messageId, removedReason } = event.payload;
          setMessages((prev) =>
            prev.map((m) =>
              m.messageId === messageId
                ? {
                    ...m,
                    removed: true,
                    removedReason,
                    content: '[Message removed by counselor moderation]',
                  }
                : m
            )
          );
        }
      },
    });

    return () => disconnect();
  }, [selectedRoomId, loadMessages, user?.id]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages.length]);

  async function handleSend(e) {
    e.preventDefault();
    const content = draft.trim();
    if (!content || !selectedRoomId) return;

    setSending(true);
    setError('');
    setNotice('');
    try {
      const res = await chatTriageApi.postMessage(selectedRoomId, content);
      setDraft('');
      if (res.message) {
        setMessages((prev) => {
          if (prev.some((m) => m.messageId === res.message.messageId)) {
            return prev;
          }
          return [...prev, res.message];
        });
      }
      if (res.safetyAlert) {
        setSafetyAlert(res.safetyAlert);
      }
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not send message.'));
    } finally {
      setSending(false);
    }
  }

  async function handleToggleSupport(messageId) {
    if (busyMessageId) return;
    setBusyMessageId(messageId);
    try {
      const res = await chatTriageApi.toggleSupport(selectedRoomId, messageId);
      setMessages((prev) =>
        prev.map((m) =>
          m.messageId === messageId
            ? { ...m, supportCount: res.supportCount, supportedByMe: res.supportedByMe }
            : m
        )
      );
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not update support reaction.'));
    } finally {
      setBusyMessageId(null);
    }
  }

  async function handleReportMessage(messageId) {
    if (busyMessageId) return;
    if (!window.confirm('Flag this message privately for a campus counselor to review?')) {
      return;
    }
    setBusyMessageId(messageId);
    setError('');
    setNotice('');
    try {
      const res = await chatTriageApi.reportMessage(
        selectedRoomId,
        messageId,
        'Peer expressed concern and requested supportive counselor check-in.'
      );
      setNotice(res.message || 'Flagged for supportive counselor review.');
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not flag message.'));
    } finally {
      setBusyMessageId(null);
    }
  }

  async function handleModerateMessage(messageId) {
    if (busyMessageId) return;
    if (!window.confirm('Are you sure you want to permanently hide this message from peer view?')) {
      return;
    }
    setBusyMessageId(messageId);
    setError('');
    setNotice('');
    try {
      await chatTriageApi.moderateMessage(
        messageId,
        'Removed by campus counselor to maintain peer chatroom safety.'
      );
      setMessages((prev) =>
        prev.map((m) =>
          m.messageId === messageId
            ? {
                ...m,
                removed: true,
                content: '[Message removed by counselor moderation]',
              }
            : m
        )
      );
      setNotice('Message moderated and removed from peer visibility.');
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not remove message.'));
    } finally {
      setBusyMessageId(null);
    }
  }

  if (loadingRooms) {
    return <div className="card">Loading topic chatrooms...</div>;
  }

  if (rooms.length === 0) {
    return (
      <div className="card">
        <h3>No Active Topic Rooms</h3>
        <p className="card-subtitle">
          A system administrator has not activated any peer support topic rooms yet.
        </p>
      </div>
    );
  }

  return (
    <div className="chat-layout">
      <div className="card" style={{ padding: '1rem' }}>
        <h3 style={{ marginBottom: '0.25rem' }}>Topic Rooms</h3>
        <p className="card-subtitle" style={{ marginBottom: '0.75rem' }}>
          Select a peer support space to join live.
        </p>
        <div className="room-list">
          {rooms.map((room) => (
            <button
              key={room.roomId}
              type="button"
              className={`room-list-btn ${selectedRoomId === room.roomId ? 'active' : ''}`}
              onClick={() => setSelectedRoomId(room.roomId)}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.5rem' }}>
                <strong style={{ fontSize: '0.9rem' }}>{room.roomName}</strong>
                <span className="badge badge-neutral">{room.messageCount ?? 0}</span>
              </div>
              <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', marginTop: '0.25rem' }}>
                {room.description}
              </div>
            </button>
          ))}
        </div>
      </div>

      <div className="card chat-window">
        <div className="chat-header">
          <div>
            <h3 style={{ margin: 0 }}>{roomMeta?.roomName || 'Peer Support Room'}</h3>
            <p className="card-subtitle" style={{ margin: '0.2rem 0 0' }}>
              {roomMeta?.description}
            </p>
          </div>
          <div className="actions-row">
            <span className={`badge ${wsStatus === 'connected' ? 'badge-success' : 'badge-neutral'}`}>
              {wsStatus === 'connected' ? '● Live' : '○ Connecting...'}
            </span>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => loadMessages(selectedRoomId)}
            >
              Refresh
            </button>
          </div>
        </div>

        {error && (
          <div className="alert alert-error" style={{ marginTop: '0.75rem', marginBottom: 0 }}>
            {error}
          </div>
        )}
        {notice && (
          <div className="alert alert-success" style={{ marginTop: '0.75rem', marginBottom: 0 }}>
            {notice}
          </div>
        )}

        {safetyAlert && (
          <div
            className={`safety-banner ${safetyAlert.severity === 'MODERATE_AMBER' ? 'amber' : ''}`}
            role="alert"
          >
            <div style={{ fontWeight: 700, marginBottom: '0.25rem' }}>
              {safetyAlert.severity === 'ACUTE_RED' ? '🚨 ' : '💛 '}
              {safetyAlert.title}
            </div>
            <div style={{ fontSize: '0.86rem', marginBottom: '0.6rem' }}>
              {safetyAlert.guidance}
            </div>
            <div style={{ fontSize: '0.8rem', marginBottom: '0.65rem' }}>
              <strong>24/7 Crisis Hotlines:</strong>{' '}
              {(safetyAlert.hotlines || []).map((h) => `${h.name}: ${h.number}`).join(' · ')}
            </div>
            <div className="actions-row">
              {onOpenToolkit && (
                <button
                  type="button"
                  className="btn btn-primary btn-sm"
                  onClick={onOpenToolkit}
                >
                  Open Calm Toolkit (Box Breathing)
                </button>
              )}
              {onOpenCheckIns && (
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={onOpenCheckIns}
                >
                  View Private Counselor Check-Ins
                </button>
              )}
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => setSafetyAlert(null)}
              >
                Dismiss
              </button>
            </div>
          </div>
        )}

        <div className="chat-messages">
          {!loadingMessages && pagination.hasNext && (
            <div style={{ textAlign: 'center', marginBottom: '0.5rem' }}>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={handleLoadEarlier}
                disabled={loadingOlder}
              >
                {loadingOlder ? 'Loading earlier messages...' : 'Load Earlier Messages'}
              </button>
            </div>
          )}
          {loadingMessages ? (
            <div style={{ color: 'var(--text-muted)', fontSize: '0.9rem' }}>
              Loading conversation...
            </div>
          ) : messages.length === 0 ? (
            <div className="alert alert-info" style={{ margin: 0 }}>
              No messages in this room yet. Start a supportive, stigma-free conversation below.
            </div>
          ) : (
            messages.map((msg) => {
              const avatarIcon =
                msg.senderRole === 'ROLE_COUNSELOR'
                  ? '🩺'
                  : AVATAR_META[msg.senderAvatarCode]?.icon || '🌿';

              return (
                <div
                  key={msg.messageId}
                  className={`chat-bubble ${msg.isOwnMessage ? 'own' : ''} ${
                    msg.senderRole === 'ROLE_COUNSELOR' ? 'counselor' : ''
                  } ${msg.removed ? 'removed' : ''}`}
                >
                  <div className="chat-bubble-meta">
                    <div style={{ display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
                      <span>{avatarIcon}</span>
                      <strong>{msg.senderDisplayName}</strong>
                      {msg.senderRole === 'ROLE_COUNSELOR' && (
                        <span className="badge badge-primary">Campus Counselor</span>
                      )}
                      {isCounselor && msg.riskLevel && msg.riskLevel !== 'LOW_GREEN' && (
                        <span
                          className={`badge ${
                            msg.riskLevel === 'ACUTE_RED' ? 'badge-danger' : 'badge-warning'
                          }`}
                        >
                          {formatSeverityLabel(msg.riskLevel)} ({msg.riskScore}/100)
                        </span>
                      )}
                    </div>
                    <span style={{ color: 'var(--text-muted)', fontSize: '0.75rem' }}>
                      {new Date(msg.createdAt).toLocaleTimeString([], {
                        hour: '2-digit',
                        minute: '2-digit',
                      })}
                    </span>
                  </div>

                  <div className="chat-bubble-content">{msg.content}</div>

                  {!msg.removed && (
                    <div className="chat-bubble-actions">
                      <button
                        type="button"
                        className={`btn btn-sm ${
                          msg.supportedByMe ? 'btn-primary' : 'btn-secondary'
                        }`}
                        disabled={busyMessageId === msg.messageId}
                        onClick={() => handleToggleSupport(msg.messageId)}
                      >
                        ♥ Support ({msg.supportCount || 0})
                      </button>

                      {!isCounselor && !msg.isOwnMessage && msg.senderRole === 'ROLE_STUDENT' && (
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          disabled={busyMessageId === msg.messageId}
                          onClick={() => handleReportMessage(msg.messageId)}
                        >
                          ⚑ Flag for Counselor
                        </button>
                      )}

                      {isCounselor && (
                        <button
                          type="button"
                          className="btn btn-danger btn-sm"
                          disabled={busyMessageId === msg.messageId}
                          onClick={() => handleModerateMessage(msg.messageId)}
                        >
                          Remove Message
                        </button>
                      )}
                    </div>
                  )}
                </div>
              );
            })
          )}
          <div ref={bottomRef} />
        </div>

        <form className="chat-composer" onSubmit={handleSend}>
          <textarea
            id="chat-composer-input"
            name="chatMessage"
            rows={2}
            maxLength={1000}
            className="form-textarea"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            placeholder={
              isCounselor
                ? 'Post a supportive counselor message to this room...'
                : 'Share what is on your mind anonymously...'
            }
            onKeyDown={(e) => {
              if (e.key === 'Enter' && !e.shiftKey) {
                e.preventDefault();
                handleSend(e);
              }
            }}
          />
          <button
            type="submit"
            className="btn btn-primary"
            disabled={sending || !draft.trim()}
            style={{ whiteSpace: 'nowrap' }}
          >
            {sending ? 'Sending...' : 'Send'}
          </button>
        </form>
      </div>
    </div>
  );
}
