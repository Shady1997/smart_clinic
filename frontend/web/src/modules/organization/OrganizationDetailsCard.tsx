import { useEffect, useMemo, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, MenuItem, Snackbar, Stack, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import type { CountryProfile, Organization } from '@/types/api';

/** Organization name, country (and so its currency), default language and time zone. */
export function OrganizationDetailsCard({ organization }: { organization: Organization }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const countries = useQuery({ queryKey: ['countries'], queryFn: () => api<CountryProfile[]>({ url: '/tenancy/countries' }) });
  const initial = useMemo(() => ({
    name: organization.name, countryCode: organization.countryCode, timezone: organization.timezone ?? '', defaultLanguage: organization.defaultLanguage ?? 'ar',
  }), [organization]);
  const [form, setForm] = useState(initial);
  const [saved, setSaved] = useState(false);
  useEffect(() => setForm(initial), [initial]);
  const country = countries.data?.find((c) => c.code === form.countryCode);
  const save = useMutation({
    mutationFn: () => api<Organization>({ method: 'PUT', url: `/organizations/${organization.id}`, data: { ...form, name: form.name.trim(), timezone: form.timezone.trim() || undefined } }),
    onSuccess: async () => { setSaved(true); await qc.invalidateQueries({ queryKey: ['workspaces'] }); },
  });
  const countryChanged = form.countryCode !== organization.countryCode;
  return (
    <Card sx={{ mt: 2, maxWidth: 720 }}>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 2 }}>{t('settings.orgDetails')}</Typography>
        <ErrorAlert error={save.error ?? countries.error} />
        <Stack component="form" spacing={2} onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
          <TextField label={t('onboarding.orgName')} required value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr 1fr' } }}>
            <TextField select label={t('onboarding.country')} value={form.countryCode}
              onChange={(e) => {
                const c = countries.data?.find((x) => x.code === e.target.value);
                setForm({ ...form, countryCode: e.target.value, timezone: c?.defaultTimezone ?? form.timezone });
              }}>
              {(countries.data ?? [{ code: organization.countryCode } as CountryProfile]).map((c) => (
                <MenuItem key={c.code} value={c.code}>{t(`countries.${c.code}`)}</MenuItem>
              ))}
            </TextField>
            <TextField label={t('settings.timezone')} value={form.timezone} slotProps={{ htmlInput: { dir: 'ltr' } }}
              onChange={(e) => setForm({ ...form, timezone: e.target.value })} helperText="Africa/Cairo" />
            <TextField select label={t('account.language')} value={form.defaultLanguage} onChange={(e) => setForm({ ...form, defaultLanguage: e.target.value })}>
              <MenuItem value="ar">العربية</MenuItem>
              <MenuItem value="en">English</MenuItem>
            </TextField>
          </Box>
          {countryChanged && country && <Alert severity="info">{t('settings.countryChange', { currency: country.currency })}</Alert>}
          <Box><Button type="submit" variant="contained" loading={save.isPending} disabled={!form.name.trim()}>{t('common.save')}</Button></Box>
        </Stack>
      </CardContent>
      <Snackbar open={saved} autoHideDuration={3000} onClose={() => setSaved(false)} message={t('account.saved')} />
    </Card>
  );
}
