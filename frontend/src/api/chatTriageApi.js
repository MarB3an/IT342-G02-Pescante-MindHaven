import axiosClient, { getAccessToken } from './axiosClient';

export const chatTriageApi = {
  // Topic Chatrooms
  listRooms() {
    return axiosClient.get('/rooms').then((res) => res.data);
  },

  getRoomMessages(roomId) {
    return axiosClient.get(`/rooms/${roomId}/messages`).then((res) => res.data);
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

  listMoodCheckIns() {
    return axiosClient.get('/student/mood-checkins').then((res) => res.data);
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

  let socket;
  try {
    socket = new WebSocket(url);
  } catch {
    if (onStatusChange) onStatusChange('disconnected');
    return () => {};
  }

  socket.onopen = () => {
    if (onStatusChange) onStatusChange('connected');
  };

  socket.onmessage = (event) => {
    try {
      const parsed = JSON.parse(event.data);
      if (onEvent) onEvent(parsed);
    } catch {
      // Ignore non-JSON frames
    }
  };

  socket.onclose = () => {
    if (onStatusChange) onStatusChange('disconnected');
  };

  socket.onerror = () => {
    if (onStatusChange) onStatusChange('disconnected');
  };

  return () => {
    if (socket && (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING)) {
      socket.close();
    }
  };
}
