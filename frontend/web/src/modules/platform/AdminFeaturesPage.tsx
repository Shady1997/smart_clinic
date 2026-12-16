import { useState } from 'react';
import { Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, Slider, Stack, Switch, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography } from '@mui/material';
import Add from '@mui/icons-material/Add';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { platformApi, type FeatureFlag } from './platformApi';

/** Platform team: switch features on for everyone, a share of organizations, or named organizations. */
export function AdminFeaturesPage() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin-flags'], queryFn: platformApi.flags });
  const [edit, setEdit] = useState<FeatureFlag | null>(null);
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 2 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('flags.title')}</Typography>
        <Button startIcon={<Add />} onClick={() => setEdit({ key: '', enabled: false, rolloutPercent: 100, enabledOrganizations: [], disabledOrganizations: [] })}>{t('flags.add')}</Button>
      </Stack>
      <ErrorAlert error={q.error} />
      <Card><CardContent>
        <Table size="small">
          <TableHead><TableRow><TableCell>{t('flags.key')}</TableCell><TableCell>{t('flags.state')}</TableCell><TableCell>{t('flags.overrides')}</TableCell><TableCell /></TableRow></TableHead>
          <TableBody>
            {(q.data ?? []).map((f) => (
              <TableRow key={f.key}>
                <TableCell><b><bdi dir="ltr">{f.key}</bdi></b><br /><Typography variant="caption" color="text.secondary">{f.description}</Typography></TableCell>
                <TableCell>{f.enabled ? (f.rolloutPercent >= 100 ? t('flags.everyone') : t('flags.share', { n: f.rolloutPercent })) : t('flags.off')}</TableCell>
                <TableCell>{t('flags.overrideCounts', { on: f.enabledOrganizations.length, off: f.disabledOrganizations.length })}</TableCell>
                <TableCell align="right"><Button size="small" onClick={() => setEdit(f)}>{t('common.edit')}</Button></TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </CardContent></Card>
      {edit && <FlagDialog flag={edit} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); void qc.invalidateQueries({ queryKey: ['admin-flags'] }); }} />}
    </>
  );
}

function FlagDialog({ flag, onClose, onSaved }: { flag: FeatureFlag; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const [f, setF] = useState({ ...flag, on: flag.enabledOrganizations.join('\n'), off: flag.disabledOrganizations.join('\n') });
  const ids = (s: string) => s.split(/[\s,]+/).filter(Boolean);
  const save = useMutation({
    mutationFn: () => platformApi.saveFlag({ key: f.key, description: f.description, enabled: f.enabled, rolloutPercent: f.rolloutPercent, enabledOrganizations: ids(f.on), disabledOrganizations: ids(f.off) }),
    onSuccess: onSaved,
  });
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{flag.key || t('flags.add')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          {!flag.key && <TextField label={t('flags.key')} value={f.key} onChange={(e) => setF({ ...f, key: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr' } }} />}
          <TextField label={t('flags.description')} value={f.description ?? ''} onChange={(e) => setF({ ...f, description: e.target.value })} />
          <FormControlLabel control={<Switch checked={f.enabled} onChange={(e) => setF({ ...f, enabled: e.target.checked })} />} label={t('flags.enabled')} />
          <Typography variant="body2">{t('flags.share', { n: f.rolloutPercent })}</Typography>
          <Slider value={f.rolloutPercent} min={0} max={100} step={5} disabled={!f.enabled} onChange={(_, v) => setF({ ...f, rolloutPercent: v as number })} aria-label={t('flags.state')} />
          <TextField label={t('flags.onFor')} value={f.on} onChange={(e) => setF({ ...f, on: e.target.value })} multiline minRows={2} helperText={t('flags.idsHelp')} />
          <TextField label={t('flags.offFor')} value={f.off} onChange={(e) => setF({ ...f, off: e.target.value })} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!f.key} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
