import { useEffect, useState } from 'react';
import { chatTriageApi } from '../api/chatTriageApi';
import { extractErrorMessage } from '../api/axiosClient';

const MOOD_OPTIONS = [
  { code: 'CALM', label: 'Calm', icon: '😌' },
  { code: 'HOPEFUL', label: 'Hopeful', icon: '🌱' },
  { code: 'STRESSED', label: 'Stressed', icon: '😓' },
  { code: 'ANXIOUS', label: 'Anxious', icon: '😟' },
  { code: 'OVERWHELMED', label: 'Overwhelmed', icon: '😣' },
  { code: 'NEED_SUPPORT', label: 'Need Support', icon: '🤝' },
];

export default function MoodCheckInPanel({ onOpenToolkit, onOpenRooms }) {
  const [moodCode, setMoodCode] = useState('CALM');
  const [intensity, setIntensity] = useState(3);
  const [note, setNote] = useState('');
  const [history, setHistory] = useState([]);
  const [page, setPage] = useState(0);
  const [pageInfo, setPageInfo] = useState({ totalPages: 1, totalElements: 0, hasNext: false, hasPrevious: false });
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [feedback, setFeedback] = useState(null);
  const [error, setError] = useState('');

  async function loadHistory(targetPage = page) {
    setLoading(true);
    try {
      const res = await chatTriageApi.listMoodCheckIns({ page: targetPage, size: 5 });
      const items = Array.isArray(res) ? res : res.items || [];
      setHistory(items);
      setPageInfo({
        totalPages: res.totalPages ?? 1,
        totalElements: res.totalElements ?? items.length,
        hasNext: Boolean(res.hasNext),
        hasPrevious: Boolean(res.hasPrevious),
      });
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not load mood history.'));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadHistory(page);
  }, [page]);

  async function handleSubmit(e) {
    e.preventDefault();
    if (saving) return;
    setSaving(true);
    setError('');
    setFeedback(null);
    try {
      const res = await chatTriageApi.createMoodCheckIn({
        moodCode,
        intensity: Number(intensity),
        note: note.trim(),
      });
      setNote('');
      setFeedback(res);
      setPage(0);
      await loadHistory(0);
    } catch (err) {
      setError(extractErrorMessage(err, 'Could not save mood check-in.'));
    } finally {
      setSaving(false);
    }
  }

  const moodLookup = Object.fromEntries(MOOD_OPTIONS.map((m) => [m.code, m]));

  return (
    <div className="two-col">
      <div className="card">
        <h3>Daily Mood Check-In</h3>
        <p className="card-subtitle">
          Log how you feel privately. Stored under your anonymous pseudonym only.
        </p>

        {error && <div className="alert alert-error">{error}</div>}
        {feedback && (
          <div className={`alert ${feedback.recommendToolkit ? 'alert-info' : 'alert-success'}`}>
            <div>{feedback.recommendation}</div>
            {feedback.recommendToolkit && (
              <div className="actions-row" style={{ marginTop: '0.55rem' }}>
                {onOpenToolkit && (
                  <button type="button" className="btn btn-primary btn-sm" onClick={onOpenToolkit}>
                    Start Box Breathing
                  </button>
                )}
                {onOpenRooms && (
                  <button type="button" className="btn btn-secondary btn-sm" onClick={onOpenRooms}>
                    Join a Peer Room
                  </button>
                )}
              </div>
            )}
          </div>
        )}

        <form onSubmit={handleSubmit}>
          <div className="form-group">
            <span className="form-label">How are you feeling right now?</span>
            <div className="mood-grid">
              {MOOD_OPTIONS.map((opt) => (
                <button
                  key={opt.code}
                  type="button"
                  className={`mood-option ${moodCode === opt.code ? 'selected' : ''}`}
                  onClick={() => setMoodCode(opt.code)}
                >
                  <span style={{ fontSize: '1.35rem' }}>{opt.icon}</span>
                  <span>{opt.label}</span>
                </button>
              ))}
            </div>
          </div>

          <div className="form-group">
            <label className="form-label" htmlFor="moodIntensity">
              Intensity Level: {intensity} / 5
            </label>
            <input
              id="moodIntensity"
              type="range"
              min="1"
              max="5"
              value={intensity}
              onChange={(e) => setIntensity(Number(e.target.value))}
              style={{ width: '100%' }}
            />
          </div>

          <div className="form-group">
            <label className="form-label" htmlFor="moodNote">
              Private Reflection Note (Optional)
            </label>
            <textarea
              id="moodNote"
              rows={2}
              maxLength={240}
              className="form-textarea"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="What is contributing to how you feel today?"
            />
          </div>

          <button type="submit" className="btn btn-primary" disabled={saving}>
            {saving ? 'Saving...' : 'Save Mood Check-In'}
          </button>
        </form>
      </div>

      <div className="card">
        <h3>Recent Mood History</h3>
        <p className="card-subtitle">
          Showing {history.length} of {pageInfo.totalElements} private check-in(s).
        </p>
        {loading ? (
          <div style={{ color: 'var(--text-muted)', fontSize: '0.88rem' }}>Loading history...</div>
        ) : history.length === 0 ? (
          <div className="alert alert-info" style={{ marginBottom: 0 }}>
            No mood check-ins logged yet. Record your first check-in on the left.
          </div>
        ) : (
          <>
            <div style={{ display: 'grid', gap: '0.6rem', maxHeight: '360px', overflowY: 'auto' }}>
              {history.map((item) => {
                const meta = moodLookup[item.moodCode] || { icon: '🌿', label: item.moodCode };
                return (
                  <div key={item.checkinId} className="context-msg">
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                      <strong>
                        {meta.icon} {meta.label} · Intensity {item.intensity}/5
                      </strong>
                      <span style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>
                        {new Date(item.createdAt).toLocaleString()}
                      </span>
                    </div>
                    {item.note && (
                      <div style={{ marginTop: '0.3rem', color: 'var(--text-muted)' }}>{item.note}</div>
                    )}
                  </div>
                );
              })}
            </div>
            {pageInfo.totalPages > 1 && (
              <div className="actions-row" style={{ justifyContent: 'space-between', marginTop: '0.75rem' }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  disabled={!pageInfo.hasPrevious || loading}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  ← Previous
                </button>
                <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>
                  Page {page + 1} of {pageInfo.totalPages}
                </span>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  disabled={!pageInfo.hasNext || loading}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Next →
                </button>
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
}
