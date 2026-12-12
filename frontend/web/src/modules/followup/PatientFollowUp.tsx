import { useEffect, useState } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';
import { Alert, Badge, Box, Button, Card, CardContent, Chip, List, ListItemButton, ListItemText, Paper, Stack, TextField, Typography } from '@mui/material';
import ArrowBack from '@mui/icons-material/ArrowBack';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { EmergencyBanner } from '@/modules/chat/EmergencyBanner';
import { SpecialtyFields } from '@/modules/specialty/SpecialtyFields';
import type { FollowUpView } from '@/types/api';
import { followUpApi } from './followUpApi';
import { Conversation } from './Conversation';

export function MyFollowUps() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const q = useQuery({ queryKey: ['followup', 'mine'], queryFn: followUpApi.mine });
  if (!q.data?.length) return null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('followup.myTitle')}</Typography>
        <List disablePadding>
          {q.data.map((p) => {
            const due = p.checkIns.some((c) => c.status === 'DUE');
            return (
              <ListItemButton key={p.id} onClick={() => navigate(`/me/follow-ups/${p.id}`)} sx={{ borderRadius: 2, gap: 1 }}>
                <ListItemText primary={`${p.doctorName ?? ''} · ${p.clinicName ?? ''}`}
                  secondary={`${t(`followup.status.${p.status}`)} · ${t('followup.until', { date: formatDate(p.endsAt, i18n.language) })}`} />
                {due && p.status === 'ACTIVE' && <Chip size="small" color="primary" label={t('followup.checkInDue')} />}
                {p.unreadForPatient > 0 && <Badge badgeContent={p.unreadForPatient} color="error" sx={{ mx: 1 }} />}
              </ListItemButton>
            );
          })}
        </List>
      </CardContent>
    </Card>
  );
}

export function PatientFollowUpPage() {
  const { id = '' } = useParams();
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['followup', 'mine', id], queryFn: () => followUpApi.mineOne(id) });
  const set = (v: FollowUpView) => { qc.setQueryData(['followup', 'mine', id], v); void qc.invalidateQueries({ queryKey: ['followup', 'mine'] }); };
  const [answers, setAnswers] = useState<Record<string, unknown>>({});
  const [note, setNote] = useState('');
  const [question, setQuestion] = useState('');
  const v = q.data;
  const due = v?.plan.checkIns.find((c) => c.status === 'DUE' || c.status === 'MISSED');
  const submit = useMutation({ mutationFn: () => followUpApi.checkIn(id, due!.id, answers, note || undefined), onSuccess: (x) => { setAnswers({}); setNote(''); set(x); } });
  const ask = useMutation({ mutationFn: () => followUpApi.ask(id, question), onSuccess: (x) => { setQuestion(''); set(x); } });
  useEffect(() => { if (v?.plan.unreadForPatient) void followUpApi.myRead(id); }, [v?.plan.unreadForPatient, id]);
  if (!v) return <Box sx={{ p: 3 }}><ErrorAlert error={q.error} /></Box>;
  const p = v.plan;
  const fieldErrors = submit.error instanceof ApiError && submit.error.code === 'SPECIALTY_VALUES_INVALID'
    ? ((submit.error.details as { fields?: string[] })?.fields ?? []) : [];
  return (
    <Box sx={{ maxWidth: 760, mx: 'auto', px: 2, py: 3 }}>
      <Button component={RouterLink} to="/me" startIcon={<ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />} sx={{ mb: 1 }}>{t('common.back')}</Button>
      <Typography variant="h2" component="h1">{t('followup.withDoctor', { doctor: p.doctorName })}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{p.clinicName} · {t(`followup.status.${p.status}`)}</Typography>
      <Box sx={{ mb: 2 }}><EmergencyBanner number={p.emergencyNumber} /></Box>

      {p.status === 'ACTIVE' && due && (
        <Card sx={{ mb: 2, borderColor: 'primary.main' }} variant="outlined">
          <CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('followup.checkInN', { n: due.number })}</Typography>
            <ErrorAlert error={fieldErrors.length ? null : submit.error} />
            <SpecialtyFields template={v.form} values={answers} editing onChange={setAnswers} errors={fieldErrors} requiredHint={t('followup.required')} />
            <TextField slotProps={{ htmlInput: { dir: 'auto' } }} sx={{ mt: 2 }} label={t('followup.anythingElse')} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2} />
            <Button sx={{ mt: 1.5 }} variant="contained" disabled={submit.isPending} loading={submit.isPending} onClick={() => submit.mutate()}>{t('followup.send')}</Button>
          </CardContent>
        </Card>
      )}

      <Card sx={{ mb: 2 }}>
        <CardContent>
          <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('followup.yourInstructions')}</Typography>
          <Box component="ol" sx={{ m: 0 }}>{p.instructionItems.map((x, i) => <li key={i} dir="auto">{x}</li>)}</Box>
        </CardContent>
      </Card>

      <Paper variant="outlined" sx={{ p: 2, borderRadius: 2.5 }}>
        <Conversation view={v} as="patient" />
        {p.status === 'ACTIVE' && (
          <Stack spacing={1} sx={{ mt: 2 }}>
            <ErrorAlert error={ask.error} />
            <Box sx={{ display: 'flex', gap: 1 }}>
              <TextField slotProps={{ htmlInput: { dir: 'auto', maxLength: 1000 } }} placeholder={t('followup.askPh')} value={question} onChange={(e) => setQuestion(e.target.value)} multiline maxRows={4} />
              <Button variant="contained" disabled={!question.trim() || ask.isPending} loading={ask.isPending} onClick={() => ask.mutate()}>{t('followup.ask')}</Button>
            </Box>
            <Typography variant="caption" color="text.secondary">{t('followup.askNote')}</Typography>
          </Stack>
        )}
        {p.status !== 'ACTIVE' && <Alert severity="info" sx={{ mt: 2 }}>{t('followup.endedNote')}</Alert>}
      </Paper>
    </Box>
  );
}
