import { useState } from 'react';
import { useParams } from 'react-router-dom';
import { Alert, Box, Button, Card, CardContent, Checkbox, FormControlLabel, Rating, Stack, TextField, ToggleButton, ToggleButtonGroup, Typography } from '@mui/material';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { LanguageToggle } from '@/components/LanguageToggle';
import { surveysApi } from './surveysApi';

/** The one-minute survey after a visit: stars, would you recommend us (0–10), a comment, and permission to publish. */
export function PublicSurveyPage() {
  const { token = '' } = useParams();
  const { t } = useTranslation();
  const q = useQuery({ queryKey: ['public-survey', token], queryFn: () => surveysApi.open(token), retry: false });
  const [rating, setRating] = useState<number | null>(null);
  const [recommend, setRecommend] = useState<number | null>(null);
  const [comment, setComment] = useState('');
  const [allow, setAllow] = useState(false);
  const m = useMutation({ mutationFn: () => surveysApi.answer(token, { rating: rating!, recommend: recommend ?? undefined, comment: comment || undefined, allowPublish: allow }) });
  if (q.isLoading) return <FullPageSpinner />;
  return (
    <Box sx={{ maxWidth: 560, mx: 'auto', px: 2, py: 4 }}>
      <Box sx={{ display: 'flex', justifyContent: 'flex-end' }}><LanguageToggle color="primary" /></Box>
      <ErrorAlert error={q.error} />
      {q.data && (
        <Card><CardContent>
          <Typography variant="h3" component="h1">{q.data.clinicName}</Typography>
          {m.isSuccess || q.data.answered ? <Alert severity="success" sx={{ mt: 2 }}>{t('survey.thanks')}</Alert> : (
            <Stack spacing={2.5} sx={{ mt: 2 }} component="form" onSubmit={(e) => { e.preventDefault(); m.mutate(); }}>
              <Typography>{t('survey.question', { name: q.data.patientFirstName ?? '', doctor: q.data.doctorName ?? '' })}</Typography>
              <Rating size="large" value={rating} onChange={(_, v) => setRating(v)} sx={{ fontSize: 44 }} />
              <Box>
                <Typography sx={{ mb: 1 }}>{t('survey.recommend')}</Typography>
                <ToggleButtonGroup exclusive size="small" value={recommend} onChange={(_, v) => setRecommend(v)} sx={{ flexWrap: 'wrap' }}>
                  {Array.from({ length: 11 }, (_, i) => <ToggleButton key={i} value={i} sx={{ minWidth: 36 }}>{i}</ToggleButton>)}
                </ToggleButtonGroup>
              </Box>
              <TextField label={t('survey.comment')} value={comment} onChange={(e) => setComment(e.target.value)} multiline minRows={3} />
              <FormControlLabel control={<Checkbox checked={allow} onChange={(e) => setAllow(e.target.checked)} />} label={t('survey.allow')} />
              <ErrorAlert error={m.error} />
              <Button type="submit" variant="contained" size="large" disabled={!rating} loading={m.isPending}>{t('survey.send')}</Button>
            </Stack>
          )}
        </CardContent></Card>
      )}
    </Box>
  );
}
