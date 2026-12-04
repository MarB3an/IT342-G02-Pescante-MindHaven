import { useEffect, useState } from 'react';
import { authApi } from '../api/authApi';
import { dashboardApi } from '../api/dashboardApi';
import { extractErrorMessage } from '../api/axiosClient';
import { useAuth } from '../hooks/useAuth';
import { AVATAR_META } from '../utils/validators';
import AppLayout from '../components/AppLayout';
import CalmToolkitPreview from '../components/CalmToolkitPreview';
import ChangePasswordCard from '../components/ChangePasswordCard';
import FormInput from '../components/FormInput';
import MoodCheckInPanel from '../components/MoodCheckInPanel';
import StudentCheckInsPanel from '../components/StudentCheckInsPanel';
import TopicChatroom from '../components/TopicChatroom';

export default function StudentDashboard() {
  const { updateUserState } = useAuth();

  const [activeTab, setActiveTab] = useState('overview');
  const [selectedRoomId, setSelectedRoomId] = useState(null);
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [pseudonymInput, setPseudonymInput] = useState('');
  const [avatarInput, setAvatarInput] = useState('sparrow');
  const [bioInput, setBioInput] = useState('');
  const [profileStatus, setProfileStatus] = useState({ type: '', text: '' });
  const [savingProfile, setSavingProfile] = useState(false);

  async function loadDashboard() {
    setLoading(true);
    setError('');
    try {
      const res = await dashboardApi.getStudentDashboard();
      setData(res);
      setPseudonymInput(res.profile.displayName || '');
      setAvatarInput(res.profile.avatarCode || 'sparrow');
      setBioInput(res.profile.bio || '');
      updateUserState(res.profile);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load student dashboard.'));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadDashboard();
  }, []);

  async function handleSaveProfile(e) {
    e.preventDefault();
    setProfileStatus({ type: '', text: '' });
    setSavingProfile(true);
    try {
      const updated = await authApi.updateProfile({
        pseudonymHandle: pseudonymInput.trim(),
        avatarCode: avatarInput,
        bio: bioInput.trim(),
      });
      setData((prev) => ({ ...prev, profile: updated }));
      updateUserState(updated);
      setProfileStatus({ type: 'success', text: 'Pseudonymous profile updated in database.' });
    } catch (err) {
      setProfileStatus({ type: 'error', text: extractErrorMessage(err, 'Could not update profile.') });
    } finally {
      setSavingProfile(false);
    }
  }

  async function handleRegenerate() {
    setProfileStatus({ type: '', text: '' });
    setSavingProfile(true);
    try {
      const updated = await dashboardApi.regeneratePseudonym();
      setPseudonymInput(updated.displayName);
      setData((prev) => ({ ...prev, profile: updated }));
      updateUserState(updated);
      setProfileStatus({ type: 'success', text: `Generated new handle: ${updated.displayName}` });
    } catch (err) {
      setProfileStatus({ type: 'error', text: extractErrorMessage(err, 'Could not regenerate handle.') });
    } finally {
      setSavingProfile(false);
    }
  }

  const navItems = [
    { id: 'overview', label: 'Overview' },
    { id: 'rooms', label: 'Live Topic Rooms', badge: data?.activeTopicRooms?.length ?? 0 },
    { id: 'checkins', label: 'Counselor Check-Ins' },
    { id: 'mood', label: 'Mood Check-In' },
    { id: 'toolkit', label: 'Calm Toolkit' },
    { id: 'profile', label: 'Profile & Security' },
  ];

  const profile = data?.profile;
  const avatarInfo = AVATAR_META[profile?.avatarCode] || AVATAR_META.sparrow;

  return (
    <AppLayout
      title="Student Peer Support Space"
      subtitle="Protected pseudonymous environment — your real campus email is never exposed."
      navItems={navItems}
      activeTab={activeTab}
      onTabChange={setActiveTab}
    >
      {error && <div className="alert alert-error">{error}</div>}
      {loading && <div className="card">Loading your MindHaven space...</div>}

      {!loading && data && activeTab === 'overview' && (
        <>
          <div className="stats-grid">
            <div className="stat-card">
              <div className="stat-label">Your Pseudonym</div>
              <div className="stat-value" style={{ fontSize: '1.35rem' }}>
                {avatarInfo.icon} {profile.displayName}
              </div>
            </div>
            <div className="stat-card">
              <div className="stat-label">Privacy Protection</div>
              <div className="stat-value" style={{ fontSize: '1.1rem', color: 'var(--success)' }}>
                Zero-PII Active
              </div>
              <div className="field-hint">{data.privacyStatus.hashingAlgorithm}</div>
            </div>
            <div className="stat-card">
              <div className="stat-label">Active Topic Rooms</div>
              <div className="stat-value">{data.activeTopicRooms.length}</div>
              <div className="field-hint">Real-time WebSocket peer chat active</div>
            </div>
          </div>

          <div className="card">
            <h3>Calm Space Quick Access</h3>
            <p className="card-subtitle">
              Take a moment to ground yourself anytime (SRS Feature 4).
            </p>
            <CalmToolkitPreview />
          </div>

          <div className="card">
            <h3>Available Peer Support Topic Chatrooms</h3>
            <p className="card-subtitle">
              Join any active room anonymously. Messages are protected by real-time crisis triage.
            </p>
            <div className="rooms-grid">
              {data.activeTopicRooms.map((room) => (
                <div key={room.roomId} className="room-card">
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.5rem' }}>
                    <h4 style={{ margin: 0 }}>{room.roomName}</h4>
                    <span className="badge badge-neutral">{room.messageCount ?? 0} msgs</span>
                  </div>
                  <p style={{ marginTop: '0.4rem' }}>{room.description}</p>
                  <button
                    type="button"
                    className="btn btn-primary btn-sm"
                    onClick={() => {
                      setSelectedRoomId(room.roomId);
                      setActiveTab('rooms');
                    }}
                  >
                    Enter Live Room →
                  </button>
                </div>
              ))}
            </div>
          </div>
        </>
      )}

      {!loading && data && activeTab === 'profile' && (
        <div className="two-col">
          <div className="card">
            <h3>Customize Pseudonymous Identity (FR-006)</h3>
            <p className="card-subtitle">
              Choose a calming pseudonym, avatar, and short anonymous bio. Real names, emails, and
              student numbers are blocked automatically to keep you anonymous.
            </p>

            {profileStatus.text && (
              <div className={`alert ${profileStatus.type === 'success' ? 'alert-success' : 'alert-error'}`}>
                {profileStatus.text}
              </div>
            )}

            <form onSubmit={handleSaveProfile}>
              <FormInput
                id="pseudonymHandle"
                label="Pseudonym Handle"
                value={pseudonymInput}
                onChange={(e) => setPseudonymInput(e.target.value)}
                hint="4-30 characters, starts with a letter, no email or numeric ID patterns."
                required
              />

              <div className="form-group">
                <span className="form-label">Avatar Icon</span>
                <div className="avatar-grid">
                  {(data.availableAvatars || Object.keys(AVATAR_META)).map((code) => (
                    <button
                      key={code}
                      type="button"
                      onClick={() => setAvatarInput(code)}
                      className={`avatar-option ${avatarInput === code ? 'selected' : ''}`}
                    >
                      <span style={{ fontSize: '1.35rem' }}>{AVATAR_META[code]?.icon || '🌿'}</span>
                      <span>{AVATAR_META[code]?.label || code}</span>
                    </button>
                  ))}
                </div>
              </div>

              <div className="form-group">
                <label className="form-label" htmlFor="studentBio">
                  Anonymous Bio / Status Note (Optional)
                </label>
                <textarea
                  id="studentBio"
                  rows={3}
                  maxLength={200}
                  className="form-textarea"
                  value={bioInput}
                  onChange={(e) => setBioInput(e.target.value)}
                  placeholder="Share a brief encouraging note (no real names, emails, or ID numbers)..."
                />
                <div className="field-hint">{bioInput.length}/200 characters</div>
              </div>

              <div className="actions-row">
                <button type="submit" className="btn btn-primary" disabled={savingProfile}>
                  {savingProfile ? 'Saving...' : 'Save Changes'}
                </button>
                <button
                  type="button"
                  className="btn btn-secondary"
                  onClick={handleRegenerate}
                  disabled={savingProfile}
                >
                  Regenerate Random Handle
                </button>
              </div>
            </form>
          </div>

          <ChangePasswordCard />
        </div>
      )}

      {!loading && data && activeTab === 'rooms' && (
        <TopicChatroom
          initialRoomId={selectedRoomId}
          onOpenToolkit={() => setActiveTab('toolkit')}
          onOpenCheckIns={() => setActiveTab('checkins')}
        />
      )}

      {!loading && data && activeTab === 'checkins' && <StudentCheckInsPanel />}

      {!loading && data && activeTab === 'mood' && (
        <MoodCheckInPanel
          onOpenToolkit={() => setActiveTab('toolkit')}
          onOpenRooms={() => setActiveTab('rooms')}
        />
      )}

      {!loading && data && activeTab === 'toolkit' && (
        <div className="card">
          <h3>In-App De-Escalation Toolkit</h3>
          <p className="card-subtitle">
            Interactive box breathing and verified crisis support numbers.
          </p>
          <CalmToolkitPreview />
          <div className="alert alert-info" style={{ marginTop: '1rem', marginBottom: 0 }}>
            <strong>5-4-3-2-1 Sensory Grounding:</strong> Name 5 things you see, 4 things you can
            touch, 3 things you hear, 2 things you smell, and 1 thing you appreciate right now.
          </div>
        </div>
      )}
    </AppLayout>
  );
}
