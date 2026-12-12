import { useState } from 'react';
import {
  Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, Menu,
  MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import MoreVert from '@mui/icons-material/MoreVert';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { Can } from '@/permissions/Can';
import type { HistoryCategory, HistoryEntry } from '@/types/api';
import { clinicalApi, type HistoryInput } from './clinicalApi';
import { useRememberedToggle } from '@/services/useRememberedToggle';

const CATEGORIES: HistoryCategory[] = ['ALLERGY', 'CHRONIC_CONDITION', 'CURRENT_MEDICATION', 'PAST_SURGERY', 'FAMILY_HISTORY', 'SOCIAL_HISTORY', 'IMMUNIZATION'];
const SEVERITIES = ['MILD', 'MODERATE', 'SEVERE', 'LIFE_THREATENING'] as const;

export function HistoryPanel({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const key = ['history', clinicId, patientId];
  const q = useQuery({ queryKey: key, queryFn: () => clinicalApi.history(patientId), enabled: !!clinicId });
  const [editing, setEditing] = useState<{ entry?: HistoryEntry; category: HistoryCategory } | null>(null);
  const [menu, setMenu] = useState<{ el: HTMLElement; entry: HistoryEntry } | null>(null);
  const [showErrors, setShowErrors] = useRememberedToggle('history.showErrors');

  const status = useMutation({
    mutationFn: (v: { id: string; status: HistoryEntry['status'] }) => clinicalApi.historyStatus(patientId, v.id, v.status),
    onSuccess: () => qc.invalidateQueries({ queryKey: key }),
  });

  const entries = (q.data ?? []).filter((e) => showErrors || e.status !== 'ENTERED_IN_ERROR');
  const hasErrors = (q.data ?? []).some((e) => e.status === 'ENTERED_IN_ERROR');

  return (
    <Stack spacing={2}>
      <ErrorAlert error={q.error ?? status.error} onRetry={() => q.refetch()} />
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
        {CATEGORIES.map((cat) => {
          const items = entries.filter((e) => e.category === cat);
          return (
            <Card key={cat}>
              <CardContent>
                <Box sx={{ display: 'flex', alignItems: 'center', mb: 1 }}>
                  <Typography variant="h4" component="h3" sx={{ flex: 1 }}>{t(`clinical.historyCategory.${cat}`)}</Typography>
                  <Can perform="MEDICAL_HISTORY_CREATE">
                    <Button size="small" onClick={() => setEditing({ category: cat })}>{t('clinical.add')}</Button>
                  </Can>
                </Box>
                {q.isSuccess && items.length === 0 && (
                  <Typography variant="body2" color="text.secondary">{t('clinical.noneRecorded')}</Typography>
                )}
                <Stack divider={<Box sx={{ borderTop: 1, borderColor: 'divider' }} />}>
                  {items.map((e) => (
                    <Box key={e.id} sx={{ display: 'flex', gap: 1, py: 1, alignItems: 'flex-start', opacity: e.status === 'ACTIVE' ? 1 : 0.65 }}>
                      <Box sx={{ flex: 1, minWidth: 0 }}>
                        <Typography sx={{ fontWeight: 500, textDecoration: e.status === 'ENTERED_IN_ERROR' ? 'line-through' : 'none' }}>
                          {e.title}
                        </Typography>
                        <Typography variant="body2" color="text.secondary">
                          {[e.reaction, e.details, e.onsetDate && t('clinical.since', { date: formatDate(e.onsetDate, i18n.language) })]
                            .filter(Boolean).join(' · ')}
                        </Typography>
                      </Box>
                      {e.severity && <Chip size="small" variant="outlined"
                        color={e.severity === 'SEVERE' || e.severity === 'LIFE_THREATENING' ? 'error' : 'warning'}
                        label={t(`clinical.severity.${e.severity}`)} />}
                      {e.status !== 'ACTIVE' && <Chip size="small" label={t(`clinical.entryStatus.${e.status}`)} />}
                      {e.status !== 'ENTERED_IN_ERROR' && (
                        <Can perform="MEDICAL_HISTORY_UPDATE">
                          <IconButton size="small" aria-label={t('clinical.actions')} onClick={(ev) => setMenu({ el: ev.currentTarget, entry: e })}>
                            <MoreVert fontSize="small" />
                          </IconButton>
                        </Can>
                      )}
                    </Box>
                  ))}
                </Stack>
              </CardContent>
            </Card>
          );
        })}
      </Box>
      {hasErrors && (
        <Box><Button size="small" onClick={() => setShowErrors(!showErrors)}>
          {showErrors ? t('clinical.hideErrors') : t('clinical.showErrors')}
        </Button></Box>
      )}

      <Menu anchorEl={menu?.el} open={!!menu} onClose={() => setMenu(null)}>
        <MenuItem onClick={() => { setEditing({ entry: menu!.entry, category: menu!.entry.category }); setMenu(null); }}>{t('clinical.edit')}</MenuItem>
        {menu?.entry.status === 'ACTIVE' && (
          <MenuItem onClick={() => { status.mutate({ id: menu.entry.id, status: 'RESOLVED' }); setMenu(null); }}>{t('clinical.markResolved')}</MenuItem>
        )}
        {menu?.entry.status === 'RESOLVED' && (
          <MenuItem onClick={() => { status.mutate({ id: menu.entry.id, status: 'ACTIVE' }); setMenu(null); }}>{t('clinical.markActive')}</MenuItem>
        )}
        <MenuItem sx={{ color: 'error.main' }} onClick={() => { status.mutate({ id: menu!.entry.id, status: 'ENTERED_IN_ERROR' }); setMenu(null); }}>
          {t('clinical.markError')}
        </MenuItem>
      </Menu>

      {editing && (
        <HistoryDialog patientId={patientId} category={editing.category} entry={editing.entry}
          onClose={() => setEditing(null)} onSaved={() => { setEditing(null); void qc.invalidateQueries({ queryKey: key }); }} />
      )}
    </Stack>
  );
}

function HistoryDialog({ patientId, category, entry, onClose, onSaved }: {
  patientId: string; category: HistoryCategory; entry?: HistoryEntry; onClose: () => void; onSaved: () => void;
}) {
  const { t } = useTranslation();
  const [form, setForm] = useState<HistoryInput>({
    category, title: entry?.title ?? '', details: entry?.details ?? '', severity: entry?.severity,
    reaction: entry?.reaction ?? '', onsetDate: entry?.onsetDate ?? '', version: entry?.version,
  });
  const save = useMutation({
    mutationFn: () => (entry ? clinicalApi.updateHistory(patientId, entry.id, form) : clinicalApi.addHistory(patientId, form)),
    onSuccess: onSaved,
  });
  const allergy = category === 'ALLERGY';
  const set = (k: keyof HistoryInput) => (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [k]: e.target.value });

  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t(`clinical.historyCategory.${category}`)}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField label={t(`clinical.titleLabel.${category}`)} value={form.title} onChange={set('title')} autoFocus required />
          {allergy && (
            <>
              <TextField label={t('clinical.reaction')} value={form.reaction} onChange={set('reaction')} />
              <TextField select label={t('clinical.severityLabel')} value={form.severity ?? ''} onChange={set('severity')}>
                <MenuItem value="">—</MenuItem>
                {SEVERITIES.map((s) => <MenuItem key={s} value={s}>{t(`clinical.severity.${s}`)}</MenuItem>)}
              </TextField>
            </>
          )}
          <TextField label={t('clinical.details')} value={form.details} onChange={set('details')} multiline minRows={2} />
          <TextField slotProps={{ inputLabel: { shrink: true } }} label={t('clinical.onset')} type="date" value={form.onsetDate} onChange={set('onsetDate')} />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => save.mutate()} disabled={!form.title.trim() || save.isPending} loading={save.isPending}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
