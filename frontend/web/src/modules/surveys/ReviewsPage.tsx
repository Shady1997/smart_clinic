import { useState } from 'react';
import { Box, Button, Card, CardContent, Chip, FormControlLabel, Rating, Stack, Switch, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { surveysApi, type SurveyResponse } from './surveysApi';

/** Satisfaction surveys: average, NPS, every answer; approve good reviews (if the patient allowed) for the website. */
export function ReviewsPage() {
  const { t } = useTranslation();
  const { clinic } = useWorkspace();
  const [low, setLow] = useState(false);
  const stats = useQuery({ queryKey: ['survey-stats', clinic?.id], queryFn: surveysApi.stats, enabled: !!clinic });
  const list = useQuery({ queryKey: ['surveys', clinic?.id, low], queryFn: () => surveysApi.list(low), enabled: !!clinic });
  const s = stats.data;
  return (
    <Box sx={{ maxWidth: 1000 }}>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('reviews.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('reviews.intro')}</Typography>
      <ErrorAlert error={stats.error ?? list.error} />
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', mb: 2 }}>
        <Card><CardContent><Typography variant="body2" color="text.secondary">{t('reviews.average')}</Typography>
          <Stack direction="row" sx={{ alignItems: 'center', gap: 1 }}><Typography sx={{ fontSize: 26, fontWeight: 700 }}>{s?.averageRating.toFixed(1) ?? '—'}</Typography><Rating value={s?.averageRating ?? 0} precision={0.1} readOnly size="small" /></Stack></CardContent></Card>
        <Card><CardContent><Typography variant="body2" color="text.secondary">{t('reviews.nps')}</Typography><Typography sx={{ fontSize: 26, fontWeight: 700 }}>{s ? s.nps : '—'}</Typography>
          <Typography variant="body2" color="text.secondary">{t('reviews.npsHelp')}</Typography></CardContent></Card>
        <Card><CardContent><Typography variant="body2" color="text.secondary">{t('reviews.answered')}</Typography><Typography sx={{ fontSize: 26, fontWeight: 700 }}>{s?.answered ?? 0}</Typography></CardContent></Card>
        <Card><CardContent><Typography variant="body2" color="text.secondary">{t('reviews.onWebsite')}</Typography><Typography sx={{ fontSize: 26, fontWeight: 700 }}>{s?.published ?? 0}</Typography></CardContent></Card>
      </Box>
      <FormControlLabel control={<Switch checked={low} onChange={(e) => setLow(e.target.checked)} />} label={t('reviews.lowOnly')} sx={{ mb: 1 }} />
      <Stack spacing={1.5}>
        {list.isSuccess && list.data.length === 0 && <Typography color="text.secondary">{t('reviews.empty')}</Typography>}
        {list.data?.map((r) => <ReviewCard key={r.id} r={r} />)}
      </Stack>
    </Box>
  );
}

function ReviewCard({ r }: { r: SurveyResponse }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canModerate = useCan('CLINIC_SETTINGS_UPDATE');
  const [reply, setReply] = useState(r.clinicReply ?? '');
  const m = useMutation({ mutationFn: (publish: boolean) => surveysApi.moderate(r.id, publish, reply), onSuccess: () => { void qc.invalidateQueries({ queryKey: ['surveys'] }); void qc.invalidateQueries({ queryKey: ['survey-stats'] }); } });
  return (
    <Card sx={{ borderInlineStart: 4, borderColor: (r.rating ?? 5) <= 2 ? 'error.main' : (r.rating ?? 0) >= 4 ? 'success.main' : 'warning.main' }}>
      <CardContent>
        <Stack direction="row" sx={{ alignItems: 'center', gap: 1, flexWrap: 'wrap' }}>
          <Rating value={r.rating ?? 0} readOnly size="small" />
          <Typography sx={{ fontWeight: 600 }}>{r.patientName}</Typography>
          <Typography variant="body2" color="text.secondary">{r.doctorName} · {formatDateTime(r.submittedAt, i18n.language)}</Typography>
          {r.recommend != null && <Chip size="small" label={t('reviews.recommend', { n: r.recommend })} />}
          <Box sx={{ flex: 1 }} />
          {r.published && <Chip size="small" color="success" label={t('reviews.published')} />}
          {!r.allowPublish && <Chip size="small" variant="outlined" label={t('reviews.private')} />}
        </Stack>
        {r.comment && <Typography sx={{ mt: 1 }} dir="auto">{r.comment}</Typography>}
        <ErrorAlert error={m.error} />
        {canModerate && r.allowPublish && (
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} sx={{ mt: 1.5 }}>
            <TextField size="small" fullWidth label={t('reviews.reply')} value={reply} onChange={(e) => setReply(e.target.value)} />
            <Button variant={r.published ? 'outlined' : 'contained'} loading={m.isPending} onClick={() => m.mutate(!r.published)}>
              {r.published ? t('reviews.hide') : t('reviews.publish')}
            </Button>
          </Stack>
        )}
      </CardContent>
    </Card>
  );
}
