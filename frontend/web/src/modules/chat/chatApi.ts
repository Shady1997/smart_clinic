import { api, http } from '@/services/api';
import type { ChatBlockLike, ChatMessage, ChatOffer, ChatRequestResult, ChatSession, ChatSessionView, ChatSettings } from './types';

/** Doctor endpoints use the clinic workspace headers; patient endpoints use the patient's own account. */
export const chatApi = {
  // doctor
  settings: (clinicId: string, doctorId: string) => api<ChatSettings>({ url: `/clinics/${clinicId}/doctors/${doctorId}/chat-settings` }),
  saveSettings: (clinicId: string, doctorId: string, s: ChatSettings) =>
    api<ChatSettings>({ method: 'PUT', url: `/clinics/${clinicId}/doctors/${doctorId}/chat-settings`, data: s }),
  doctorSessions: () => api<ChatSession[]>({ url: '/chat/sessions' }),
  doctorSession: (id: string) => api<ChatSessionView>({ url: `/chat/sessions/${id}` }),
  doctorSend: (id: string, text: string) => api<ChatMessage>({ method: 'POST', url: `/chat/sessions/${id}/messages`, data: { text } }),
  doctorAttach: (id: string, file: File, text?: string) => upload(`/chat/sessions/${id}/attachments`, file, text),
  doctorRead: (id: string) => api<void>({ method: 'POST', url: `/chat/sessions/${id}/read` }),
  close: (id: string, summary?: string) => api<ChatSession>({ method: 'POST', url: `/chat/sessions/${id}/close`, data: { summary } }),
  mute: (id: string, muted: boolean) => api<ChatSession>({ method: 'POST', url: `/chat/sessions/${id}/${muted ? 'mute' : 'unmute'}` }),
  block: (patientId: string, reason?: string) => api<ChatBlockLike>({ method: 'POST', url: `/chat/patients/${patientId}/block`, data: { reason } }),
  unblock: (patientId: string) => api<void>({ method: 'DELETE', url: `/chat/patients/${patientId}/block` }),
  blocks: () => api<ChatBlockLike[]>({ url: '/chat/blocks' }),

  // patient
  offers: (clinicId: string) => api<ChatOffer[]>({ url: `/me/clinics/${clinicId}/chat-offers` }),
  request: (clinicId: string, doctorId: string, message: string, idempotencyKey: string) =>
    api<ChatRequestResult>({ method: 'POST', url: '/me/chat/requests', data: { clinicId, doctorId, message }, headers: { 'Idempotency-Key': idempotencyKey } }),
  mySessions: () => api<ChatSession[]>({ url: '/me/chat/sessions' }),
  mySession: (id: string) => api<ChatSessionView>({ url: `/me/chat/sessions/${id}` }),
  mySend: (id: string, text: string) => api<ChatMessage>({ method: 'POST', url: `/me/chat/sessions/${id}/messages`, data: { text } }),
  myAttach: (id: string, file: File, text?: string) => upload(`/me/chat/sessions/${id}/attachments`, file, text),
  myRead: (id: string) => api<void>({ method: 'POST', url: `/me/chat/sessions/${id}/read` }),
  myClose: (id: string) => api<ChatSession>({ method: 'POST', url: `/me/chat/sessions/${id}/close` }),

  attachmentUrl: async (id: string) => {
    const r = await http.get<Blob>(`/chat-attachments/${id}/content`, { responseType: 'blob', timeout: 0 });
    return URL.createObjectURL(r.data);
  },
};

function upload(url: string, file: File, text?: string) {
  const form = new FormData();
  form.append('file', file);
  if (text) form.append('text', text);
  return api<ChatMessage>({ method: 'POST', url, data: form, timeout: 0 });
}
