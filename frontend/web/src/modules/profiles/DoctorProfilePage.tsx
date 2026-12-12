import { useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, Snackbar, Stack, TextField, Typography,
} from '@mui/material';
import VisibilityOutlined from '@mui/icons-material/VisibilityOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { SpecialtyField } from '@/modules/specialty/SpecialtyField';
import type { DoctorProfileContent, DoctorProfileView } from '@/types/api';
import { DoctorCard } from './PublicClinicView';
import { ListField, PhotoPicker, PublishState } from './ProfileFields';
import { profilesApi } from './profilesApi';

const TITLES = ['د.', 'أ.د.', 'أ.م.د.', 'Dr.', 'Prof. Dr.', 'Assoc. Prof. Dr.'];
const LANGUAGES_AR = ['العربية', 'الإنجليزية', 'الفرنسية', 'الألمانية'];
const LANGUAGES_EN = ['Arabic', 'English', 'French', 'German'];

interface Form {
  title: string; displayName: string; specialtyCode: string; headline: string; bio: string; experienceYears: string;
  education: string[]; languages: string[]; services: string[];
}
const toForm = (c: DoctorProfileContent | undefined): Form => ({
  title: c?.title ?? '', displayName: c?.displayName ?? '', specialtyCode: c?.specialtyCode ?? '', headline: c?.headline ?? '',
  bio: c?.bio ?? '', experienceYears: c?.experienceYears != null ? String(c.experienceYears) : '',
  education: c?.education ?? [], languages: c?.languages ?? [], services: c?.services ?? [],
});
const toContent = (f: Form): DoctorProfileContent => ({
  title: f.title.trim() || undefined, displayName: f.displayName.trim() || undefined, specialtyCode: f.specialtyCode || undefined,
  headline: f.headline.trim() || undefined, bio: f.bio.trim() || undefined,
  experienceYears: f.experienceYears.trim() === '' ? null : Number(f.experienceYears),
  education: f.education, languages: f.languages, services: f.services,
});

/** The doctor fills in what patients see, previews it exactly as patients will, then publishes (or keeps editing). */
export function DoctorProfilePage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const profile = useQuery({ queryKey: ['doctor-profile'], queryFn: profilesApi.myDoctor });
  const [form, setForm] = useState<Form | null>(null);
  const [preview, setPreview] = useState(false);
  const [done, setDone] = useState<string | null>(null);
  useEffect(() => { if (profile.data && !form) setForm(toForm(profile.data.draft)); }, [profile.data, form]);

  const store = (v: DoctorProfileView) => qc.setQueryData(['doctor-profile'], v);
  const save = useMutation({ mutationFn: () => profilesApi.saveDoctor(toContent(form!)), onSuccess: store });
  const photo = useMutation({ mutationFn: (f: File) => profilesApi.doctorPhoto(f), onSuccess: store });
  const removePhoto = useMutation({ mutationFn: profilesApi.removeDoctorPhoto, onSuccess: store });
  const card = useQuery({ queryKey: ['doctor-preview', clinic?.id], queryFn: () => profilesApi.previewDoctor(clinic?.id), enabled: preview });
  const publish = useMutation({
    mutationFn: profilesApi.publishDoctor,
    onSuccess: (v) => { store(v); setPreview(false); setDone(t('profiles.publishedNow')); },
  });

  const openPreview = async () => {
    await save.mutateAsync();
    await qc.invalidateQueries({ queryKey: ['doctor-preview'] });
    setPreview(true);
  };
  const set = (patch: Partial<Form>) => setForm((f) => f && { ...f, ...patch });
  const years = form?.experienceYears.trim() ? Number(form.experienceYears) : null;
  const yearsBad = years != null && (!Number.isInteger(years) || years < 0 || years > 70);
  const v = profile.data;

  return (
    <Box sx={{ maxWidth: 860 }}>
      <Box sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('profiles.doctorTitle')}</Typography>
        {v && <PublishState published={!!v.published} changed={v.unpublishedChanges} />}
      </Box>
      <Typography color="text.secondary" sx={{ mb: 3 }}>{t('profiles.doctorIntro')}</Typography>
      <ErrorAlert error={profile.error ?? save.error ?? photo.error ?? removePhoto.error} onRetry={profile.error ? () => profile.refetch() : undefined} />
      {v?.publishedAt && <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>{t('profiles.lastPublished', { when: formatDateTime(v.publishedAt, i18n.language) })}</Typography>}

      {form && (
        <Card>
          <CardContent>
            <Stack spacing={2.5}>
              <PhotoPicker label={t('profiles.doctorPhoto')} url={v?.draftPhotoUrl} round busy={photo.isPending || removePhoto.isPending}
                fallback={(form.displayName || v?.accountName || '?').trim().charAt(0)}
                onPick={(f) => photo.mutate(f)} onRemove={() => removePhoto.mutate()} />
              <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '160px 1fr' }, gap: 1.5 }}>
                <Autocomplete freeSolo options={TITLES} value={form.title} onInputChange={(_, x) => set({ title: x })}
                  renderInput={(p) => <TextField {...p} label={t('profiles.title')} />} />
                <TextField label={t('profiles.displayName')} value={form.displayName} onChange={(e) => set({ displayName: e.target.value })}
                  placeholder={v?.accountName} helperText={t('profiles.displayNameHint')} slotProps={{ htmlInput: { maxLength: 120 } }} />
              </Box>
              <SpecialtyField label={t('profiles.specialty')} value={form.specialtyCode} onChange={(x) => set({ specialtyCode: x })} emptyLabel={t('specialtyPicker.placeholder')} />
              <TextField label={t('profiles.headline')} value={form.headline} onChange={(e) => set({ headline: e.target.value })}
                helperText={t('profiles.headlineHint')} slotProps={{ htmlInput: { maxLength: 160 } }} />
              <TextField label={t('profiles.experienceYears')} type="number" value={form.experienceYears} sx={{ maxWidth: 240 }}
                onChange={(e) => set({ experienceYears: e.target.value })} error={yearsBad} helperText={yearsBad ? t('profiles.yearsBad') : undefined}
                slotProps={{ htmlInput: { min: 0, max: 70, step: 1 } }} />
              <TextField label={t('profiles.bio')} value={form.bio} onChange={(e) => set({ bio: e.target.value })} multiline minRows={4}
                helperText={`${form.bio.length}/3000`} slotProps={{ htmlInput: { maxLength: 3000 } }} />
              <ListField label={t('profiles.education')} value={form.education} onChange={(x) => set({ education: x })} max={15} />
              <ListField label={t('profiles.services')} value={form.services} onChange={(x) => set({ services: x })} />
              <ListField label={t('profiles.languages')} value={form.languages} onChange={(x) => set({ languages: x })} max={10}
                suggestions={i18n.language === 'ar' ? LANGUAGES_AR : LANGUAGES_EN} />
              <Stack direction="row" spacing={1} sx={{ justifyContent: 'flex-end', flexWrap: 'wrap', gap: 1 }}>
                <Button onClick={() => save.mutate(undefined, { onSuccess: () => setDone(t('profiles.draftSaved')) })} disabled={save.isPending || yearsBad} loading={save.isPending}>
                  {t('profiles.saveDraft')}
                </Button>
                <Button variant="contained" startIcon={<VisibilityOutlined />} onClick={openPreview} disabled={save.isPending || yearsBad}>
                  {t('profiles.previewAndPublish')}
                </Button>
              </Stack>
            </Stack>
          </CardContent>
        </Card>
      )}

      <Dialog open={preview} onClose={() => setPreview(false)} maxWidth="sm" fullWidth>
        <DialogTitle>{t('profiles.previewTitle')}</DialogTitle>
        <DialogContent>
          <Alert severity="info" sx={{ mb: 2 }}>{t('profiles.previewDoctorHint')}</Alert>
          <ErrorAlert error={card.error ?? publish.error} />
          {card.data && <DoctorCard d={card.data} currency={clinic?.currency} onBook={() => {}} />}
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setPreview(false)}>{t('profiles.keepEditing')}</Button>
          <Button variant="contained" onClick={() => publish.mutate()} disabled={publish.isPending || !card.data} loading={publish.isPending}>{t('profiles.publish')}</Button>
        </DialogActions>
      </Dialog>
      <Snackbar open={!!done} autoHideDuration={4000} onClose={() => setDone(null)} message={done} />
    </Box>
  );
}
