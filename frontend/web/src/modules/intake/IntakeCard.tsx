import { useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Chip, Collapse, MenuItem, Stack, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { answerText, fieldLabel, intakeApi } from './intakeApi';

/** Patient record: send an intake form by link (WhatsApp or copy) and read the answers. */
export function IntakeCard({ patientId, phone }: { patientId: string; phone?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canSend = useCan('APPOINTMENT_UPDATE');
  const canRead = useCan('MEDICAL_HISTORY_VIEW');
  const templates = useQuery({ queryKey: ['intake-templates'], queryFn: intakeApi.templates, enabled: canSend });
  const list = useQuery({ queryKey: ['intake', patientId], queryFn: () => intakeApi.forPatient(patientId), enabled: canRead });
  const [tpl, setTpl] = useState('');
  const [link, setLink] = useState<string | null>(null);
  const [open, setOpen] = useState<string | null>(null);
  const send = useMutation({
    mutationFn: () => intakeApi.send(tpl, patientId),
    onSuccess: (r) => { setLink(`${window.location.origin}${r.path}`); void qc.invalidateQueries({ queryKey: ['intake', patientId] }); },
  });
  const active = (templates.data ?? []).filter((x) => x.active);
  const wa = link && phone ? `https://wa.me/${phone.replace(/[^0-9]/g, '').replace(/^0/, '20')}?text=${encodeURIComponent(t('intake.waText', { link }))}` : null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('intake.cardTitle')}</Typography>
        <ErrorAlert error={send.error ?? list.error} />
        {canSend && (
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} sx={{ mb: 1.5 }}>
            <TextField select size="small" label={t('intake.form')} value={tpl} onChange={(e) => setTpl(e.target.value)} sx={{ minWidth: 220 }}
              helperText={templates.isSuccess && active.length === 0 ? t('intake.noForms') : undefined}>
              {active.map((x) => <MenuItem key={x.id} value={x.id}>{x.name}</MenuItem>)}
            </TextField>
            <Button variant="outlined" disabled={!tpl} loading={send.isPending} onClick={() => send.mutate()}>{t('intake.send')}</Button>
          </Stack>
        )}
        {link && (
          <Alert severity="success" sx={{ mb: 1.5 }} action={<Stack direction="row">
            <Button size="small" onClick={() => void navigator.clipboard?.writeText(link)}>{t('intake.copy')}</Button>
            {wa && <Button size="small" href={wa} target="_blank" rel="noopener">WhatsApp</Button>}
          </Stack>}>
            {t('intake.linkReady')}
          </Alert>
        )}
        {list.data?.length === 0 && <Typography color="text.secondary">{t('intake.noneSent')}</Typography>}
        {list.data?.map((r) => (
          <Box key={r.id} sx={{ borderTop: 1, borderColor: 'divider', py: 1 }}>
            <Stack direction="row" sx={{ alignItems: 'center', gap: 1 }}>
              <Typography sx={{ flex: 1 }}>{r.templateName} · {formatDateTime(r.submittedAt ?? r.createdAt, i18n.language)}</Typography>
              <Chip size="small" color={r.status === 'SUBMITTED' ? 'success' : 'default'} label={t(`intake.status.${r.status}`)} />
              {r.status === 'SUBMITTED' && <Button size="small" onClick={() => setOpen(open === r.id ? null : r.id)}>{open === r.id ? t('intake.hide') : t('intake.view')}</Button>}
            </Stack>
            <Collapse in={open === r.id}>
              <Box component="dl" sx={{ m: 0, mt: 1 }}>
                {r.fields.map((f) => (
                  <Box key={f.key} sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 1, py: 0.5 }}>
                    <Typography component="dt" variant="body2" color="text.secondary">{fieldLabel(f, i18n.language)}</Typography>
                    <Typography component="dd" sx={{ m: 0 }}>{answerText(f, r.answers[f.key], t('common.yes'), t('common.no'))}</Typography>
                  </Box>
                ))}
              </Box>
            </Collapse>
          </Box>
        ))}
      </CardContent>
    </Card>
  );
}
