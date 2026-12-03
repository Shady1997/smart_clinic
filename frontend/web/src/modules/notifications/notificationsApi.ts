import { api } from '@/services/api';
import type { AppNotification, NotificationCategory, NotificationPreference, PageResult } from '@/types/api';

export const notificationsApi = {
  list: (page = 0, unreadOnly = false) => api<PageResult<AppNotification>>({ url: '/notifications', params: { page, size: 20, unreadOnly } }),
  unreadCount: () => api<{ count: number }>({ url: '/notifications/unread-count' }),
  read: (id: string) => api<AppNotification>({ method: 'POST', url: `/notifications/${id}/read` }),
  readAll: () => api<{ updated: number }>({ method: 'POST', url: '/notifications/read-all' }),
  preferences: () => api<NotificationPreference>({ url: '/notifications/preferences' }),
  savePreferences: (emailCategories: NotificationCategory[]) =>
    api<NotificationPreference>({ method: 'PUT', url: '/notifications/preferences', data: { emailCategories } }),
};
