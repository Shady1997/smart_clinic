import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Badge, Box, Button, Divider, IconButton, List, ListItemButton, Popover, Typography } from '@mui/material';
import NotificationsNoneOutlined from '@mui/icons-material/NotificationsNoneOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import type { AppNotification } from '@/types/api';
import { notificationsApi } from './notificationsApi';
import { renderNotification, timeAgo } from './render';

/** Bell with unread badge. Updated live over WebSocket, with slow polling as a fallback. */
export function NotificationBell({ color = 'inherit', allHref = '/notifications' }: { color?: 'inherit' | 'primary'; allHref?: string }) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { workspaces, select, clinic } = useWorkspace();
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);

  const count = useQuery({ queryKey: ['notifications', 'count'], queryFn: notificationsApi.unreadCount, refetchInterval: 120_000 }); // live updates come over WebSocket; this is only a fallback
  const list = useQuery({ queryKey: ['notifications', 'latest'], queryFn: () => notificationsApi.list(0), enabled: !!anchor });
  const refresh = () => qc.invalidateQueries({ queryKey: ['notifications'] });
  const readAll = useMutation({ mutationFn: notificationsApi.readAll, onSuccess: refresh });

  const open = async (n: AppNotification) => {
    setAnchor(null);
    if (!n.readAt) { await notificationsApi.read(n.id).catch(() => undefined); void refresh(); }
    // Staff notifications belong to a clinic: switch to it before opening the link.
    if (n.clinicId && n.clinicId !== clinic?.id && workspaces.some((w) => w.clinics.some((c) => c.clinic.id === n.clinicId))) {
      select({ organizationId: n.organizationId!, clinicId: n.clinicId });
    }
    if (n.link) navigate(n.link);
  };

  const unread = count.data?.count ?? 0;
  return (
    <>
      <IconButton color={color} aria-label={t('notifications.title')} onClick={(e) => setAnchor(e.currentTarget)}>
        <Badge badgeContent={unread} color="error" max={99}><NotificationsNoneOutlined /></Badge>
      </IconButton>
      <Popover open={!!anchor} anchorEl={anchor} onClose={() => setAnchor(null)}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'right' }} transformOrigin={{ vertical: 'top', horizontal: 'right' }}
        slotProps={{ paper: { sx: { width: 380, maxWidth: 'calc(100vw - 24px)' } } }}>
        <Box sx={{ display: 'flex', alignItems: 'center', px: 2, py: 1.25 }}>
          <Typography sx={{ fontWeight: 600, flex: 1 }}>{t('notifications.title')}</Typography>
          {unread > 0 && <Button size="small" onClick={() => readAll.mutate()}>{t('notifications.markAllRead')}</Button>}
        </Box>
        <Divider />
        {list.isSuccess && list.data.items.length === 0 && (
          <Typography color="text.secondary" sx={{ p: 3 }}>{t('notifications.empty')}</Typography>
        )}
        <List dense disablePadding sx={{ maxHeight: 420, overflow: 'auto' }}>
          {(list.data?.items ?? []).slice(0, 10).map((n) => {
            const r = renderNotification(n, t, i18n.language);
            return (
              <ListItemButton key={n.id} onClick={() => void open(n)} sx={{ alignItems: 'flex-start', gap: 1.25, py: 1.25,
                bgcolor: n.readAt ? 'transparent' : 'action.hover' }}>
                <Box sx={{ width: 8, height: 8, mt: 0.9, borderRadius: '50%', flexShrink: 0, bgcolor: n.readAt ? 'transparent' : 'primary.main' }} />
                <Box sx={{ minWidth: 0 }}>
                  <Typography variant="body2" sx={{ fontWeight: n.readAt ? 400 : 600 }}>{r.title}</Typography>
                  <Typography variant="body2" color="text.secondary">{r.body}</Typography>
                  <Typography variant="caption" color="text.secondary">{timeAgo(n.createdAt, i18n.language)}</Typography>
                </Box>
              </ListItemButton>
            );
          })}
        </List>
        <Divider />
        <Box sx={{ p: 1, textAlign: 'center' }}>
          <Button size="small" onClick={() => { setAnchor(null); navigate(allHref); }}>{t('notifications.seeAll')}</Button>
        </Box>
      </Popover>
    </>
  );
}
