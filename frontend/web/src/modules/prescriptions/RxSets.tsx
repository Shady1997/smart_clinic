import { useState } from 'react';
import { Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Menu, MenuItem, Stack, TextField, Tooltip, Typography } from '@mui/material';
import BookmarkAddOutlined from '@mui/icons-material/BookmarkAddOutlined';
import PlaylistAddOutlined from '@mui/icons-material/PlaylistAddOutlined';
import MoreHoriz from '@mui/icons-material/MoreHoriz';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { api } from '@/services/api';
import type { RxSet, RxSetItem } from '@/types/api';

export const rxSetsApi = {
  list: () => api<RxSet[]>({ url: '/prescription-sets' }),
  create: (name: string, items: RxSetItem[]) => api<RxSet>({ method: 'POST', url: '/prescription-sets', data: { name, items } }),
  remove: (id: string) => api<void>({ method: 'DELETE', url: `/prescription-sets/${id}` }),
  used: (id: string) => api<void>({ method: 'POST', url: `/prescription-sets/${id}/used` }),
};

/**
 * Saved medicine sets for one-click prescribing. Applying a set only adds the medicines to the draft; the doctor
 * still reviews each line, the safety check runs on save, and nothing is prescribed until finalized.
 */
export function RxSetsBar({ current, onApply }: { current: RxSetItem[]; onApply: (items: RxSetItem[]) => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['rx-sets'], queryFn: rxSetsApi.list });
  const [saving, setSaving] = useState(false);
  const [name, setName] = useState('');
  const [menu, setMenu] = useState<{ el: HTMLElement; s: RxSet } | null>(null);
  const create = useMutation({ mutationFn: () => rxSetsApi.create(name.trim(), current),
    onSuccess: () => { setSaving(false); setName(''); void qc.invalidateQueries({ queryKey: ['rx-sets'] }); } });
  const remove = useMutation({ mutationFn: (id: string) => rxSetsApi.remove(id), onSuccess: () => void qc.invalidateQueries({ queryKey: ['rx-sets'] }) });
  const sets = q.data ?? [];
  return (
    <Box sx={{ border: 1, borderColor: 'divider', borderStyle: 'dashed', borderRadius: 2, p: 1.25 }}>
      <Stack direction="row" sx={{ alignItems: 'center', gap: 1, flexWrap: 'wrap' }}>
        <PlaylistAddOutlined color="action" />
        <Typography variant="body2" sx={{ fontWeight: 600 }}>{t('rxSets.title')}</Typography>
        {q.isSuccess && sets.length === 0 && <Typography variant="body2" color="text.secondary">{t('rxSets.none')}</Typography>}
        {sets.map((s) => (
          <Tooltip key={s.id} title={s.items.map((i) => i.label).join(' + ')}>
            <Chip label={`${s.name} (${s.items.length})`} color="primary" variant="outlined" clickable
              onClick={() => { onApply(s.items); void rxSetsApi.used(s.id).catch(() => undefined); }}
              onDelete={(e) => setMenu({ el: (e.currentTarget as HTMLElement).parentElement ?? (e.currentTarget as HTMLElement), s })}
              deleteIcon={<MoreHoriz />} />
          </Tooltip>
        ))}
        <Box sx={{ flex: 1 }} />
        <Button size="small" startIcon={<BookmarkAddOutlined />} disabled={current.length === 0} onClick={() => setSaving(true)}>{t('rxSets.saveAs')}</Button>
      </Stack>
      <ErrorAlert error={q.error ?? remove.error} />
      <Menu anchorEl={menu?.el} open={!!menu} onClose={() => setMenu(null)}>
        {menu && <MenuItem disabled sx={{ display: 'block', opacity: '1 !important' }}>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{menu.s.name}</Typography>
          {menu.s.items.map((i, k) => <Typography key={k} variant="caption" color="text.secondary" component="div"><bdi>{[i.label, i.dose, i.frequency, i.duration].filter(Boolean).join(' · ')}</bdi></Typography>)}
        </MenuItem>}
        {menu && <MenuItem onClick={() => { onApply(menu.s.items); setMenu(null); }}>{t('rxSets.apply')}</MenuItem>}
        {menu && <MenuItem sx={{ color: 'error.main' }} onClick={() => { remove.mutate(menu.s.id); setMenu(null); }}>{t('rxSets.delete')}</MenuItem>}
      </Menu>
      <Dialog open={saving} onClose={() => setSaving(false)} maxWidth="xs" fullWidth>
        <DialogTitle>{t('rxSets.saveTitle')}</DialogTitle>
        <DialogContent>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>{t('rxSets.saveHint', { count: current.length })}</Typography>
          <TextField autoFocus label={t('rxSets.name')} placeholder={t('rxSets.namePh')} value={name} onChange={(e) => setName(e.target.value)} slotProps={{ htmlInput: { maxLength: 80 } }} />
          <ErrorAlert error={create.error} />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setSaving(false)}>{t('common.cancel')}</Button>
          <Button variant="contained" disabled={!name.trim()} loading={create.isPending} onClick={() => create.mutate()}>{t('common.save')}</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
