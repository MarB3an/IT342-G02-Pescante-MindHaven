import { useEffect, useState } from 'react';
import { dashboardApi } from '../api/dashboardApi';
import { extractErrorMessage } from '../api/axiosClient';
import { useAuth } from '../hooks/useAuth';
import AppLayout from '../components/AppLayout';
import ChangePasswordCard from '../components/ChangePasswordCard';
import CounselorTriageQueue from '../components/CounselorTriageQueue';
import FormInput from '../components/FormInput';
import StaffProfileCard from '../components/StaffProfileCard';
import TopicChatroom from '../components/TopicChatroom';

export default function CounselorDashboard() {
  const { updateUserState } = useAuth();

  const [activeTab, setActiveTab] = useState('overview');
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [onCall, setOnCall] = useState(false);
  const [mobileNumber, setMobileNumber] = useState('');
  const [statusMsg, setStatusMsg] = useState({ type: '', text: '' });
  const [saving, setSaving] = useState(false);

  async function loadDashboard() {
    setLoading(true);
    setError('');
    try {
      const res = await dashboardApi.getCounselorDashboard();
      setData(res);
      setOnCall(Boolean(res.counselor.onCall));
      setMobileNumber(res.counselor.mobileNumber || '');
      updateUserState(res.counselor);
    } catch (err) {
      setError(extractErrorMessage(err, 'Failed to load counselor dashboard.'));
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    loadDashboard();
  }, []);

  async function handleSaveAvailability(e) {
    e.preventDefault();
    setStatusMsg({ type: '', text: '' });
    setSaving(true);
    try {
      const updated = await dashboardApi.updateCounselorOnCall({
        onCall,
        mobileNumber: mobileNumber.trim(),
      });
      setData((prev) => ({
        ...prev,
        counselor: updated,
      }));
      updateUserState(updated);
      setStatusMsg({
        type: 'success',
        text: `Availability updated: ${updated.onCall ? 'On-Call Active' : 'Off-Duty'}.`,
      });
      loadDashboard();
    } catch (err) {
      setStatusMsg({
        type: 'error',
        text: extractErrorMessage(err, 'Could not update on-call availability.'),
      });
    } finally {
      setSaving(false);
    }
  }

  const navItems = [
    { id: 'overview', label: 'Crisis Triage Queue', badge: data?.summary?.openCrisisIncidents ?? 0 },
    { id: 'rooms', label: 'Live Monitored Rooms', badge: data?.topicRooms?.length ?? 0 },
    { id: 'availability', label: 'On-Call Roster' },
    { id: 'profile', label: 'Profile & Security' },
  ];

  return (
    <AppLayout
      title="Counselor Support Portal"
      subtitle="Dedicated workspace for reviewing student support alerts and offering timely, confidential care."
      navItems={navItems}
      activeTab={activeTab}
      onTabChange={setActiveTab}
    >
      {error && <div className="alert alert-error">{error}</div>}
      {loading && <div className="card">Loading counselor dashboard...</div>}

      {!loading && data && activeTab === 'overview' && (
        <>
          <div className="stats-grid">
            <div className="stat-card">
              <div className="stat-label">Open Support Alerts</div>
              <div
                className="stat-value"
                style={{
                  color:
                    (data.summary.openCrisisIncidents || 0) > 0 ? 'var(--danger)' : 'var(--success)',
                }}
              >
                {data.summary.openCrisisIncidents ?? 0}
              </div>
              <div className="field-hint">
                {data.summary.acuteCrisisIncidents ?? 0} Urgent priority
              </div>
            </div>
            <div className="stat-card">
              <div className="stat-label">Resolved Cases</div>
              <div className="stat-value">{data.summary.resolvedCrisisIncidents ?? 0}</div>
              <div className="field-hint">Documented interventions</div>
            </div>
            <div className="stat-card">
              <div className="stat-label">On-Call Counselors</div>
              <div className="stat-value">{data.summary.onCallCounselors}</div>
              <div className="field-hint">{data.summary.activeStudents} active students</div>
            </div>
            <div className="stat-card">
              <div className="stat-label">Your Duty Status</div>
              <div style={{ marginTop: '0.5rem' }}>
                <span className={`badge ${data.counselor.onCall ? 'badge-success' : 'badge-neutral'}`}>
                  {data.counselor.onCall ? 'On-Call Active' : 'Off-Duty'}
                </span>
              </div>
            </div>
          </div>

          <CounselorTriageQueue onSummaryChanged={loadDashboard} />
        </>
      )}

      {!loading && data && activeTab === 'availability' && (
        <div className="card" style={{ maxWidth: '580px' }}>
          <h3>On-Call Emergency Alert Settings</h3>
          <p className="card-subtitle">
            Set your on-call duty status and mobile number to receive urgent SMS alerts when a
            student needs immediate assistance.
          </p>

          {statusMsg.text && (
            <div className={`alert ${statusMsg.type === 'success' ? 'alert-success' : 'alert-error'}`}>
              {statusMsg.text}
            </div>
          )}

          <form onSubmit={handleSaveAvailability}>
            <FormInput
              id="mobileNumber"
              label="Emergency Alert Mobile Number"
              value={mobileNumber}
              onChange={(e) => setMobileNumber(e.target.value)}
              placeholder="+639171234567"
              hint="Include country code (e.g., +639171234567) for urgent after-hours SMS alerts."
            />

            <div className="form-group">
              <label style={{ display: 'flex', alignItems: 'center', gap: '0.6rem', cursor: 'pointer' }}>
                <input
                  type="checkbox"
                  checked={onCall}
                  onChange={(e) => setOnCall(e.target.checked)}
                />
                <span style={{ fontWeight: 600, fontSize: '0.92rem' }}>
                  Mark myself as On-Call for emergency alerts
                </span>
              </label>
            </div>

            <button type="submit" className="btn btn-primary" disabled={saving}>
              {saving ? 'Saving...' : 'Update Availability'}
            </button>
          </form>
        </div>
      )}

      {!loading && data && activeTab === 'rooms' && <TopicChatroom />}

      {!loading && data && activeTab === 'profile' && (
        <div className="two-col">
          <StaffProfileCard onProfileUpdated={() => loadDashboard()} />
          <ChangePasswordCard />
        </div>
      )}
    </AppLayout>
  );
}
