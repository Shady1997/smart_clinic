import { useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, FormControlLabel, Stack, Switch, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { invoiceApi, type BillingSettingsInput } from './invoicingApi';

/** Invoice details and the Egyptian e-receipt (ETA) connection for the current clinic. */
export function InvoicingSettingsPage() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const q = useQuery({ queryKey: ['billing-settings', clinic?.id], queryFn: invoiceApi.settings, enabled: !!clinic });
  const [f, setF] = useState<BillingSettingsInput>({});
  const [saved, setSaved] = useState(false);
  useEffect(() => { if (q.data) setF({ ...q.data, etaClientSecret: '' }); }, [q.data]);
  const save = useMutation({ mutationFn: () => invoiceApi.saveSettings(f), onSuccess: (d) => { qc.setQueryData(['billing-settings', clinic?.id], d); setSaved(true); } });
  const field = (k: keyof BillingSettingsInput, ltr = false, extra: object = {}) => (
    <TextField label={t(`invoicing.${k}`)} value={(f[k] as string | number | undefined) ?? ''} onChange={(e) => { setSaved(false); setF({ ...f, [k]: e.target.value }); }}
      slotProps={{ htmlInput: ltr ? { dir: 'ltr' } : {} }} {...extra} />
  );
  return (
    <Box sx={{ maxWidth: 760 }}>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('invoicing.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('invoicing.intro')}</Typography>
      <ErrorAlert error={q.error ?? save.error} />
      {saved && <Alert severity="success" sx={{ mb: 2 }}>{t('invoicing.saved')}</Alert>}
      <Card sx={{ mb: 2 }}><CardContent>
        <Stack spacing={2}>
          {field('legalName')}
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr 1fr' } }}>
            {field('taxRegistrationNumber', true)}{field('branchCode', true)}{field('activityCode', true)}
          </Box>
          {field('paymentTermsDays', true, { type: 'number' })}
          {field('invoiceFooter', false, { multiline: true, minRows: 2 })}
        </Stack>
      </CardContent></Card>
      <Card><CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('invoicing.etaTitle')}</Typography>
        <Typography color="text.secondary" sx={{ mb: 2 }}>{t('invoicing.etaIntro')}</Typography>
        {q.data && !q.data.etaAvailable && <Alert severity="info" sx={{ mb: 2 }}>{t('invoicing.etaOff')}</Alert>}
        {q.data?.etaAvailable && <Alert severity="warning" sx={{ mb: 2 }}>{t('invoicing.etaEnv', { env: q.data.etaEnvironment })}</Alert>}
        <Stack spacing={2}>
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' } }}>
            {field('etaClientId', true)}
            {field('etaClientSecret', true, { type: 'password', helperText: q.data?.etaSecretSet ? t('invoicing.secretSet') : undefined, autoComplete: 'new-password' })}
            {field('etaPosSerial', true)}{field('etaPosOsVersion', true)}
          </Box>
          <FormControlLabel control={<Switch checked={!!f.etaEnabled} onChange={(e) => setF({ ...f, etaEnabled: e.target.checked })} />} label={t('invoicing.etaEnabled')} />
        </Stack>
      </CardContent></Card>
      <Button variant="contained" sx={{ mt: 2 }} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
    </Box>
  );
}
