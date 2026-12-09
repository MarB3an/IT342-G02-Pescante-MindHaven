const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const CAMPUS_DOMAIN_SUFFIXES = ['cit.edu', 'edu', 'edu.ph'];

export function isValidEmail(email) {
  return EMAIL_REGEX.test((email || '').trim());
}

export function isCampusEmail(email) {
  if (!isValidEmail(email)) return false;
  const domain = email.trim().toLowerCase().split('@')[1] || '';
  return CAMPUS_DOMAIN_SUFFIXES.some(
    (suffix) => domain === suffix || domain.endsWith(`.${suffix}`)
  );
}

export function getPasswordChecks(password) {
  const value = password || '';
  return {
    length: value.length >= 8 && value.length <= 72,
    upper: /[A-Z]/.test(value),
    lower: /[a-z]/.test(value),
    digit: /\d/.test(value),
  };
}

export function isStrongPassword(password) {
  const c = getPasswordChecks(password);
  return c.length && c.upper && c.lower && c.digit;
}

export function getDashboardPathForRole(role) {
  switch (role) {
    case 'ROLE_STUDENT':
      return '/student/dashboard';
    case 'ROLE_COUNSELOR':
      return '/counselor/dashboard';
    case 'ROLE_ADMIN':
      return '/admin/dashboard';
    default:
      return '/login';
  }
}

export function formatRoleLabel(role) {
  switch (role) {
    case 'ROLE_STUDENT':
      return 'Student';
    case 'ROLE_COUNSELOR':
      return 'Counselor';
    case 'ROLE_ADMIN':
      return 'Admin';
    case 'SYSTEM':
      return 'System';
    default:
      return role ? role.replace(/^ROLE_/i, '').replace(/_/g, ' ') : 'Guest';
  }
}

export function formatSeverityLabel(severity) {
  switch (severity) {
    case 'ACUTE_RED':
      return 'Urgent';
    case 'MODERATE_AMBER':
      return 'Elevated';
    case 'LOW_GREEN':
      return 'Normal';
    default:
      return severity || 'Normal';
  }
}

export function formatIncidentStatus(status) {
  switch (status) {
    case 'OPEN':
      return 'Open';
    case 'ACKNOWLEDGED':
      return 'Acknowledged';
    case 'IN_PROGRESS':
      return 'In Progress';
    case 'RESOLVED':
      return 'Resolved';
    default:
      return status || 'Open';
  }
}

export function formatTriageSource(source) {
  switch (source) {
    case 'GEMINI_AI':
    case 'GEMINI_AI+CLINICAL_GUARDRAIL':
      return 'AI Safety Screening';
    case 'CLINICAL_RULES':
    case 'CLINICAL_RULES_FALLBACK':
      return 'Automated Safety Check';
    case 'PEER_REPORT':
      return 'Peer Concern Report';
    default:
      return 'Safety Screening';
  }
}

export function formatAlertDeliveryStatus(status) {
  switch (status) {
    case 'TWILIO_SENT':
      return 'SMS Sent';
    case 'DISPATCHED_LOCAL_LOG':
      return 'Alert Logged';
    case 'TWILIO_FAILED_FALLBACK':
      return 'Delivery Delayed (Logged)';
    case 'NO_ON_CALL_RECIPIENT':
      return 'No Counselor On-Call';
    default:
      return status || 'Logged';
  }
}

export function formatAuditAction(action) {
  const labels = {
    STUDENT_REGISTERED: 'Student Joined',
    LOGIN_SUCCESS: 'Signed In',
    LOGIN_FAILED: 'Failed Sign-In',
    LOGOUT: 'Signed Out',
    PROFILE_UPDATED: 'Profile Updated',
    PSEUDONYM_REGENERATED: 'Display Name Refreshed',
    PASSWORD_CHANGED: 'Password Changed',
    PASSWORD_RESET_REQUESTED: 'Password Reset Requested',
    PASSWORD_RESET_COMPLETED: 'Password Reset Completed',
    STAFF_CREATED: 'Staff Account Added',
    STAFF_UPDATED: 'Staff Account Updated',
    ADMIN_BOOTSTRAPPED: 'Initial Admin Created',
    ON_CALL_UPDATED: 'On-Call Status Updated',
    TOPIC_ROOM_CREATED: 'Support Room Created',
    TOPIC_ROOM_UPDATED: 'Support Room Updated',
    CRISIS_INCIDENT_CREATED: 'Support Alert Created',
    CRISIS_SMS_ESCALATED: 'On-Call Alert Dispatched',
    CRISIS_SMS_NO_RECIPIENT: 'No On-Call Counselor Available',
    CRISIS_SMS_PROVIDER_ERROR: 'Alert Delivery Fallback',
    INCIDENT_ACKNOWLEDGED: 'Case Acknowledged',
    INCIDENT_STATUS_UPDATED: 'Case Status Updated',
    COUNSELOR_INTERVENTION_SENT: 'Counselor Check-In Sent',
    PEER_MESSAGE_FLAGGED: 'Peer Concern Flagged',
    MESSAGE_MODERATED: 'Message Removed',
  };
  if (labels[action]) return labels[action];
  return (action || '')
    .toLowerCase()
    .split('_')
    .map((w) => (w ? w[0].toUpperCase() + w.slice(1) : ''))
    .join(' ');
}

export const AVATAR_META = {
  sparrow: { label: 'Sparrow', icon: '🕊️' },
  willow: { label: 'Willow', icon: '🌿' },
  harbor: { label: 'Harbor', icon: '⚓' },
  lotus: { label: 'Lotus', icon: '🪷' },
  breeze: { label: 'Breeze', icon: '🍃' },
  lantern: { label: 'Lantern', icon: '🏮' },
  meadow: { label: 'Meadow', icon: '🌾' },
  aurora: { label: 'Aurora', icon: '✨' },
};
