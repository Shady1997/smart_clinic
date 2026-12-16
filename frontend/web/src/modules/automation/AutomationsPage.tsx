import { useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, FormGroup, IconButton,
  MenuItem, Stack, Switch, Tab, Tabs, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { CHANNELS, TRIGGERS, automationApi, type Action, type Channel, type Rule, type Step, type Trigger } from './automationApi';

/** Automations: "when X happens → wait → message / task / survey / label", with an activity log and pause. */
export function AutomationsPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const [tab, setTab] = useState<'rules' | 'log'>('rules');
  const [editing, setEditing] = useState<Rule | 'new' | null>(null);
  const rules = useQuery({ queryKey: ['automations', clinic?.id], queryFn: automationApi.list, enabled: !!clinic });
  const runs = useQuery({ queryKey: ['automation-runs', clinic?.id], queryFn: () => automationApi.runs(), enabled: !!clinic && tab === 'log', refetchInterval: 15_000 });
  const refresh = () => void qc.invalidateQueries({ queryKey: ['automations'] });
  const toggle = useMutation({ mutationFn: (r: Rule) => automationApi.active(r.id, !r.active), onSuccess: refresh });
  const recommended = useMutation({ mutationFn: () => automationApi.recommended(i18n.language), onSuccess: refresh });
  const delay = (m: number) => (m === 0 ? t('automation.now') : m % 1440 === 0 ? t('automation.afterDays', { n: m / 1440 }) : m % 60 === 0 ? t('automation.afterHours', { n: m / 60 }) : t('automation.afterMinutes', { n: m }));
  return (
    <Box sx={{ maxWidth: 1000 }}>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 1, gap: 1, flexWrap: 'wrap' }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('automation.title')}</Typography>
        <Button onClick={() => recommended.mutate()} loading={recommended.isPending}>{t('automation.addRecommended')}</Button>
        <Button variant="contained" startIcon={<Add />} onClick={() => setEditing('new')}>{t('automation.new')}</Button>
      </Stack>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('automation.intro')}</Typography>
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }}>
        <Tab value="rules" label={t('automation.rules')} /><Tab value="log" label={t('automation.log')} />
      </Tabs>
      <ErrorAlert error={rules.error ?? toggle.error ?? recommended.error ?? runs.error} />
      {tab === 'rules' && (
        <Stack spacing={1.5}>
          {rules.isSuccess && rules.data.length === 0 && <Alert severity="info">{t('automation.empty')}</Alert>}
          {rules.data?.map((r) => (
            <Card key={r.id}><CardContent>
              <Stack direction="row" sx={{ alignItems: 'center', gap: 1, flexWrap: 'wrap' }}>
                <Typography variant="h6" component="h2" sx={{ flex: 1 }}>{r.name}</Typography>
                <FormControlLabel control={<Switch checked={r.active} onChange={() => toggle.mutate(r)} />} label={r.active ? t('automation.on') : t('automation.paused')} />
                <Button size="small" onClick={() => setEditing(r)}>{t('common.edit')}</Button>
              </Stack>
              <Typography color="text.secondary">
                {t('automation.when')} {t(`automation.trigger.${r.trigger}`, { days: r.days ?? '' })}{r.tag && <> · {t('automation.onlyTag', { tag: r.tag })}</>}
              </Typography>
              <Stack direction="row" sx={{ gap: 0.75, flexWrap: 'wrap', mt: 1 }}>
                {r.steps.map((s, i) => <Chip key={i} size="small" label={`${delay(s.delayMinutes)} → ${t(`automation.action.${s.action}`)}`} />)}
              </Stack>
              <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                {t('automation.ran', { count: r.runs })}{r.lastRunAt && <> · {formatDateTime(r.lastRunAt, i18n.language)}</>}
              </Typography>
            </CardContent></Card>
          ))}
        </Stack>
      )}
      {tab === 'log' && (
        <Card sx={{ overflowX: 'auto' }}>
          <Table size="small">
            <TableHead><TableRow><TableCell>{t('automation.time')}</TableCell><TableCell>{t('automation.rule')}</TableCell><TableCell>{t('automation.patient')}</TableCell><TableCell>{t('automation.step')}</TableCell><TableCell>{t('automation.status')}</TableCell><TableCell>{t('automation.result')}</TableCell></TableRow></TableHead>
            <TableBody>
              {runs.data?.length === 0 && <TableRow><TableCell colSpan={6}>{t('automation.noRuns')}</TableCell></TableRow>}
              {runs.data?.map((r) => (
                <TableRow key={r.id}>
                  <TableCell>{formatDateTime(r.doneAt ?? r.runAt, i18n.language)}</TableCell><TableCell>{r.ruleName}</TableCell><TableCell>{r.patientName}</TableCell>
                  <TableCell>{t(`automation.action.${r.action}`)}</TableCell>
                  <TableCell><Chip size="small" color={r.status === 'DONE' ? 'success' : r.status === 'FAILED' ? 'error' : r.status === 'SKIPPED' ? 'default' : 'info'} label={t(`automation.runStatus.${r.status}`)} /></TableCell>
                  <TableCell><Typography variant="body2">{r.result}</Typography></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
      {editing && <RuleDialog rule={editing === 'new' ? null : editing} onClose={() => setEditing(null)} />}
    </Box>
  );
}

const UNITS = [{ k: 'm', f: 1 }, { k: 'h', f: 60 }, { k: 'd', f: 1440 }] as const;

function RuleDialog({ rule, onClose }: { rule: Rule | null; onClose: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const [name, setName] = useState(rule?.name ?? '');
  const [trigger, setTrigger] = useState<Trigger>(rule?.trigger ?? 'APPOINTMENT_NO_SHOW');
  const [days, setDays] = useState(String(rule?.days ?? 3));
  const [tag, setTag] = useState(rule?.tag ?? '');
  const [steps, setSteps] = useState<Step[]>(rule?.steps ?? [{ delayMinutes: 0, action: 'SEND_MESSAGE', channels: ['IN_APP', 'WHATSAPP'], text: '' }]);
  const save = useMutation({
    mutationFn: () => {
      const body = { name, trigger, active: rule?.active ?? false, days: trigger === 'INVOICE_OVERDUE' || trigger === 'NO_VISIT_FOR_DAYS' ? Number(days) : undefined, tag: tag || undefined, steps };
      return rule ? automationApi.update(rule.id, body) : automationApi.create(body);
    },
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['automations'] }); onClose(); },
  });
  const remove = useMutation({ mutationFn: () => automationApi.remove(rule!.id), onSuccess: () => { void qc.invalidateQueries({ queryKey: ['automations'] }); onClose(); } });
  const set = (i: number, p: Partial<Step>) => setSteps(steps.map((s, j) => (j === i ? { ...s, ...p } : s)));
  const unitOf = (m: number) => (m > 0 && m % 1440 === 0 ? UNITS[2] : m > 0 && m % 60 === 0 ? UNITS[1] : UNITS[0]);
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{rule ? t('automation.edit') : t('automation.new')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error ?? remove.error} />
          <TextField label={t('automation.name')} value={name} onChange={(e) => setName(e.target.value)} />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label={t('automation.whenLabel')} value={trigger} onChange={(e) => setTrigger(e.target.value as Trigger)} sx={{ flex: 2 }}>
              {TRIGGERS.map((x) => <MenuItem key={x} value={x}>{t(`automation.trigger.${x}`, { days: '…' })}</MenuItem>)}
            </TextField>
            {(trigger === 'INVOICE_OVERDUE' || trigger === 'NO_VISIT_FOR_DAYS') && (
              <TextField label={t('automation.days')} value={days} onChange={(e) => setDays(e.target.value.replace(/\D/g, ''))} sx={{ width: 120 }} />
            )}
            <TextField label={t('automation.tagFilter')} value={tag} onChange={(e) => setTag(e.target.value)} sx={{ flex: 1 }} />
          </Stack>
          <Alert severity="info">{t('automation.placeholders')}</Alert>
          {steps.map((s, i) => {
            const unit = unitOf(s.delayMinutes);
            return (
              <Card key={i} variant="outlined"><CardContent>
                <Stack spacing={1.5}>
                  <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5} sx={{ alignItems: { sm: 'center' } }}>
                    <Typography sx={{ fontWeight: 600 }}>{t('automation.stepN', { n: i + 1 })}</Typography>
                    <TextField size="small" label={t('automation.wait')} value={String(s.delayMinutes / unit.f)} sx={{ width: 90 }}
                      onChange={(e) => set(i, { delayMinutes: (Number(e.target.value.replace(/\D/g, '')) || 0) * unit.f })} />
                    <TextField size="small" select value={unit.k} sx={{ width: 120 }}
                      onChange={(e) => { const u = UNITS.find((x) => x.k === e.target.value)!; set(i, { delayMinutes: (s.delayMinutes / unit.f) * u.f }); }}>
                      {UNITS.map((u) => <MenuItem key={u.k} value={u.k}>{t(`automation.unit.${u.k}`)}</MenuItem>)}
                    </TextField>
                    <TextField size="small" select label={t('automation.then')} value={s.action} onChange={(e) => set(i, { action: e.target.value as Action })} sx={{ minWidth: 180 }}>
                      {(['SEND_MESSAGE', 'CREATE_TASK', 'SEND_SURVEY', 'ADD_TAG'] as Action[]).map((a) => <MenuItem key={a} value={a}>{t(`automation.action.${a}`)}</MenuItem>)}
                    </TextField>
                    <Box sx={{ flex: 1 }} />
                    <IconButton aria-label={t('services.remove')} onClick={() => setSteps(steps.filter((_, j) => j !== i))}><DeleteOutline /></IconButton>
                  </Stack>
                  {(s.action === 'SEND_MESSAGE' || s.action === 'SEND_SURVEY') && (
                    <FormGroup row>
                      {CHANNELS.map((c) => (
                        <FormControlLabel key={c} label={t(`automation.channel.${c}`)} control={<Checkbox checked={s.channels.includes(c)}
                          onChange={(e) => set(i, { channels: e.target.checked ? [...s.channels, c] : s.channels.filter((x: Channel) => x !== c) })} />} />
                      ))}
                    </FormGroup>
                  )}
                  {(s.action === 'SEND_MESSAGE' || s.action === 'CREATE_TASK') && (
                    <TextField label={s.action === 'SEND_MESSAGE' ? t('automation.message') : t('automation.taskTitle')} value={s.text ?? ''} multiline={s.action === 'SEND_MESSAGE'} minRows={2}
                      onChange={(e) => set(i, { text: e.target.value })} helperText={s.action === 'SEND_MESSAGE' ? t('automation.noMedical') : undefined} />
                  )}
                  {s.action === 'ADD_TAG' && <TextField size="small" label={t('automation.tagToAdd')} value={s.tag ?? ''} onChange={(e) => set(i, { tag: e.target.value })} />}
                </Stack>
              </CardContent></Card>
            );
          })}
          <Box><Button startIcon={<Add />} onClick={() => setSteps([...steps, { delayMinutes: 1440, action: 'CREATE_TASK', channels: [], text: '' }])}>{t('automation.addStep')}</Button></Box>
          {!rule?.active && <Typography variant="body2" color="text.secondary">{t('automation.startsPaused')}</Typography>}
        </Stack>
      </DialogContent>
      <DialogActions>
        {rule && <Button color="error" onClick={() => remove.mutate()} loading={remove.isPending}>{t('automation.delete')}</Button>}
        <Box sx={{ flex: 1 }} />
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" loading={save.isPending} onClick={() => save.mutate()}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}
