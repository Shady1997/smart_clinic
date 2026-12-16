import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Box, Button, Card, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, List, ListItem, ListItemIcon,
  ListItemText, MenuItem, Stack, Tab, Tabs, TextField, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { PatientPicker } from '@/components/PatientPicker';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { api } from '@/services/api';
import type { MemberView, PatientSummary } from '@/types/api';
import { tasksApi, type StaffTask } from './tasksApi';

/** Staff to-do list: tasks for me (or anyone), all open tasks, and done ones. Automations add tasks here too. */
export function TasksPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const [scope, setScope] = useState<'mine' | 'all' | 'done'>('mine');
  const [adding, setAdding] = useState(false);
  const q = useQuery({ queryKey: ['tasks', clinic?.id, scope], queryFn: () => tasksApi.list(scope), enabled: !!clinic });
  const done = useMutation({ mutationFn: (x: { id: string; done: boolean }) => tasksApi.done(x.id, x.done), onSuccess: () => void qc.invalidateQueries({ queryKey: ['tasks'] }) });
  const now = Date.now();
  return (
    <Box sx={{ maxWidth: 960 }}>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 2 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('tasks.title')}</Typography>
        <Button variant="contained" startIcon={<Add />} onClick={() => setAdding(true)}>{t('tasks.add')}</Button>
      </Stack>
      <Tabs value={scope} onChange={(_, v) => setScope(v)} sx={{ mb: 2 }}>
        <Tab value="mine" label={t('tasks.mine')} /><Tab value="all" label={t('tasks.all')} /><Tab value="done" label={t('tasks.done')} />
      </Tabs>
      <ErrorAlert error={q.error ?? done.error} />
      <Card>
        <List disablePadding>
          {q.isSuccess && q.data.length === 0 && <ListItem><ListItemText primary={t('tasks.empty')} /></ListItem>}
          {q.data?.map((x: StaffTask) => {
            const overdue = x.status === 'OPEN' && x.dueAt && new Date(x.dueAt).getTime() < now;
            return (
              <ListItem key={x.id} divider alignItems="flex-start">
                <ListItemIcon sx={{ minWidth: 40 }}>
                  <Checkbox edge="start" checked={x.status === 'DONE'} disabled={x.status === 'CANCELLED'} onChange={(e) => done.mutate({ id: x.id, done: e.target.checked })}
                    slotProps={{ input: { 'aria-label': t('tasks.markDone') } }} />
                </ListItemIcon>
                <ListItemText
                  primary={<Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                    <Typography sx={{ fontWeight: 600, textDecoration: x.status !== 'OPEN' ? 'line-through' : undefined }}>{x.title}</Typography>
                    {x.priority === 'HIGH' && <Chip size="small" color="error" label={t('tasks.high')} />}
                    {x.source !== 'MANUAL' && <Chip size="small" variant="outlined" label={t(`tasks.source.${x.source}`)} />}
                  </Stack>}
                  secondary={<>
                    {x.details && <Typography variant="body2" component="span" sx={{ display: 'block' }} dir="auto">{x.details}</Typography>}
                    <Typography variant="body2" component="span" color={overdue ? 'error' : 'text.secondary'}>
                      {x.patientId ? <RouterLink to={`/patients/${x.patientId}`}>{x.patientName}</RouterLink> : x.patientName}
                      {x.contactPhone && <> · <bdi dir="ltr"><a href={`tel:${x.contactPhone}`}>{x.contactPhone}</a></bdi></>}
                      {x.assigneeName && <> · {x.assigneeName}</>}
                      {x.dueAt && <> · {t('tasks.due')} {formatDateTime(x.dueAt, i18n.language)}</>}
                    </Typography>
                  </>} />
              </ListItem>
            );
          })}
        </List>
      </Card>
      {adding && <TaskDialog onClose={() => setAdding(false)} />}
    </Box>
  );
}

export function TaskDialog({ onClose, patient }: { onClose: () => void; patient?: PatientSummary }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const members = useQuery({ queryKey: ['members', clinic?.id], queryFn: () => api<MemberView[]>({ url: `/clinics/${clinic!.id}/members` }), enabled: !!clinic });
  const [f, setF] = useState({ title: '', details: '', assigneeId: '', dueAt: '', high: false });
  const [p, setP] = useState<PatientSummary | null>(patient ?? null);
  const save = useMutation({
    mutationFn: () => tasksApi.create({ title: f.title, details: f.details || undefined, patientId: p?.id, assigneeId: f.assigneeId || undefined,
      dueAt: f.dueAt ? new Date(f.dueAt).toISOString() : undefined, priority: f.high ? 'HIGH' : 'NORMAL' }),
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['tasks'] }); onClose(); },
  });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{t('tasks.add')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField label={t('tasks.what')} value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} autoFocus />
          <TextField label={t('tasks.details')} value={f.details} onChange={(e) => setF({ ...f, details: e.target.value })} multiline minRows={2} />
          <PatientPicker value={p} onChange={setP} label={t('tasks.patientOptional')} />
          <TextField select label={t('tasks.assignee')} value={f.assigneeId} onChange={(e) => setF({ ...f, assigneeId: e.target.value })}>
            <MenuItem value="">{t('tasks.anyone')}</MenuItem>
            {(members.data ?? []).filter((m) => m.status === 'ACTIVE').map((m) => <MenuItem key={m.userId} value={m.userId}>{m.displayName ?? m.email}</MenuItem>)}
          </TextField>
          <TextField type="datetime-local" label={t('tasks.dueLabel')} value={f.dueAt} onChange={(e) => setF({ ...f, dueAt: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
          <FormControlLabel control={<Checkbox checked={f.high} onChange={(e) => setF({ ...f, high: e.target.checked })} />} label={t('tasks.high')} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!f.title.trim()} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
