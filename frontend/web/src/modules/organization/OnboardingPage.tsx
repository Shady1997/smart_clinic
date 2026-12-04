import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Box, Button, Card, CardActionArea, CardContent, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { AuthLayout } from '@/layouts/AuthLayout';
import { ErrorAlert } from '@/components/ErrorAlert';
import { api } from '@/services/api';
import { useAuth } from '@/modules/auth/AuthContext';
import { useWorkspace } from './WorkspaceContext';
import type { CountryProfile, Workspace } from '@/types/api';

export const SPECIALTIES = ['GENERAL_PRACTICE', 'CARDIOLOGY', 'DERMATOLOGY', 'PEDIATRICS', 'ORTHOPEDICS', 'NEUROLOGY'] as const;

const schema = z.object({
  type: z.enum(['INDIVIDUAL', 'MEDICAL_GROUP']),
  name: z.string().trim().min(2).max(120),
  countryCode: z.string().length(2),
  clinicName: z.string().trim().min(2).max(120),
  city: z.string().max(80).optional(),
  area: z.string().max(80).optional(),
  specialtyCode: z.string().optional(),
});
type Form = z.infer<typeof schema>;

/** Workflows A and B (blueprint 2.1), steps 3–6. */
export function OnboardingPage() {
  const { t, i18n } = useTranslation();
  const { user } = useAuth();
  const { select } = useWorkspace();
  const qc = useQueryClient();
  const navigate = useNavigate();
  const [error, setError] = useState<unknown>(null);
  const countries = useQuery({ queryKey: ['countries'], queryFn: () => api<CountryProfile[]>({ url: '/tenancy/countries' }) });

  const { register, handleSubmit, control, watch, formState } = useForm<Form>({
    resolver: zodResolver(schema),
    defaultValues: {
      type: user?.userType === 'ORGANIZATION_OWNER' ? 'MEDICAL_GROUP' : 'INDIVIDUAL',
      countryCode: 'EG', specialtyCode: 'GENERAL_PRACTICE',
      name: user?.userType === 'DOCTOR' ? user.displayName : '',
    },
  });
  const type = watch('type');

  const onSubmit = handleSubmit(async (f) => {
    setError(null);
    try {
      const ws = await api<Workspace>({
        method: 'POST', url: '/organizations',
        data: {
          name: f.name, type: f.type, countryCode: f.countryCode, defaultLanguage: i18n.language,
          firstClinic: { name: f.clinicName, city: f.city || undefined, area: f.area || undefined, specialtyCode: f.specialtyCode },
        },
      });
      await qc.invalidateQueries({ queryKey: ['workspaces'] });
      select({ organizationId: ws.organization.id, clinicId: ws.clinics[0]?.clinic.id });
      navigate('/', { replace: true });
    } catch (e) {
      setError(e);
    }
  });

  return (
    <AuthLayout title={t('onboarding.title')}>
      <Typography color="text.secondary" sx={{ mb: 3 }}>{t('onboarding.intro')}</Typography>
      <Stack component="form" spacing={2.5} onSubmit={onSubmit} noValidate>
        <ErrorAlert error={error} />
        <Controller name="type" control={control} render={({ field }) => (
          <Box role="radiogroup" aria-label={t('onboarding.orgType')} sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 1.5 }}>
            {(['INDIVIDUAL', 'MEDICAL_GROUP'] as const).map((v) => (
              <Card key={v} sx={{ borderColor: field.value === v ? 'primary.main' : 'divider', borderWidth: field.value === v ? 2 : 1 }}>
                <CardActionArea role="radio" aria-checked={field.value === v} onClick={() => field.onChange(v)}>
                  <CardContent>
                    <Typography sx={{ fontWeight: 600 }}>{t(`onboarding.${v}`)}</Typography>
                    <Typography variant="body2" color="text.secondary">{t(`onboarding.${v}_hint`)}</Typography>
                  </CardContent>
                </CardActionArea>
              </Card>
            ))}
          </Box>
        )} />
        <TextField label={t('onboarding.orgName')} error={!!formState.errors.name} {...register('name')} />
        <Controller name="countryCode" control={control} render={({ field }) => (
          <TextField select label={t('onboarding.country')} {...field}>
            {(countries.data ?? [{ code: 'EG' } as CountryProfile]).map((c) => (
              <MenuItem key={c.code} value={c.code}>{t(`countries.${c.code}`)}</MenuItem>
            ))}
          </TextField>
        )} />
        <TextField label={t('onboarding.clinicName')} error={!!formState.errors.clinicName} {...register('clinicName')} />
        <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 1.5 }}>
          <TextField label={t('onboarding.city')} {...register('city')} />
          <TextField label={t('onboarding.area')} {...register('area')} />
        </Box>
        {type === 'INDIVIDUAL' && (
          <Controller name="specialtyCode" control={control} render={({ field }) => (
            <TextField select label={t('onboarding.specialty')} {...field}>
              {SPECIALTIES.map((s) => <MenuItem key={s} value={s}>{t(`specialties.${s}`)}</MenuItem>)}
            </TextField>
          )} />
        )}
        <Button type="submit" variant="contained" size="large" disabled={formState.isSubmitting}>{t('onboarding.create')}</Button>
      </Stack>
    </AuthLayout>
  );
}
