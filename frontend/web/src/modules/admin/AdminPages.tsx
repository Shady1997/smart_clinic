import { useState } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Pagination, Paper, Stack,
  Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate, formatDateTime } from '@/components/format';
import { formatMoney } from '@/modules/payments/money';
import { adminApi } from './adminApi';

const pct = (a: number, b: number) => (b > 0 ? `${Math.round((a / b) * 100)}%` : '—');

function Stat({ label, value, tone }: { label: string; value: React.ReactNode; tone?: 'warning' | 'error' }) {
  return (
    <Card variant="outlined">
      <CardContent>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
        <Typography variant="h3" component="p" color={tone ? `${tone}.main` : undefined}>{value}</Typography>
      </CardContent>
    </Card>
  );
}

const money = (m: Record<string, number>, lang: string) =>
  Object.keys(m).length === 0 ? '—' : Object.entries(m).map(([c, v]) => formatMoney(v, c, lang)).join(' · ');

export function AdminOverviewPage() {
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['admin', 'overview'], queryFn: adminApi.overview });
  const o = q.data;
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 2 }}>{t('admin.nav.overview')}</Typography>
      <ErrorAlert error={q.error} />
      {o && (
        <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' } }}>
          <Stat label={t('admin.activeOrgs')} value={o.organizations.ACTIVE ?? 0} />
          <Stat label={t('admin.suspendedOrgs')} value={o.organizations.SUSPENDED ?? 0} tone={o.organizations.SUSPENDED ? 'warning' : undefined} />
          <Stat label={t('admin.clinics')} value={o.clinics} />
          <Stat label={t('admin.staffUsers')} value={o.staffUsers} />
          <Stat label={t('admin.patientAccounts')} value={o.patientUsers} />
          <Stat label={t('admin.patientRecords')} value={o.patients} />
          <Stat label={t('admin.mrr')} value={money(o.monthlyRevenueByCurrency, i18n.language)} />
          <Stat label={t('admin.payments30d')} value={money(o.payments30dByCurrency, i18n.language)} />
          <Stat label={t('admin.trialsEnding')} value={o.trialsEndingIn7Days} />
          <Stat label={t('admin.pastDue')} value={o.subscriptionsByStatus.PAST_DUE ?? 0} tone={o.subscriptionsByStatus.PAST_DUE ? 'warning' : undefined} />
          <Stat label={t('admin.ai30d')} value={o.aiRequests30d} />
          <Stat label={t('admin.deadJobs')} value={o.deadJobs} tone={o.deadJobs ? 'error' : undefined} />
          <Stat label={t('admin.urgentEscalations')} value={o.openUrgentEscalations} tone={o.openUrgentEscalations ? 'error' : undefined} />
          <Stat label={t('admin.rejectedWebhooks')} value={o.rejectedWebhooks24h} tone={o.rejectedWebhooks24h ? 'warning' : undefined} />
          <Card variant="outlined" sx={{ gridColumn: { md: 'span 2' } }}>
            <CardContent>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('admin.byPlan')}</Typography>
              <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
                {Object.entries(o.activeByPlan).map(([p, n]) => <Chip key={p} label={`${p}: ${n}`} />)}
                {Object.entries(o.subscriptionsByStatus).map(([s, n]) => <Chip key={s} variant="outlined" label={`${t(`billing.status.${s}`)}: ${n}`} />)}
              </Box>
            </CardContent>
          </Card>
        </Box>
      )}
    </>
  );
}

export function AdminOrganizationsPage() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const list = useQuery({ queryKey: ['admin', 'orgs', q, status, page], queryFn: () => adminApi.organizations(q, status, page) });
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 2 }}>{t('admin.nav.organizations')}</Typography>
      <Box sx={{ display: 'flex', gap: 1.5, mb: 2, flexWrap: 'wrap' }}>
        <TextField size="small" placeholder={t('admin.searchOrgs')} value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} sx={{ maxWidth: 320 }} fullWidth={false} />
        <TextField slotProps={{ select: { displayEmpty: true } }} size="small" select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }} sx={{ minWidth: 180 }} fullWidth={false}
         >
          <MenuItem value="">{t('admin.allStatuses')}</MenuItem>
          {['ACTIVE', 'SUSPENDED', 'PENDING_VERIFICATION', 'CANCELLED'].map((s) => <MenuItem key={s} value={s}>{t(`admin.orgStatus.${s}`)}</MenuItem>)}
        </TextField>
      </Box>
      <ErrorAlert error={list.error} />
      <TableContainer component={Paper} variant="outlined">
        <Table size="small">
          <TableHead><TableRow>
            <TableCell>{t('admin.org')}</TableCell><TableCell>{t('admin.country')}</TableCell><TableCell>{t('admin.status')}</TableCell>
            <TableCell>{t('admin.plan')}</TableCell><TableCell>{t('admin.until')}</TableCell><TableCell align="right">{t('admin.clinics')}</TableCell>
            <TableCell align="right">{t('admin.members')}</TableCell><TableCell>{t('admin.created')}</TableCell>
          </TableRow></TableHead>
          <TableBody>
            {(list.data?.items ?? []).map((o) => (
              <TableRow key={o.id} hover sx={{ cursor: 'pointer' }} onClick={() => navigate(`/admin/organizations/${o.id}`)}>
                <TableCell>{o.name}</TableCell><TableCell>{o.countryCode}</TableCell>
                <TableCell><Chip size="small" color={o.status === 'ACTIVE' ? 'success' : o.status === 'SUSPENDED' ? 'error' : 'default'} variant="outlined" label={t(`admin.orgStatus.${o.status}`)} /></TableCell>
                <TableCell>{o.planCode ?? '—'}{o.subscriptionStatus && ` · ${t(`billing.status.${o.subscriptionStatus}`)}`}</TableCell>
                <TableCell>{formatDate(o.periodEnd, i18n.language)}</TableCell>
                <TableCell align="right">{o.clinics}</TableCell><TableCell align="right">{o.members}</TableCell>
                <TableCell>{formatDate(o.createdAt, i18n.language)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {(list.data?.total ?? 0) > 25 && <Box sx={{ display: 'flex', justifyContent: 'center', mt: 2 }}>
        <Pagination count={Math.ceil(list.data!.total / 25)} page={page + 1} onChange={(_, p) => setPage(p - 1)} /></Box>}
    </>
  );
}

type Action = 'suspend' | 'reactivate' | 'extend' | 'grant';

export function AdminOrganizationPage() {
  const { id = '' } = useParams();
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin', 'org', id], queryFn: () => adminApi.organization(id) });
  const [action, setAction] = useState<Action | null>(null);
  const d = q.data;
  if (!d) return <ErrorAlert error={q.error} />;
  const s = d.subscription;
  return (
    <>
      <Button component={RouterLink} to="/admin/organizations" sx={{ mb: 1 }}>{t('common.back')}</Button>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, flexWrap: 'wrap', mb: 2 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{d.organization.name}</Typography>
        <Chip color={d.organization.status === 'ACTIVE' ? 'success' : 'error'} label={t(`admin.orgStatus.${d.organization.status}`)} />
      </Box>
      <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', mb: 2 }}>
        {d.organization.status === 'ACTIVE'
          ? <Button color="error" variant="outlined" onClick={() => setAction('suspend')}>{t('admin.suspend')}</Button>
          : <Button variant="outlined" onClick={() => setAction('reactivate')}>{t('admin.reactivate')}</Button>}
        {s?.status !== 'ACTIVE' && <Button variant="outlined" onClick={() => setAction('extend')}>{t('admin.extendTrial')}</Button>}
        <Button variant="outlined" onClick={() => setAction('grant')}>{t('admin.grantPlan')}</Button>
      </Box>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
        <Card variant="outlined"><CardContent>
          <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('admin.account')}</Typography>
          <Typography>{t('admin.owner')}: {d.ownerName} · <bdi dir="ltr">{d.ownerEmail}</bdi></Typography>
          <Typography>{t('admin.country')}: {d.organization.countryCode} · {d.organization.defaultCurrency}</Typography>
          <Typography>{t('admin.created')}: {formatDate(d.organization.createdAt, i18n.language)}</Typography>
        </CardContent></Card>
        <Card variant="outlined"><CardContent>
          <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('admin.subscription')}</Typography>
          {s && <>
            <Typography>{s.planCode} · {t(`billing.status.${s.status}`)}{s.complimentary && ` · ${t('admin.complimentary')}`}</Typography>
            <Typography>{t('admin.until')}: {formatDate(s.currentPeriodEnd, i18n.language)}</Typography>
            {s.adminNote && <Typography variant="body2" color="text.secondary">{t('admin.note')}: {s.adminNote}</Typography>}
          </>}
          <Typography variant="body2" sx={{ mt: 1 }}>
            {t('billing.clinics')} {d.usage.clinics} · {t('billing.doctors')} {d.usage.doctors} · {t('billing.staff')} {d.usage.staff} · {t('billing.ai')} {d.usage.aiRequests}
          </Typography>
        </CardContent></Card>
        <Card variant="outlined"><CardContent>
          <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('admin.clinics')}</Typography>
          {d.clinics.map((c) => <Typography key={c.id}>{c.name}{c.city && ` · ${c.city}`}{c.specialtyCode && ` · ${t(`specialties.${c.specialtyCode}`, { defaultValue: c.specialtyCode })}`}</Typography>)}
        </CardContent></Card>
        <Card variant="outlined"><CardContent>
          <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('admin.adminActions')}</Typography>
          {d.adminActions.length === 0 && <Typography color="text.secondary">—</Typography>}
          {d.adminActions.map((a, i) => (
            <Typography key={i} variant="body2">{formatDateTime(a.at, i18n.language)} · {t(`admin.action.${a.action}`, { defaultValue: a.action })}
              {typeof a.details?.reason === 'string' && ` — ${a.details.reason}`}</Typography>
          ))}
        </CardContent></Card>
      </Box>
      {d.invoices.length > 0 && (
        <TableContainer component={Paper} variant="outlined" sx={{ mt: 2 }}>
          <Table size="small">
            <TableHead><TableRow><TableCell>{t('billing.invoiceNo')}</TableCell><TableCell>{t('billing.date')}</TableCell>
              <TableCell>{t('billing.plan')}</TableCell><TableCell align="right">{t('billing.total')}</TableCell><TableCell>{t('billing.invoiceStatus')}</TableCell></TableRow></TableHead>
            <TableBody>
              {d.invoices.map((inv) => (
                <TableRow key={inv.id}><TableCell><bdi>{inv.number ?? '—'}</bdi></TableCell><TableCell>{formatDate(inv.paidAt ?? inv.createdAt, i18n.language)}</TableCell>
                  <TableCell>{inv.planCode}</TableCell><TableCell align="right">{formatMoney(inv.totalMinor, inv.currency, i18n.language, inv.currencyDigits)}</TableCell>
                  <TableCell>{t(`billing.invoiceStatusValue.${inv.status}`)}</TableCell></TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}
      {action && <ActionDialog orgId={id} action={action} onClose={() => setAction(null)}
        onDone={() => { setAction(null); void qc.invalidateQueries({ queryKey: ['admin'] }); }} />}
    </>
  );
}

function ActionDialog({ orgId, action, onClose, onDone }: { orgId: string; action: Action; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [reason, setReason] = useState('');
  const [days, setDays] = useState(14);
  const [plan, setPlan] = useState('CLINIC');
  const [until, setUntil] = useState(() => new Date(Date.now() + 90 * 86_400_000).toISOString().slice(0, 10));
  const m = useMutation({
    mutationFn: () => action === 'suspend' || action === 'reactivate' ? adminApi.suspend(orgId, reason, action === 'suspend')
      : action === 'extend' ? adminApi.extendTrial(orgId, days, reason) : adminApi.grant(orgId, plan, `${until}T23:59:00Z`, reason),
    onSuccess: onDone,
  });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t(`admin.actionTitle.${action}`)}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          {action === 'suspend' && <Alert severity="warning">{t('admin.suspendNote')}</Alert>}
          <ErrorAlert error={m.error} />
          {action === 'extend' && <TextField slotProps={{ htmlInput: { min: 1, max: 90 } }} type="number" label={t('admin.days')} value={days} onChange={(e) => setDays(Number(e.target.value))} />}
          {action === 'grant' && <>
            <TextField select label={t('admin.plan')} value={plan} onChange={(e) => setPlan(e.target.value)}>
              {['SOLO', 'CLINIC', 'GROUP'].map((p) => <MenuItem key={p} value={p}>{p}</MenuItem>)}
            </TextField>
            <TextField slotProps={{ inputLabel: { shrink: true } }} type="date" label={t('admin.until')} value={until} onChange={(e) => setUntil(e.target.value)} />
          </>}
          <TextField label={t('admin.reason')} helperText={t('admin.reasonHint')} value={reason} onChange={(e) => setReason(e.target.value)} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" color={action === 'suspend' ? 'error' : 'primary'} disabled={reason.trim().length < 5 || m.isPending} loading={m.isPending} onClick={() => m.mutate()}>
          {t('admin.confirm')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

export function AdminAiQualityPage() {
  const { t } = useTranslation();
  const [days, setDays] = useState(30);
  const q = useQuery({ queryKey: ['admin', 'ai', days], queryFn: () => adminApi.ai(days) });
  const d = q.data;
  return (
    <>
      <Box sx={{ display: 'flex', alignItems: 'center', mb: 2, gap: 2 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('admin.nav.ai-quality')}</Typography>
        <ToggleButtonGroup exclusive size="small" value={days} onChange={(_, v) => v && setDays(v)}>
          {[7, 30, 90].map((n) => <ToggleButton key={n} value={n}>{t('admin.lastDays', { n })}</ToggleButton>)}
        </ToggleButtonGroup>
      </Box>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('admin.aiHelp')}</Typography>
      <ErrorAlert error={q.error} />
      {d && (
        <>
          <TableContainer component={Paper} variant="outlined">
            <Table size="small">
              <TableHead><TableRow>
                <TableCell>{t('admin.task')}</TableCell><TableCell>{t('admin.routing')}</TableCell><TableCell align="right">{t('admin.requests')}</TableCell>
                <TableCell align="right">{t('admin.failed')}</TableCell><TableCell align="right">{t('admin.acceptance')}</TableCell>
                <TableCell align="right">{t('admin.unsupported')}</TableCell><TableCell align="right">{t('admin.unknownRefs')}</TableCell>
                <TableCell align="right">{t('admin.latency')}</TableCell>
              </TableRow></TableHead>
              <TableBody>
                {d.rows.length === 0 && <TableRow><TableCell colSpan={8} sx={{ color: 'text.secondary' }}>{t('admin.noData')}</TableCell></TableRow>}
                {d.rows.map((r) => (
                  <TableRow key={r.task + r.routing}>
                    <TableCell>{t(`ai.task.${r.task}`, { defaultValue: r.task })}</TableCell><TableCell>{t(`ai.route.${r.routing}`, { defaultValue: r.routing })}</TableCell>
                    <TableCell align="right">{r.requests}</TableCell>
                    <TableCell align="right" sx={{ color: r.failed ? 'error.main' : undefined }}>{pct(r.failed, r.requests)}</TableCell>
                    <TableCell align="right">{pct(r.accepted, r.itemsDecided)}</TableCell>
                    <TableCell align="right" sx={{ color: r.unsupportedItems ? 'warning.main' : undefined }}>{pct(r.unsupportedItems, r.items)}</TableCell>
                    <TableCell align="right">{pct(r.withUnknownRefs, r.requests)}</TableCell>
                    <TableCell align="right"><bdi>{Math.round(r.avgLatencyMs)} ms</bdi></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
          <Typography sx={{ mt: 2 }}>{t('admin.followUpBot', { answered: d.followUpBotAnswers, forwarded: d.followUpForwarded })}</Typography>
          {d.recentFailures.length > 0 && <>
            <Typography sx={{ fontWeight: 600, mt: 2, mb: 1 }}>{t('admin.recentFailures')}</Typography>
            {d.recentFailures.map((f) => <Typography key={f.id} variant="body2"><bdi dir="ltr">{f.at} · {f.task} · {f.routing} · {f.error}</bdi></Typography>)}
          </>}
        </>
      )}
    </>
  );
}

export function AdminJobsPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin', 'jobs'], queryFn: adminApi.jobs, refetchInterval: 30_000 });
  const refresh = () => qc.invalidateQueries({ queryKey: ['admin', 'jobs'] });
  const retry = useMutation({ mutationFn: (id: string) => adminApi.retry(id), onSuccess: refresh });
  const [dismissing, setDismissing] = useState<string | null>(null);
  const [reason, setReason] = useState('');
  const dismiss = useMutation({ mutationFn: () => adminApi.dismiss(dismissing!, reason), onSuccess: () => { setDismissing(null); setReason(''); void refresh(); } });
  const d = q.data;
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 2 }}>{t('admin.nav.jobs')}</Typography>
      <ErrorAlert error={q.error ?? retry.error} />
      {d && <>
        <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', mb: 1 }}>
          {Object.entries(d.byStatus).map(([s, n]) => <Chip key={s} color={s === 'DEAD' && n ? 'error' : 'default'} label={`${t(`admin.jobStatus.${s}`)}: ${n}`} />)}
        </Box>
        <Typography color="text.secondary" sx={{ mb: 2 }}>
          {d.oldestPendingDue ? t('admin.oldestPending', { time: formatDateTime(d.oldestPendingDue, i18n.language) }) : t('admin.noBacklog')}
        </Typography>
        <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('admin.failedJobs')}</Typography>
        <TableContainer component={Paper} variant="outlined">
          <Table size="small">
            <TableHead><TableRow><TableCell>{t('admin.type')}</TableCell><TableCell>{t('admin.error')}</TableCell>
              <TableCell align="right">{t('admin.attempts')}</TableCell><TableCell>{t('admin.when')}</TableCell><TableCell /></TableRow></TableHead>
            <TableBody>
              {d.dead.length === 0 && <TableRow><TableCell colSpan={5} sx={{ color: 'text.secondary' }}>{t('admin.noFailed')}</TableCell></TableRow>}
              {d.dead.map((j) => (
                <TableRow key={j.id}>
                  <TableCell><bdi dir="ltr">{j.type}</bdi></TableCell><TableCell><bdi dir="ltr">{j.lastError}</bdi></TableCell>
                  <TableCell align="right">{j.attempts}</TableCell><TableCell>{formatDateTime(j.completedAt ?? j.createdAt, i18n.language)}</TableCell>
                  <TableCell align="right">
                    <Button size="small" onClick={() => retry.mutate(j.id)}>{t('admin.retry')}</Button>
                    <Button size="small" color="error" onClick={() => setDismissing(j.id)}>{t('admin.dismiss')}</Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      </>}
      <Dialog open={!!dismissing} onClose={() => setDismissing(null)} maxWidth="xs" fullWidth>
        <DialogTitle>{t('admin.dismissTitle')}</DialogTitle>
        <DialogContent>
          <ErrorAlert error={dismiss.error} />
          <TextField sx={{ mt: 1 }} label={t('admin.reason')} value={reason} onChange={(e) => setReason(e.target.value)} />
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setDismissing(null)}>{t('common.cancel')}</Button>
          <Button color="error" variant="contained" disabled={reason.trim().length < 5 || dismiss.isPending} loading={dismiss.isPending} onClick={() => dismiss.mutate()}>{t('admin.dismiss')}</Button>
        </DialogActions>
      </Dialog>
    </>
  );
}

export function AdminDrugDataPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin', 'system'], queryFn: adminApi.system });
  const [kind, setKind] = useState<'medications' | 'interactions'>('medications');
  const [file, setFile] = useState<File | null>(null);
  const [country, setCountry] = useState('EG');
  const [source, setSource] = useState('');
  const [version, setVersion] = useState('');
  const m = useMutation({
    mutationFn: () => {
      const f = new FormData();
      f.append('file', file!);
      f.append('source', source);
      f.append('version', version);
      if (kind === 'medications') f.append('country', country);
      return adminApi.importDrugs(kind, f);
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: ['admin', 'system'] }),
  });
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 2 }}>{t('admin.nav.drug-data')}</Typography>
      <ErrorAlert error={q.error} />
      <TableContainer component={Paper} variant="outlined" sx={{ mb: 3 }}>
        <Table size="small">
          <TableHead><TableRow><TableCell>{t('admin.dataset')}</TableCell><TableCell>{t('admin.source')}</TableCell><TableCell>{t('admin.version')}</TableCell>
            <TableCell align="right">{t('admin.records')}</TableCell><TableCell>{t('admin.imported')}</TableCell></TableRow></TableHead>
          <TableBody>
            {(q.data?.drugData ?? []).map((d) => (
              <TableRow key={d.id}>
                <TableCell>{d.id === 'INTERACTIONS' ? t('admin.interactions') : d.id}{d.demo && <Chip size="small" color="warning" label={t('admin.demo')} sx={{ mx: 1 }} />}</TableCell>
                <TableCell>{d.source}</TableCell><TableCell>{d.version}</TableCell><TableCell align="right">{d.records}</TableCell>
                <TableCell>{formatDateTime(d.importedAt, i18n.language)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      <Card variant="outlined" sx={{ maxWidth: 560 }}>
        <CardContent>
          <Stack spacing={2}>
            <Typography sx={{ fontWeight: 600 }}>{t('admin.importTitle')}</Typography>
            <Typography variant="body2" color="text.secondary">{t('admin.importHelp')}</Typography>
            <ToggleButtonGroup exclusive size="small" value={kind} onChange={(_, v) => v && setKind(v)}>
              <ToggleButton value="medications">{t('admin.products')}</ToggleButton>
              <ToggleButton value="interactions">{t('admin.interactions')}</ToggleButton>
            </ToggleButtonGroup>
            {kind === 'medications' && <TextField slotProps={{ htmlInput: { maxLength: 2 } }} label={t('admin.country')} value={country} onChange={(e) => setCountry(e.target.value.toUpperCase())} />}
            <TextField label={t('admin.source')} placeholder="EDA register 2026-11" value={source} onChange={(e) => setSource(e.target.value)} />
            <TextField label={t('admin.version')} value={version} onChange={(e) => setVersion(e.target.value)} />
            <Button variant="outlined" component="label">{file ? file.name : t('admin.chooseCsv')}<input hidden type="file" accept=".csv,text/csv" onChange={(e) => setFile(e.target.files?.[0] ?? null)} /></Button>
            <ErrorAlert error={m.error} />
            {m.data && <Alert severity={m.data.errors.length ? 'warning' : 'success'}>
              {t('admin.importResult', { imported: m.data.imported, deactivated: m.data.deactivated, errors: m.data.errors.length })}
              {m.data.errors.slice(0, 5).map((e) => <div key={e}>{e}</div>)}
            </Alert>}
            <Box><Button variant="contained" disabled={!file || !source || !version || m.isPending} loading={m.isPending} onClick={() => m.mutate()}>{t('admin.import')}</Button></Box>
          </Stack>
        </CardContent>
      </Card>
    </>
  );
}

export function AdminSystemPage() {
  const { t } = useTranslation();
  const q = useQuery({ queryKey: ['admin', 'system'], queryFn: adminApi.system, refetchInterval: 30_000 });
  const d = q.data;
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 2 }}>{t('admin.nav.system')}</Typography>
      <ErrorAlert error={q.error} />
      {d && (
        <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
          <Card variant="outlined"><CardContent>
            <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('admin.health')}</Typography>
            {Object.entries(d.health).map(([k, v]) => (
              <Box key={k} sx={{ display: 'flex', justifyContent: 'space-between', py: 0.25 }}>
                <Typography><bdi dir="ltr">{k}</bdi></Typography>
                <Chip size="small" color={v === 'UP' ? 'success' : 'error'} label={v} />
              </Box>
            ))}
          </CardContent></Card>
          <Card variant="outlined"><CardContent>
            <Typography sx={{ fontWeight: 600, mb: 1 }}>{t('admin.configuration')}</Typography>
            {Object.entries(d.configuration).map(([k, v]) => {
              const warn = (k === 'demoDrugData' && v === true) || (k === 'malwareScanner' && v === 'none') || (k === 'mailTransport' && v === 'log')
                || (k === 'adminMfaRequired' && v === false) || (k === 'paymentProviders' && Array.isArray(v) && v.includes('SANDBOX'));
              return (
                <Box key={k} sx={{ display: 'flex', justifyContent: 'space-between', gap: 2, py: 0.25 }}>
                  <Typography>{t(`admin.cfg.${k}`, { defaultValue: k })}</Typography>
                  <Typography color={warn ? 'warning.main' : undefined}><bdi dir="ltr">{Array.isArray(v) ? v.join(', ') || '—' : String(v)}</bdi></Typography>
                </Box>
              );
            })}
            <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{t('admin.cfgWarn')}</Typography>
          </CardContent></Card>
        </Box>
      )}
    </>
  );
}
