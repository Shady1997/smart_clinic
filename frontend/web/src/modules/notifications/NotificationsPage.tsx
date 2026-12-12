import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Box, Button, Card, CardContent, Checkbox, FormControlLabel, FormGroup, List, ListItemButton, Pagination, Snackbar, Stack, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import type { AppNotification, NotificationCategory } from '@/types/api';
import { notificationsApi } from './notificationsApi';
import { renderNotification } from './render';

const CATEGORIES: NotificationCategory[] = ['APPOINTMENTS', 'FOLLOWUP', 'CHAT', 'CLINICAL', 'BILLING', 'ACCOUNT'];

export function NotificationsPage({ patient = false }: { patient?: boolean }) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { workspaces, select, clinic } = useWorkspace();
  const [page, setPage] = useState(0);
  const q = useQuery({ queryKey: ['notifications', 'page', page], queryFn: () => notificationsApi.list(page) });
  const refresh = () => qc.invalidateQueries({ queryKey: ['notifications'] });
  const readAll = useMutation({ mutationFn: notificationsApi.readAll, onSuccess: refresh });

  const open = async (n: AppNotification) => {
    if (!n.readAt) { await notificationsApi.read(n.id).catch(() => undefined); void refresh(); }
    if (n.clinicId && n.clinicId !== clinic?.id && workspaces.some((w) => w.clinics.some((c) => c.clinic.id === n.clinicId))) {
      select({ organizationId: n.organizationId!, clinicId: n.clinicId });
    }
    if (n.link) navigate(n.link);
  };

  const total = q.data?.total ?? 0;
  return (
    <Box sx={{ maxWidth: 820 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', mb: 3, gap: 2 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('notifications.title')}</Typography>
        <Button onClick={() => readAll.mutate()}>{t('notifications.markAllRead')}</Button>
      </Box>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      <Card sx={{ mb: 3 }}>
        {q.isSuccess && q.data.items.length === 0 && <Typography color="text.secondary" sx={{ p: 3 }}>{t('notifications.empty')}</Typography>}
        <List disablePadding>
          {(q.data?.items ?? []).map((n) => {
            const r = renderNotification(n, t, i18n.language);
            return (
              <ListItemButton key={n.id} divider onClick={() => void open(n)} sx={{ alignItems: 'flex-start', gap: 1.5, bgcolor: n.readAt ? 'transparent' : 'action.hover' }}>
                <Box sx={{ width: 8, height: 8, mt: 1, borderRadius: '50%', flexShrink: 0, bgcolor: n.readAt ? 'transparent' : 'primary.main' }} />
                <Box sx={{ flex: 1, minWidth: 0 }}>
                  <Typography sx={{ fontWeight: n.readAt ? 400 : 600 }}>{r.title}</Typography>
                  <Typography variant="body2" color="text.secondary">{r.body}</Typography>
                </Box>
                <Typography variant="body2" color="text.secondary" sx={{ whiteSpace: 'nowrap' }}>{formatDateTime(n.createdAt, i18n.language)}</Typography>
              </ListItemButton>
            );
          })}
        </List>
        {total > 20 && (
          <Box sx={{ display: 'flex', justifyContent: 'center', p: 1.5 }}>
            <Pagination count={Math.ceil(total / 20)} page={page + 1} onChange={(_, p) => setPage(p - 1)} />
          </Box>
        )}
      </Card>
      <EmailPreferences patient={patient} />
    </Box>
  );
}

function EmailPreferences({ patient }: { patient: boolean }) {
  const { t } = useTranslation();
  const q = useQuery({ queryKey: ['notification-preferences'], queryFn: notificationsApi.preferences });
  const [cats, setCats] = useState<NotificationCategory[]>([]);
  const [saved, setSaved] = useState(false);
  useEffect(() => { if (q.data) setCats(q.data.emailCategories); }, [q.data]);
  const save = useMutation({ mutationFn: () => notificationsApi.savePreferences(cats), onSuccess: () => setSaved(true) });
  const shown = patient ? CATEGORIES.filter((c) => c !== 'CLINICAL') : CATEGORIES;
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 0.5 }}>{t('notifications.emailTitle')}</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
          {patient ? t('notifications.emailIntroPatient') : t('notifications.emailIntroStaff')}
        </Typography>
        <ErrorAlert error={q.error ?? save.error} />
        <Stack spacing={1}>
          <FormGroup>
            {shown.map((c) => (
              <FormControlLabel key={c} label={t(`notifications.category.${c}`)}
                control={<Checkbox checked={cats.includes(c)} onChange={(e) => setCats(e.target.checked ? [...cats, c] : cats.filter((x) => x !== c))} />} />
            ))}
          </FormGroup>
          <Box><Button variant="contained" onClick={() => save.mutate()} disabled={save.isPending || !q.data} loading={save.isPending}>{t('common.save')}</Button></Box>
        </Stack>
      </CardContent>
      <Snackbar open={saved} autoHideDuration={3000} onClose={() => setSaved(false)} message={t('notifications.saved')} />
    </Card>
  );
}
