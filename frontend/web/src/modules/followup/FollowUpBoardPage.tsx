import { useEffect, useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router-dom';
import {
  Badge, Box, Button, Chip, FormControlLabel, List, ListItemButton, Paper, Stack, Switch, TextField, Typography, useMediaQuery, useTheme,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { useCan } from '@/permissions/Can';
import type { FollowUpEscalation, FollowUpView } from '@/types/api';
import { followUpApi } from './followUpApi';
import { Conversation } from './Conversation';
import { useRememberedToggle } from '@/services/useRememberedToggle';
import { StartFollowUpDialog } from './StartFollowUpDialog';

export function FollowUpBoardPage() {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const wide = useMediaQuery(theme.breakpoints.up('md'));
  const { clinic } = useWorkspace();
  const [params, setParams] = useSearchParams();
  const selected = params.get('plan');
  const [finished, setFinished] = useRememberedToggle('followups.showFinished');
  const canStart = useCan('FOLLOWUP_MANAGE');
  const [starting, setStarting] = useState(false);
  const q = useQuery({ queryKey: ['followup', 'board', clinic?.id, finished], queryFn: () => followUpApi.list(finished), enabled: !!clinic, refetchInterval: 60_000 });
  return (
    <>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, mb: 2, flexWrap: 'wrap' }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('followup.title')}</Typography>
        <FormControlLabel label={t('followup.showFinished')} control={<Switch checked={finished} onChange={(e) => setFinished(e.target.checked)} />} />
        {canStart && <Button variant="contained" onClick={() => setStarting(true)}>{t('followup.startNew')}</Button>}
      </Box>
      <StartFollowUpDialog open={starting} onClose={() => setStarting(false)} />
      <ErrorAlert error={q.error} />
      <Box sx={{ display: 'grid', gridTemplateColumns: wide ? '340px 1fr' : '1fr', gap: 2, alignItems: 'start' }}>
        {(wide || !selected) && (
          <Paper variant="outlined" sx={{ borderRadius: 2.5, overflow: 'hidden' }}>
            {q.isSuccess && q.data.length === 0 && (
              <Box sx={{ p: 3 }}>
                <Typography sx={{ fontWeight: 600 }}>{t('followup.none')}</Typography>
                <Typography color="text.secondary" variant="body2" sx={{ mt: 1 }}>{t('followup.howItWorks')}</Typography>
                {canStart && <Button sx={{ mt: 1.5 }} variant="outlined" onClick={() => setStarting(true)}>{t('followup.startNew')}</Button>}
              </Box>
            )}
            <List disablePadding>
              {(q.data ?? []).map((p) => (
                <ListItemButton key={p.id} selected={p.id === selected} divider onClick={() => setParams({ plan: p.id })} sx={{ gap: 1, alignItems: 'flex-start' }}>
                  <Box sx={{ flex: 1, minWidth: 0 }}>
                    <Typography sx={{ fontWeight: p.unreadForDoctor ? 700 : 500 }} noWrap>{p.patientName}</Typography>
                    <Typography variant="body2" color="text.secondary">
                      {t('followup.checkInsSummary', { done: p.checkIns.filter((c) => c.status === 'ANSWERED').length, total: p.checkIns.length })}
                      {p.lastActivityAt && ` · ${formatDateTime(p.lastActivityAt, i18n.language)}`}
                    </Typography>
                  </Box>
                  {p.status !== 'ACTIVE' && <Chip size="small" label={t(`followup.status.${p.status}`)} />}
                  {p.openEscalations > 0 && <Badge badgeContent={p.openEscalations} color="error" sx={{ mt: 1.5, mx: 1 }} />}
                </ListItemButton>
              ))}
            </List>
          </Paper>
        )}
        {selected ? <PlanPane key={selected} id={selected} onBack={wide ? undefined : () => setParams({})} /> : wide && (
          <Paper variant="outlined" sx={{ borderRadius: 2.5, p: 4, color: 'text.secondary' }}>{q.data?.length ? t('followup.pick') : t('followup.pickEmpty')}</Paper>
        )}
      </Box>
    </>
  );
}

function PlanPane({ id, onBack }: { id: string; onBack?: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const canManage = useCan('FOLLOWUP_MANAGE');
  const q = useQuery({ queryKey: ['followup', 'plan', id], queryFn: () => followUpApi.get(id), refetchInterval: 60_000 });
  const [text, setText] = useState('');
  const set = (v: FollowUpView) => { qc.setQueryData(['followup', 'plan', id], v); void qc.invalidateQueries({ queryKey: ['followup', 'board'] }); };
  const reply = useMutation({ mutationFn: () => followUpApi.reply(id, text), onSuccess: (v) => { setText(''); set(v); } });
  const end = useMutation({ mutationFn: () => followUpApi.end(id), onSuccess: set });
  useEffect(() => { if (q.data?.plan.unreadForDoctor) void followUpApi.read(id).then(() => qc.invalidateQueries({ queryKey: ['followup', 'board'] })); }, [q.data?.plan.unreadForDoctor, id, qc]);
  const v = q.data;
  if (!v) return <ErrorAlert error={q.error} />;
  const p = v.plan;
  const open = v.escalations.filter((e) => e.status !== 'RESOLVED');
  return (
    <Paper variant="outlined" sx={{ borderRadius: 2.5, p: 2 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, flexWrap: 'wrap', mb: 1.5 }}>
        {onBack && <Button onClick={onBack}>{t('common.back')}</Button>}
        <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{p.patientName}</Typography>
        <Button size="small" component={RouterLink} to={`/patients/${p.patientId}/visits/${p.visitId}`}>{t('followup.openVisit')}</Button>
        {canManage && p.status === 'ACTIVE' && <Button size="small" color="error" onClick={() => end.mutate()}>{t('followup.end')}</Button>}
      </Box>
      <ErrorAlert error={reply.error ?? end.error} />
      {open.length > 0 && (
        <Stack spacing={1} sx={{ mb: 2 }}>
          {open.map((e) => <EscalationRow key={e.id} planId={id} e={e} onChanged={set} canManage={canManage} />)}
        </Stack>
      )}
      {p.outcomeSummary && <Typography sx={{ mb: 2 }} color="text.secondary">{t('followup.outcome')}: {p.outcomeSummary}</Typography>}
      <Box component="details" sx={{ mb: 2 }}>
        <Typography component="summary" sx={{ cursor: 'pointer', fontWeight: 600 }}>{t('followup.instructionsGiven')}</Typography>
        <Box component="ol" sx={{ mt: 1 }}>{p.instructionItems.map((x, i) => <li key={i} dir="auto">{x}</li>)}</Box>
      </Box>
      <Conversation view={v} as="doctor" />
      {canManage && p.status === 'ACTIVE' && (
        <Box sx={{ display: 'flex', gap: 1, mt: 2 }}>
          <TextField slotProps={{ htmlInput: { dir: 'auto' } }} placeholder={t('followup.replyPh')} value={text} onChange={(e) => setText(e.target.value)} multiline maxRows={4} />
          <Button variant="contained" disabled={!text.trim() || reply.isPending} loading={reply.isPending} onClick={() => reply.mutate()}>{t('chat.send')}</Button>
        </Box>
      )}
    </Paper>
  );
}

function EscalationRow({ planId, e, onChanged, canManage }: { planId: string; e: FollowUpEscalation; onChanged: (v: FollowUpView) => void; canManage: boolean }) {
  const { t, i18n } = useTranslation();
  const [note, setNote] = useState('');
  const m = useMutation({ mutationFn: (resolve: boolean) => followUpApi.escalation(planId, e.id, resolve, note), onSuccess: onChanged });
  return (
    <Box sx={{ p: 1.5, borderRadius: 2, border: 1, borderColor: e.level === 'URGENT' ? 'error.main' : 'warning.main', bgcolor: e.level === 'URGENT' ? 'error.main' : 'transparent',
      color: e.level === 'URGENT' ? 'error.contrastText' : 'text.primary' }}>
      <Typography sx={{ fontWeight: 700 }}>{t(`followup.reason.${e.reason}`)} · {t(`followup.level.${e.level}`)}
        {e.status === 'ACKNOWLEDGED' && ` · ${t('followup.acknowledged')}`}</Typography>
      {e.signs && e.signs.length > 0 && <Typography>{e.signs.map((x) => t(`followup.signs.${x}`, { defaultValue: x })).join('، ')}</Typography>}
      {e.detail && e.reason !== 'RED_FLAG' && <Typography variant="body2" dir="auto">{e.detail}</Typography>}
      <Typography variant="caption" sx={{ opacity: 0.85 }}>{formatDateTime(e.createdAt, i18n.language)}</Typography>
      {canManage && (
        <Box sx={{ display: 'flex', gap: 1, mt: 1, flexWrap: 'wrap', alignItems: 'center' }}>
          <TextField size="small" placeholder={t('followup.notePh')} value={note} onChange={(x) => setNote(x.target.value)} fullWidth={false}
            sx={{ minWidth: 220, bgcolor: 'background.paper', borderRadius: 1 }} />
          {e.status === 'OPEN' && <Button size="small" variant="contained" color="inherit" sx={{ color: 'text.primary' }} onClick={() => m.mutate(false)}>{t('followup.acknowledge')}</Button>}
          <Button size="small" variant="contained" color="inherit" sx={{ color: 'text.primary' }} onClick={() => m.mutate(true)}>{t('followup.resolve')}</Button>
        </Box>
      )}
    </Box>
  );
}
