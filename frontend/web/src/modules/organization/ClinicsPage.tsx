import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, Stack, Switch, Tooltip, TextField, Typography,
} from '@mui/material';
import AddBusinessOutlined from '@mui/icons-material/AddBusinessOutlined';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useCan } from '@/permissions/Can';
import type { Clinic } from '@/types/api';
import { useWorkspace } from './WorkspaceContext';
import { SpecialtyField } from '@/modules/specialty/SpecialtyField';

interface ClinicForm { name: string; city: string; area: string; street: string; phone: string; specialtyCode: string; listedInDirectory: boolean }
const empty: ClinicForm = { name: '', city: '', area: '', street: '', phone: '', specialtyCode: 'GENERAL_PRACTICE', listedInDirectory: true };
const toForm = (c: Clinic): ClinicForm => ({
  name: c.name, city: c.address?.city ?? '', area: c.address?.area ?? '', street: c.address?.street ?? '',
  phone: c.contact?.phone ?? '', specialtyCode: c.specialtyCode ?? 'GENERAL_PRACTICE', listedInDirectory: c.listedInDirectory !== false,
});
const toBody = (f: ClinicForm) => ({
  name: f.name.trim(), city: f.city.trim() || undefined, area: f.area.trim() || undefined, street: f.street.trim() || undefined,
  phone: f.phone.trim() || undefined, specialtyCode: f.specialtyCode, listedInDirectory: f.listedInDirectory,
});

/** All clinics of the organization (e.g. Cairo and Alexandria): add a new one, edit the current one, switch between them. */
export function ClinicsPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { workspaces, organization, clinic, select } = useWorkspace();
  const canCreate = useCan('CLINIC_CREATE');
  const canEditCurrent = useCan('CLINIC_SETTINGS_UPDATE');
  const clinics = workspaces.find((w) => w.organization.id === organization?.id)?.clinics ?? [];
  const [dialog, setDialog] = useState<{ mode: 'add' | 'edit'; form: ClinicForm } | null>(null);
  const [created, setCreated] = useState<Clinic | null>(null);

  const save = useMutation({
    mutationFn: (d: { mode: 'add' | 'edit'; form: ClinicForm }) => d.mode === 'add'
      ? api<Clinic>({ method: 'POST', url: `/organizations/${organization!.id}/clinics`, data: toBody(d.form) })
      : api<Clinic>({ method: 'PUT', url: `/clinics/${clinic!.id}`, data: toBody(d.form) }),
    onSuccess: async (c, d) => {
      await qc.invalidateQueries({ queryKey: ['workspaces'] });
      setDialog(null);
      if (d.mode === 'add') setCreated(c);
    },
  });

  const visibility = useMutation({
    mutationFn: (v: { id: string; listed: boolean }) => api<Clinic>({ method: 'PATCH', url: `/clinics/${v.id}/visibility`, data: { listed: v.listed } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['workspaces'] }),
  });

  const open = (id: string) => { select({ organizationId: organization!.id, clinicId: id }); navigate('/'); };
  const set = (patch: Partial<ClinicForm>) => setDialog((x) => x && { ...x, form: { ...x.form, ...patch } });

  return (
    <Box sx={{ maxWidth: 860 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, mb: 1, flexWrap: 'wrap' }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('clinics.title')}</Typography>
        {canCreate && (
          <Button variant="contained" startIcon={<AddBusinessOutlined />} onClick={() => { save.reset(); setDialog({ mode: 'add', form: empty }); }}>
            {t('clinics.add')}
          </Button>
        )}
      </Box>
      <Typography color="text.secondary" sx={{ mb: 3 }}>{t('clinics.intro')}</Typography>
      {created && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setCreated(null)}
          action={<Button color="inherit" size="small" onClick={() => open(created.id)}>{t('clinics.openNow')}</Button>}>
          {t('clinics.created', { name: created.name })}
        </Alert>
      )}
      <ErrorAlert error={visibility.error} />
      <Stack spacing={1.5}>
        {clinics.map(({ clinic: c, roles }) => {
          const current = c.id === clinic?.id;
          return (
            <Card key={c.id} sx={{ borderColor: current ? 'primary.main' : undefined }}>
              <CardContent sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap' }}>
                <Box sx={{ flex: 1, minWidth: 200 }}>
                  <Typography sx={{ fontWeight: 600 }}>
                    {c.name} {current && <Chip size="small" color="primary" label={t('clinics.current')} sx={{ mx: 1 }} />}
                    {c.listedInDirectory === false && <Chip size="small" variant="outlined" label={t('clinics.notListed')} sx={{ mx: 1 }} />}
                  </Typography>
                  <Typography variant="body2" color="text.secondary">
                    {[c.address?.city, c.address?.area].filter(Boolean).join(' · ') || t('clinics.noAddress')}
                    {c.specialtyCode ? ` · ${t(`specialties.${c.specialtyCode}`, { defaultValue: c.specialtyCode })}` : ''}
                  </Typography>
                  {roles.length > 0 && (
                    <Typography variant="body2" color="text.secondary">{roles.map((r) => t(`roles.${r}`, { defaultValue: r })).join('، ')}</Typography>
                  )}
                </Box>
                {current ? (
                  canEditCurrent && (
                    <Stack direction="row" spacing={1} sx={{ alignItems: 'center', flexWrap: 'wrap' }}>
                      <Tooltip title={t('clinics.visibleHint')}>
                        <FormControlLabel sx={{ m: 0 }} label={c.listedInDirectory === false ? t('clinics.hidden') : t('clinics.visible')}
                          control={<Switch checked={c.listedInDirectory !== false} disabled={visibility.isPending}
                            onChange={(e) => visibility.mutate({ id: c.id, listed: e.target.checked })}
                            slotProps={{ input: { 'aria-label': t('clinics.visibleToggle') } }} />} />
                      </Tooltip>
                      <Button variant="text" onClick={() => navigate('/settings/clinic-page')}>{t('clinics.publicPage')}</Button>
                      <Button variant="outlined" onClick={() => { save.reset(); setDialog({ mode: 'edit', form: toForm(c) }); }}>{t('clinics.edit')}</Button>
                    </Stack>
                  )
                ) : (
                  roles.length > 0 && <Button variant="outlined" onClick={() => open(c.id)}>{t('clinics.switch')}</Button>
                )}
              </CardContent>
            </Card>
          );
        })}
      </Stack>
      <Typography variant="body2" color="text.secondary" sx={{ mt: 2 }}>{t('clinics.scheduleHint')}</Typography>

      <Dialog open={!!dialog} onClose={() => setDialog(null)} fullWidth maxWidth="sm">
        <DialogTitle>{dialog?.mode === 'add' ? t('clinics.add') : t('clinics.edit')}</DialogTitle>
        {dialog && (
          <DialogContent>
            <Stack spacing={2} sx={{ pt: 1 }}>
              <ErrorAlert error={save.error} />
              <TextField label={t('clinics.name')} value={dialog.form.name} onChange={(e) => set({ name: e.target.value })} required autoFocus
                helperText={t('clinics.nameHint')} />
              <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 1.5 }}>
                <TextField label={t('onboarding.city')} value={dialog.form.city} onChange={(e) => set({ city: e.target.value })} />
                <TextField label={t('onboarding.area')} value={dialog.form.area} onChange={(e) => set({ area: e.target.value })} />
              </Box>
              <TextField label={t('clinics.street')} value={dialog.form.street} onChange={(e) => set({ street: e.target.value })} />
              <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={`${t('auth.phone')} (${t('common.optional')})`} value={dialog.form.phone}
                helperText={t('auth.phoneHint')} onChange={(e) => set({ phone: e.target.value })} />
              <SpecialtyField label={t('onboarding.specialty')} value={dialog.form.specialtyCode} onChange={(v) => set({ specialtyCode: v })} />
              <Box>
                <FormControlLabel label={t('clinics.listed')}
                  control={<Switch checked={dialog.form.listedInDirectory} onChange={(e) => set({ listedInDirectory: e.target.checked })} />} />
                <Typography variant="body2" color="text.secondary">{t('clinics.listedHint')}</Typography>
              </Box>
            </Stack>
          </DialogContent>
        )}
        <DialogActions>
          <Button onClick={() => setDialog(null)}>{t('common.cancel')}</Button>
          <Button variant="contained" disabled={!dialog || dialog.form.name.trim().length < 2 || save.isPending} loading={save.isPending} onClick={() => dialog && save.mutate(dialog)}>
            {t('common.save')}
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
