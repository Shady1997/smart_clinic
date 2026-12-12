import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, Divider, FormControlLabel, IconButton,
  InputAdornment, Snackbar, Stack, Switch, TextField, Tooltip, Typography,
} from '@mui/material';
import ContentCopy from '@mui/icons-material/ContentCopy';
import OpenInNew from '@mui/icons-material/OpenInNew';
import VisibilityOutlined from '@mui/icons-material/VisibilityOutlined';
import QrCode2 from '@mui/icons-material/QrCode2';
import QRCode from 'qrcode';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { api } from '@/services/api';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { SpecialtyMultiField } from '@/modules/specialty/SpecialtyField';
import type { Clinic, ClinicProfileContent, ClinicProfileView } from '@/types/api';
import { PublicClinicView } from './PublicClinicView';
import { ListField, PhotoPicker, PublishState } from './ProfileFields';
import { clinicPageUrl, profilesApi } from './profilesApi';

interface Form {
  tagline: string; about: string; phone: string; whatsapp: string; email: string; mapUrl: string; addressNote: string;
  workingHoursNote: string; specialtyCodes: string[]; services: string[]; facilities: string[]; insurance: string[];
}
const toForm = (c: ClinicProfileContent | undefined): Form => ({
  tagline: c?.tagline ?? '', about: c?.about ?? '', phone: c?.phone ?? '', whatsapp: c?.whatsapp ?? '', email: c?.email ?? '',
  mapUrl: c?.mapUrl ?? '', addressNote: c?.addressNote ?? '', workingHoursNote: c?.workingHoursNote ?? '',
  specialtyCodes: c?.specialtyCodes ?? [], services: c?.services ?? [], facilities: c?.facilities ?? [], insurance: c?.insurance ?? [],
});
const opt = (s: string) => s.trim() || undefined;
const toContent = (f: Form): ClinicProfileContent => ({
  tagline: opt(f.tagline), about: opt(f.about), phone: opt(f.phone), whatsapp: opt(f.whatsapp), email: opt(f.email),
  mapUrl: opt(f.mapUrl), addressNote: opt(f.addressNote), workingHoursNote: opt(f.workingHoursNote),
  specialtyCodes: f.specialtyCodes, services: f.services, facilities: f.facilities, insurance: f.insurance,
});
const PHONE = /^\+?[0-9 ()-]{6,20}$/;
const SLUG = /^[a-z0-9](?:[a-z0-9-]{1,38}[a-z0-9])$/;

/** The clinic's web page: details, logo and photo, web address and QR code; preview as patients see it, then publish. */
export function ClinicPageEditor() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic, organization } = useWorkspace();
  const canEdit = useCan('CLINIC_SETTINGS_UPDATE');
  const profile = useQuery({ queryKey: ['clinic-profile', clinic?.id], queryFn: profilesApi.clinic, enabled: canEdit && !!clinic });
  const [form, setForm] = useState<Form | null>(null);
  const [slug, setSlug] = useState('');
  const [preview, setPreview] = useState(false);
  const [qr, setQr] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);
  useEffect(() => { setForm(null); }, [clinic?.id]);
  useEffect(() => {
    if (profile.data && !form) { setForm(toForm(profile.data.draft)); setSlug(profile.data.slug ?? ''); }
  }, [profile.data, form]);

  const store = (v: ClinicProfileView) => qc.setQueryData(['clinic-profile', clinic?.id], v);
  const save = useMutation({ mutationFn: () => profilesApi.saveClinic(toContent(form!)), onSuccess: store });
  const saveSlug = useMutation({ mutationFn: () => profilesApi.slug(slug.trim().toLowerCase()), onSuccess: (v) => { store(v); setDone(t('clinicPage.slugSaved')); } });
  const image = useMutation({ mutationFn: (x: { kind: 'logo' | 'cover'; file: File }) => profilesApi.clinicImage(x.kind, x.file), onSuccess: store });
  const removeImage = useMutation({ mutationFn: (kind: 'logo' | 'cover') => profilesApi.removeClinicImage(kind), onSuccess: store });
  const page = useQuery({ queryKey: ['clinic-preview', clinic?.id], queryFn: profilesApi.previewClinic, enabled: preview });
  const publish = useMutation({
    mutationFn: profilesApi.publishClinic,
    onSuccess: (v) => { store(v); setPreview(false); setDone(t('profiles.publishedNow')); void qc.invalidateQueries({ queryKey: ['workspaces'] }); },
  });
  const visibility = useMutation({
    mutationFn: (listed: boolean) => api<Clinic>({ method: 'PATCH', url: `/clinics/${clinic!.id}/visibility`, data: { listed } }),
    onSuccess: async () => { await qc.invalidateQueries({ queryKey: ['workspaces'] }); await profile.refetch(); },
  });
  const whatsapp = useMutation({
    mutationFn: (enabled: boolean) => api<Clinic>({ method: 'PATCH', url: `/clinics/${clinic!.id}/whatsapp`, data: { enabled } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['workspaces'] }),
  });

  if (!canEdit) return <Alert severity="info">{t('clinicPage.noAccess')}</Alert>;
  const v = profile.data;
  const set = (patch: Partial<Form>) => setForm((f) => f && { ...f, ...patch });
  const url = v?.slug ? clinicPageUrl(v.slug) : '';
  const phoneBad = !!form?.phone.trim() && !PHONE.test(form.phone.trim());
  const waBad = !!form?.whatsapp.trim() && !PHONE.test(form.whatsapp.trim());
  const mapBad = !!form?.mapUrl.trim() && !form.mapUrl.trim().startsWith('https://');
  const slugBad = !!slug && !SLUG.test(slug.trim().toLowerCase());
  const invalid = phoneBad || waBad || mapBad;

  const openPreview = async () => {
    await save.mutateAsync();
    await qc.invalidateQueries({ queryKey: ['clinic-preview'] });
    setPreview(true);
  };
  const showQr = async () => setQr(await QRCode.toDataURL(url, { margin: 1, width: 360, errorCorrectionLevel: 'M' }));
  const copy = async () => { try { await navigator.clipboard.writeText(url); setDone(t('publicPage.linkCopied')); } catch { /* not allowed */ } };

  return (
    <Box sx={{ maxWidth: 900 }}>
      <Box sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('clinicPage.title', { clinic: clinic?.name ?? '' })}</Typography>
        {v && <PublishState published={!!v.published} changed={v.unpublishedChanges} />}
      </Box>
      <Typography color="text.secondary" sx={{ mb: 3 }}>{t('clinicPage.intro')}</Typography>
      <ErrorAlert error={profile.error ?? save.error ?? image.error ?? removeImage.error ?? visibility.error ?? whatsapp.error}
        onRetry={profile.error ? () => profile.refetch() : undefined} />
      {v?.publishedAt && <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>{t('profiles.lastPublished', { when: formatDateTime(v.publishedAt, i18n.language) })}</Typography>}

      {v && form && (
        <Stack spacing={2}>
          <Card>
            <CardContent>
              <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('clinicPage.addressAndVisibility')}</Typography>
              <Stack spacing={2}>
                <FormControlLabel label={v.listed ? t('clinics.visible') : t('clinics.hidden')}
                  control={<Switch checked={v.listed} disabled={visibility.isPending} onChange={(e) => visibility.mutate(e.target.checked)} />} />
                <Typography variant="body2" color="text.secondary" sx={{ mt: -1.5 }}>{t('clinics.visibleHint')}</Typography>
                <Box sx={{ display: 'flex', gap: 1, alignItems: 'flex-start', flexWrap: 'wrap' }}>
                  <TextField label={t('clinicPage.slug')} value={slug} onChange={(e) => setSlug(e.target.value.toLowerCase())} sx={{ flex: 1, minWidth: 260 }}
                    error={slugBad} helperText={slugBad ? t('clinicPage.slugRules') : t('clinicPage.slugHint')}
                    slotProps={{ htmlInput: { dir: 'ltr', maxLength: 40 }, input: { startAdornment: <InputAdornment position="start"><bdi dir="ltr">{window.location.host}/c/</bdi></InputAdornment> } }} />
                  <Button variant="outlined" sx={{ mt: 1 }} disabled={slugBad || !slug || slug === v.slug || saveSlug.isPending} loading={saveSlug.isPending} onClick={() => saveSlug.mutate()}>{t('common.save')}</Button>
                </Box>
                <ErrorAlert error={saveSlug.error} />
                {url && (
                  <Stack direction="row" sx={{ gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                    <Typography variant="body2" sx={{ wordBreak: 'break-all' }}><bdi dir="ltr">{url}</bdi></Typography>
                    <Tooltip title={t('clinicPage.copy')}><IconButton size="small" onClick={copy} aria-label={t('clinicPage.copy')}><ContentCopy fontSize="small" /></IconButton></Tooltip>
                    <Tooltip title={t('clinicPage.qr')}><IconButton size="small" onClick={showQr} aria-label={t('clinicPage.qr')}><QrCode2 fontSize="small" /></IconButton></Tooltip>
                    <Button size="small" endIcon={<OpenInNew fontSize="small" />} href={url} target="_blank" rel="noopener">{t('clinicPage.open')}</Button>
                  </Stack>
                )}
                {!v.published && <Alert severity="info">{t('clinicPage.notPublishedYet')}</Alert>}
                <Divider />
                <FormControlLabel label={t('clinicPage.whatsappReminders')}
                  control={<Switch checked={!!clinic?.whatsappReminders} disabled={whatsapp.isPending} onChange={(e) => whatsapp.mutate(e.target.checked)} />} />
                <Typography variant="body2" color="text.secondary" sx={{ mt: -1.5 }}>{t('clinicPage.whatsappRemindersHint')}</Typography>
              </Stack>
            </CardContent>
          </Card>

          <Card>
            <CardContent>
              <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('clinicPage.photos')}</Typography>
              <Stack spacing={2}>
                <PhotoPicker label={t('clinicPage.logo')} url={v.draftLogoUrl} busy={image.isPending || removeImage.isPending}
                  fallback={v.clinicName.trim().charAt(0)} onPick={(file) => image.mutate({ kind: 'logo', file })} onRemove={() => removeImage.mutate('logo')} />
                <PhotoPicker label={t('clinicPage.cover')} url={v.draftCoverUrl} busy={image.isPending || removeImage.isPending}
                  onPick={(file) => image.mutate({ kind: 'cover', file })} onRemove={() => removeImage.mutate('cover')} />
              </Stack>
            </CardContent>
          </Card>

          <Card>
            <CardContent>
              <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('clinicPage.details')}</Typography>
              <Stack spacing={2}>
                <TextField label={t('clinicPage.tagline')} value={form.tagline} onChange={(e) => set({ tagline: e.target.value })}
                  helperText={t('clinicPage.taglineHint')} slotProps={{ htmlInput: { maxLength: 160 } }} />
                <TextField label={t('clinicPage.about')} value={form.about} onChange={(e) => set({ about: e.target.value })} multiline minRows={4}
                  helperText={`${form.about.length}/4000`} slotProps={{ htmlInput: { maxLength: 4000 } }} />
                <SpecialtyMultiField label={t('clinicPage.specialties')} value={form.specialtyCodes} onChange={(x) => set({ specialtyCodes: x })}
                  helperText={t('clinicPage.specialtiesHint')} />
                <ListField label={t('clinicPage.services')} value={form.services} onChange={(x) => set({ services: x })} max={40} />
                <ListField label={t('clinicPage.facilities')} value={form.facilities} onChange={(x) => set({ facilities: x })} max={20}
                  suggestions={t('clinicPage.facilitySuggestions').split('|')} />
                <ListField label={t('clinicPage.insurance')} value={form.insurance} onChange={(x) => set({ insurance: x })} />
              </Stack>
            </CardContent>
          </Card>

          <Card>
            <CardContent>
              <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('clinicPage.contact')}</Typography>
              <Stack spacing={2}>
                <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 1.5 }}>
                  <TextField label={t('clinicPage.phone')} value={form.phone} onChange={(e) => set({ phone: e.target.value })} error={phoneBad}
                    helperText={phoneBad ? t('clinicPage.phoneBad') : t('clinicPage.phoneHint')} slotProps={{ htmlInput: { dir: 'ltr', inputMode: 'tel' } }} />
                  <TextField label={t('clinicPage.whatsapp')} value={form.whatsapp} onChange={(e) => set({ whatsapp: e.target.value })} error={waBad}
                    helperText={waBad ? t('clinicPage.phoneBad') : t('clinicPage.whatsappHint')} slotProps={{ htmlInput: { dir: 'ltr', inputMode: 'tel' } }} />
                </Box>
                <TextField label={t('clinicPage.email')} value={form.email} onChange={(e) => set({ email: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr' } }} />
                <TextField label={t('clinicPage.mapUrl')} value={form.mapUrl} onChange={(e) => set({ mapUrl: e.target.value })} error={mapBad}
                  helperText={mapBad ? t('clinicPage.mapBad') : t('clinicPage.mapHint')} slotProps={{ htmlInput: { dir: 'ltr' } }} />
                <TextField label={t('clinicPage.addressNote')} value={form.addressNote} onChange={(e) => set({ addressNote: e.target.value })}
                  helperText={t('clinicPage.addressNoteHint')} slotProps={{ htmlInput: { maxLength: 300 } }} />
                <TextField label={t('clinicPage.hoursNote')} value={form.workingHoursNote} onChange={(e) => set({ workingHoursNote: e.target.value })}
                  helperText={t('clinicPage.hoursNoteHint')} slotProps={{ htmlInput: { maxLength: 300 } }} />
              </Stack>
            </CardContent>
          </Card>

          <Stack direction="row" sx={{ justifyContent: 'flex-end', gap: 1, flexWrap: 'wrap', position: 'sticky', bottom: 0, bgcolor: 'background.default', py: 1.5 }}>
            <Button onClick={() => save.mutate(undefined, { onSuccess: () => setDone(t('profiles.draftSaved')) })} disabled={save.isPending || invalid} loading={save.isPending}>{t('profiles.saveDraft')}</Button>
            <Button variant="contained" startIcon={<VisibilityOutlined />} onClick={openPreview} disabled={save.isPending || invalid}>{t('profiles.previewAndPublish')}</Button>
          </Stack>
        </Stack>
      )}

      <Dialog open={preview} onClose={() => setPreview(false)} maxWidth="lg" fullWidth scroll="paper">
        <DialogTitle>{t('profiles.previewTitle')}</DialogTitle>
        <DialogContent dividers>
          <Alert severity="info" sx={{ mb: 2 }}>{t('clinicPage.previewHint')}</Alert>
          {!v?.listed && <Alert severity="warning" sx={{ mb: 2 }}>{t('clinicPage.hiddenWarning')}</Alert>}
          <ErrorAlert error={page.error ?? publish.error} />
          {page.data && <PublicClinicView page={page.data} onBook={() => {}} countryCode={organization?.countryCode} />}
        </DialogContent>
        <DialogActions sx={{ px: 3, py: 2 }}>
          <Button onClick={() => setPreview(false)}>{t('profiles.keepEditing')}</Button>
          <Button variant="contained" onClick={() => publish.mutate()} disabled={publish.isPending || !page.data} loading={publish.isPending}>{t('profiles.publish')}</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!qr} onClose={() => setQr(null)}>
        <DialogTitle>{t('clinicPage.qrTitle')}</DialogTitle>
        <DialogContent sx={{ textAlign: 'center' }}>
          {qr && <img src={qr} alt={t('clinicPage.qr')} width={300} height={300} />}
          <Typography variant="body2" color="text.secondary">{t('clinicPage.qrHint')}</Typography>
        </DialogContent>
        <DialogActions>
          {qr && <Button href={qr} download={`clinic-${v?.slug ?? 'page'}-qr.png`}>{t('clinicPage.downloadQr')}</Button>}
          <Button onClick={() => setQr(null)}>{t('common.close')}</Button>
        </DialogActions>
      </Dialog>
      <Snackbar open={!!done} autoHideDuration={4000} onClose={() => setDone(null)} message={done} />
    </Box>
  );
}
