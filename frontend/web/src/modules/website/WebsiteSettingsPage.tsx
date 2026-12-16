import { useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Alert, Box, Button, Card, CardContent, FormControlLabel, Stack, Switch, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { websiteApi, type WebsiteSettings } from './websiteApi';

/** The clinic website: colour, headline, search-engine text, sections, and an own domain. Content comes from the Clinic page. */
export function WebsiteSettingsPage() {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const q = useQuery({ queryKey: ['website', clinic?.id], queryFn: websiteApi.get, enabled: !!clinic });
  const [f, setF] = useState<Partial<WebsiteSettings>>({});
  const [saved, setSaved] = useState(false);
  useEffect(() => { if (q.data) setF(q.data); }, [q.data]);
  const done = (w: WebsiteSettings) => { qc.setQueryData(['website', clinic?.id], w); setSaved(true); };
  const save = useMutation({ mutationFn: () => websiteApi.save(f), onSuccess: done });
  const verify = useMutation({ mutationFn: websiteApi.verify, onSuccess: done });
  const text = (k: keyof WebsiteSettings, extra: object = {}) => (
    <TextField label={t(`website.${k}`)} value={(f[k] as string | undefined) ?? ''} onChange={(e) => { setSaved(false); setF({ ...f, [k]: e.target.value }); }} {...extra} />
  );
  const flag = (k: 'showPrices' | 'showReviews' | 'showAssistant') => (
    <FormControlLabel control={<Switch checked={!!f[k]} onChange={(e) => { setSaved(false); setF({ ...f, [k]: e.target.checked }); }} />} label={t(`website.${k}`)} />
  );
  return (
    <Box sx={{ maxWidth: 760 }}>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('website.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('website.intro')} <RouterLink to="/settings/clinic-page">{t('website.editContent')}</RouterLink></Typography>
      <ErrorAlert error={q.error ?? save.error ?? verify.error} />
      {saved && <Alert severity="success" sx={{ mb: 2 }}>{t('invoicing.saved')}</Alert>}
      <Card sx={{ mb: 2 }}><CardContent><Stack spacing={2}>
        <Stack direction="row" spacing={2} sx={{ alignItems: 'center' }}>
          <input type="color" aria-label={t('website.primaryColor')} value={f.primaryColor ?? '#0b6e99'} onChange={(e) => setF({ ...f, primaryColor: e.target.value })}
            style={{ width: 48, height: 40, border: 0, background: 'none', cursor: 'pointer' }} />
          {text('primaryColor', { size: 'small', slotProps: { htmlInput: { dir: 'ltr' } } })}
        </Stack>
        {text('heroTitle')}
        {text('seoTitle', { helperText: t('website.seoTitleHelp') })}
        {text('seoDescription', { multiline: true, minRows: 2, helperText: t('website.seoDescriptionHelp') })}
        {flag('showPrices')}{flag('showReviews')}{flag('showAssistant')}
      </Stack></CardContent></Card>
      <Card><CardContent><Stack spacing={2}>
        <Typography variant="h4" component="h2">{t('website.domainTitle')}</Typography>
        <Typography color="text.secondary">{t('website.domainIntro')}</Typography>
        {text('customDomain', { placeholder: 'www.myclinic.com', slotProps: { htmlInput: { dir: 'ltr' } } })}
        {q.data?.customDomain && !q.data.domainVerified && q.data.domainToken && (
          <Alert severity="info" action={<Button color="inherit" loading={verify.isPending} onClick={() => verify.mutate()}>{t('website.verify')}</Button>}>
            {t('website.dnsSteps')}
            <Box component="pre" dir="ltr" sx={{ m: 0, mt: 1, fontSize: 13, whiteSpace: 'pre-wrap' }}>
              {`TXT  _smartclinic.${q.data.customDomain}  ${q.data.domainToken}\nCNAME  ${q.data.customDomain}  ${window.location.hostname}`}
            </Box>
          </Alert>
        )}
        {q.data?.domainVerified && <Alert severity="success">{t('website.verified', { domain: q.data.customDomain })}</Alert>}
      </Stack></CardContent></Card>
      <Button variant="contained" sx={{ mt: 2 }} loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
    </Box>
  );
}
