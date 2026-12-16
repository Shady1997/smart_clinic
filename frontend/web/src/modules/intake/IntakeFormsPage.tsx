import { useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, IconButton, MenuItem,
  Stack, Switch, TextField, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import ArrowDownward from '@mui/icons-material/ArrowDownward';
import ArrowUpward from '@mui/icons-material/ArrowUpward';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { FIELD_TYPES, intakeApi, type IntakeField, type IntakeTemplate } from './intakeApi';

/** Intake forms the clinic sends before visits (history, consent). Start from the ready-made form and adjust it. */
export function IntakeFormsPage() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canEdit = useCan('CLINIC_SETTINGS_UPDATE');
  const q = useQuery({ queryKey: ['intake-templates', clinic?.id], queryFn: intakeApi.templates, enabled: !!clinic });
  const [editing, setEditing] = useState<IntakeTemplate | 'new' | null>(null);
  const starter = useMutation({ mutationFn: intakeApi.starter, onSuccess: () => void qc.invalidateQueries({ queryKey: ['intake-templates'] }) });
  return (
    <Box sx={{ maxWidth: 900 }}>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 1, gap: 1, flexWrap: 'wrap' }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('intake.title')}</Typography>
        {canEdit && <Button onClick={() => starter.mutate()} loading={starter.isPending}>{t('intake.useStarter')}</Button>}
        {canEdit && <Button variant="contained" startIcon={<Add />} onClick={() => setEditing('new')}>{t('intake.new')}</Button>}
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('intake.intro')}</Typography>
      <ErrorAlert error={q.error ?? starter.error} />
      {q.isSuccess && q.data.length === 0 && <Alert severity="info">{t('intake.empty')}</Alert>}
      <Stack spacing={1.5}>
        {q.data?.map((f) => (
          <Card key={f.id} sx={{ opacity: f.active ? 1 : 0.6 }}>
            <CardContent sx={{ display: 'flex', alignItems: 'center', gap: 2 }}>
              <Box sx={{ flex: 1 }}>
                <Typography variant="h6" component="h2">{f.name}</Typography>
                <Typography variant="body2" color="text.secondary">{t('intake.questions', { count: f.fields.length })}</Typography>
              </Box>
              {canEdit && <Button onClick={() => setEditing(f)}>{t('common.edit')}</Button>}
            </CardContent>
          </Card>
        ))}
      </Stack>
      {editing && <FormEditor form={editing === 'new' ? null : editing} onClose={() => setEditing(null)} />}
    </Box>
  );
}

function FormEditor({ form, onClose }: { form: IntakeTemplate | null; onClose: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const [name, setName] = useState(form?.name ?? '');
  const [active, setActive] = useState(form?.active ?? true);
  const [fields, setFields] = useState<IntakeField[]>(form?.fields ?? [{ key: '', label: '', type: 'TEXT', required: false, options: [] }]);
  const save = useMutation({
    mutationFn: () => (form ? intakeApi.update(form.id, { name, active, fields }) : intakeApi.create({ name, active, fields })),
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['intake-templates'] }); onClose(); },
  });
  const set = (i: number, p: Partial<IntakeField>) => setFields(fields.map((f, j) => (j === i ? { ...f, ...p } : f)));
  const move = (i: number, d: number) => { const n = [...fields]; const [x] = n.splice(i, 1); n.splice(i + d, 0, x); setFields(n); };
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{form ? t('intake.edit') : t('intake.new')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error} />
          <TextField label={t('intake.name')} value={name} onChange={(e) => setName(e.target.value)} />
          {fields.map((f, i) => (
            <Card key={i} variant="outlined"><CardContent>
              <Stack spacing={1.5}>
                <Stack direction="row" spacing={1} sx={{ alignItems: 'center' }}>
                  <Typography sx={{ fontWeight: 600, flex: 1 }}>{t('intake.question', { n: i + 1 })}</Typography>
                  <IconButton size="small" disabled={i === 0} aria-label={t('intake.up')} onClick={() => move(i, -1)}><ArrowUpward /></IconButton>
                  <IconButton size="small" disabled={i === fields.length - 1} aria-label={t('intake.down')} onClick={() => move(i, 1)}><ArrowDownward /></IconButton>
                  <IconButton size="small" aria-label={t('services.remove')} onClick={() => setFields(fields.filter((_, j) => j !== i))}><DeleteOutline /></IconButton>
                </Stack>
                <Box sx={{ display: 'grid', gap: 1.5, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' } }}>
                  <TextField size="small" label={t('intake.labelEn')} value={f.label} onChange={(e) => set(i, { label: e.target.value })} />
                  <TextField size="small" label={t('intake.labelAr')} value={f.labelAr ?? ''} onChange={(e) => set(i, { labelAr: e.target.value })} slotProps={{ htmlInput: { dir: 'rtl' } }} />
                </Box>
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5} sx={{ alignItems: { sm: 'center' } }}>
                  <TextField size="small" select label={t('intake.type')} value={f.type} onChange={(e) => set(i, { type: e.target.value as IntakeField['type'] })} sx={{ minWidth: 200 }}>
                    {FIELD_TYPES.map((ft) => <MenuItem key={ft} value={ft}>{t(`intake.types.${ft}`)}</MenuItem>)}
                  </TextField>
                  <FormControlLabel control={<Checkbox checked={f.required} onChange={(e) => set(i, { required: e.target.checked })} />} label={t('intake.required')} />
                </Stack>
                {(f.type === 'CHOICE' || f.type === 'MULTI_CHOICE') && (
                  <TextField size="small" label={t('intake.options')} helperText={t('intake.optionsHelp')} value={f.options.join('\n')} multiline minRows={2}
                    onChange={(e) => set(i, { options: e.target.value.split('\n').map((x) => x.trim()).filter(Boolean) })} />
                )}
              </Stack>
            </CardContent></Card>
          ))}
          <Box><Button startIcon={<Add />} onClick={() => setFields([...fields, { key: '', label: '', type: 'TEXT', required: false, options: [] }])}>{t('intake.addQuestion')}</Button></Box>
          <FormControlLabel control={<Switch checked={active} onChange={(e) => setActive(e.target.checked)} />} label={t('intake.active')} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
