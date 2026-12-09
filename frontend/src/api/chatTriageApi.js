import axiosClient, { getAccessToken } from './axiosClient';

export const chatTriageApi = {
  // Topic Chatrooms
  listRooms() {
    return axiosClient.get('/rooms').then((res) => res.data);
  },

  getRoomMessages(roomId, params = {}) {
    return axiosClient.get(`/rooms/${roomId}/messages`, { params }).then((res) => res.data);
  },

  postMessage(roomId, content) {
    return axiosClient.post(`/rooms/${roomId}/messages`, { content }).then((res) => res.data);
  },

  toggleSupport(roomId, messageId) {
    return axiosClient.post(`/rooms/${roomId}/messages/${messageId}/support`, {}).then((res) => res.data);
  },

  reportMessage(roomId, messageId, reason) {
    return axiosClient
      .post(`/rooms/${roomId}/messages/${messageId}/report`, { reason })
      .then((res) => res.data);
  },

  // Counselor Triage Queue & Case Management
  listCounselorIncidents(params = {}) {
    return axiosClient.get('/counselor/incidents', { params }).then((res) => res.data);
  },

  getIncidentDetail(incidentId) {
    return axiosClient.get(`/counselor/incidents/${incidentId}`).then((res) => res.data);
  },

  acknowledgeIncident(incidentId) {
    return axiosClient.patch(`/counselor/incidents/${incidentId}/acknowledge`, {}).then((res) => res.data);
  },

  updateIncidentStatus(incidentId, payload) {
    return axiosClient.patch(`/counselor/incidents/${incidentId}/status`, payload).then((res) => res.data);
  },

  sendCounselorIntervention(incidentId, content) {
    return axiosClient
      .post(`/counselor/incidents/${incidentId}/intervene`, { content })
      .then((res) => res.data);
  },

  moderateMessage(messageId, reason) {
    return axiosClient
      .delete(`/counselor/messages/${messageId}`, { params: { reason } })
      .then((res) => res.data);
  },

  // Student Private Check-Ins & Mood Check-Ins
  listStudentCheckIns() {
    return axiosClient.get('/student/check-ins').then((res) => res.data);
  },

  replyStudentCheckIn(incidentId, content) {
    return axiosClient
      .post(`/student/check-ins/${incidentId}/messages`, { content })
      .then((res) => res.data);
  },

  listMoodCheckIns(params = {}) {
    return axiosClient.get('/student/mood-checkins', { params }).then((res) => res.data);
  },

  createMoodCheckIn(payload) {
    return axiosClient.post('/student/mood-checkins', payload).then((res) => res.data);
  },
};

export function connectRealtimeSocket({ channel = 'room', roomId, onEvent, onStatusChange }) {
  const token = getAccessToken();
  if (!token) {
    return () => {};
  }

  const protocol = window.location.protocol === 'https:' ? 'wss' : 'ws';
  const params = new URLSearchParams({ token, channel });
  if (roomId) {
    params.set('roomId', roomId);
  }
  const url = `${protocol}://${window.location.host}/api/v1/ws?${params.toString()}`;

  let socket = null;
  let closedByCaller = false;

  // Defer opening by a tick so React 18 StrictMode double-mount cleanup cancels cleanly without console noise
  const timerId = window.setTimeout(() => {
    if (closedByCaller) return;
    try {
      socket = new WebSocket(url);
    } catch {
      if (onStatusChange) onStatusChange('disconnected');
      return;
    }

    socket.onopen = () => {
      if (!closedByCaller && onStatusChange) onStatusChange('connected');
    };

    socket.onmessage = (event) => {
      if (closedByCaller) return;
      try {
        const parsed = JSON.parse(event.data);
        if (onEvent) onEvent(parsed);
      } catch {
        // Ignore non-JSON frames
      }
    };

    socket.onclose = () => {
      if (!closedByCaller && onStatusChange) onStatusChange('disconnected');
    };

    socket.onerror = () => {
      if (!closedByCaller && onStatusChange) onStatusChange('disconnected');
    };
  }, 0);

  return () => {
    closedByCaller = true;
    window.clearTimeout(timerId);
    if (socket && (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING)) {
      socket.close();
    }
  };
}
