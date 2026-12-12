import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardActions, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Divider, LinearProgress,
  Stack, Table, TableBody, TableCell, TableHead, TableRow, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney } from '@/modules/payments/money';
import { goToCheckout } from '@/modules/payments/paymentsApi';
import type { Cycle, Plan, Quote } from '@/types/api';
import { billingApi, daysLeft } from './billingApi';

const STATUS_COLOR = { TRIALING: 'info', ACTIVE: 'success', PAST_DUE: 'warning', EXPIRED: 'error' } as const;

export function BillingPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { organization } = useWorkspace();
  const orgId = organization?.id ?? '';
  const overview = useQuery({ queryKey: ['billing', orgId], queryFn: () => billingApi.overview(orgId), enabled: !!orgId });
  const plans = useQuery({ queryKey: ['plans'], queryFn: billingApi.plans });
  const [cycle, setCycle] = useState<Cycle>('MONTHLY');
  const [picked, setPicked] = useState<Plan | null>(null);
  const refresh = () => qc.invalidateQueries({ queryKey: ['billing'] });
  const cancel = useMutation({ mutationFn: () => billingApi.cancel(orgId), onSuccess: refresh });
  const resume = useMutation({ mutationFn: () => billingApi.resume(orgId), onSuccess: refresh });
  const o = overview.data;
  const s = o?.subscription;
  const lang = i18n.language === 'ar' ? 'ar' : 'en';
  const currency = s?.currency ?? 'EGP';

  return (
    <Box sx={{ maxWidth: 1060 }}>
      <Typography variant="h2" component="h1" sx={{ mb: 3 }}>{t('billing.title')}</Typography>
      <ErrorAlert error={overview.error ?? plans.error ?? cancel.error ?? resume.error} />
      {s && o && (
        <Card sx={{ mb: 3 }}>
          <CardContent>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, flexWrap: 'wrap', mb: 1 }}>
              <Typography variant="h3" component="h2" sx={{ flex: 1 }}>{o.plan ? o.plan.name[lang] : s.planCode}</Typography>
              <Chip color={STATUS_COLOR[s.status]} label={t(`billing.status.${s.status}`)} />
            </Box>
            <Typography color="text.secondary">
              {s.status === 'TRIALING' && t('billing.trialLeft', { days: daysLeft(s.trialEndsAt), date: formatDate(s.trialEndsAt, i18n.language) })}
              {s.status === 'ACTIVE' && (s.cancelAtPeriodEnd ? t('billing.endsOn', { date: formatDate(s.currentPeriodEnd, i18n.language) })
                : t('billing.renewsOn', { date: formatDate(s.currentPeriodEnd, i18n.language), cycle: t(`billing.cycle.${s.cycle}`) }))}
              {s.status === 'PAST_DUE' && t('billing.pastDue', { date: formatDate(s.graceUntil, i18n.language) })}
              {s.status === 'EXPIRED' && t('billing.expiredNote')}
            </Typography>
            {s.scheduledPlanCode && <Alert severity="info" sx={{ mt: 1.5 }}>{t('billing.scheduled', { plan: s.scheduledPlanCode, date: formatDate(s.currentPeriodEnd, i18n.language) })}</Alert>}
            {o.plan && (
              <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' }, mt: 2.5 }}>
                <UsageBar label={t('billing.clinics')} used={o.usage.clinics} max={o.plan.limits.clinics} />
                <UsageBar label={t('billing.doctors')} used={o.usage.doctors} max={o.plan.limits.doctors} />
                <UsageBar label={t('billing.staff')} used={o.usage.staff} max={o.plan.limits.staff} />
                <UsageBar label={t('billing.ai')} used={o.usage.aiRequests} max={o.plan.limits.aiRequestsPerMonth} />
              </Box>
            )}
          </CardContent>
          {s.status === 'ACTIVE' && (
            <CardActions sx={{ px: 2, pb: 2 }}>
              {s.cancelAtPeriodEnd
                ? <Button onClick={() => resume.mutate()}>{t('billing.resume')}</Button>
                : <Button color="error" onClick={() => cancel.mutate()}>{t('billing.cancel')}</Button>}
              {s.cycle && o.plan && <Button variant="contained" onClick={() => { setCycle(s.cycle!); setPicked(o.plan!); }}>{t('billing.renewNow')}</Button>}
            </CardActions>
          )}
        </Card>
      )}

      <Box sx={{ display: 'flex', alignItems: 'center', mb: 2, gap: 2 }}>
        <Typography variant="h3" component="h2" sx={{ flex: 1 }}>{t('billing.plans')}</Typography>
        <ToggleButtonGroup exclusive size="small" value={cycle} onChange={(_, v) => v && setCycle(v)}>
          <ToggleButton value="MONTHLY">{t('billing.cycle.MONTHLY')}</ToggleButton>
          <ToggleButton value="YEARLY">{t('billing.cycle.YEARLY')} · {t('billing.twoMonthsFree')}</ToggleButton>
        </ToggleButtonGroup>
      </Box>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: 'repeat(3, 1fr)' }, mb: 4 }}>
        {(plans.data ?? []).map((p) => {
          const cur = p.prices[currency] ? currency : 'USD';
          const price = p.prices[cur]?.[cycle];
          const current = s?.status === 'ACTIVE' && s.planCode === p.code && s.cycle === cycle;
          const tooSmall = !!o && (o.usage.clinics > p.limits.clinics || o.usage.doctors > p.limits.doctors || o.usage.staff > p.limits.staff);
          return (
            <Card key={p.code} variant="outlined" sx={{ borderColor: current ? 'primary.main' : undefined, borderWidth: current ? 2 : 1 }}>
              <CardContent>
                <Typography variant="h4" component="h3">{p.name[lang]}</Typography>
                <Typography color="text.secondary" sx={{ minHeight: 44 }}>{p.description?.[lang]}</Typography>
                <Typography variant="h3" component="p" sx={{ my: 1.5 }}>
                  {price != null ? formatMoney(price, cur, i18n.language) : '—'}
                  <Typography component="span" color="text.secondary"> / {t(`billing.per.${cycle}`)}</Typography>
                </Typography>
                <Typography variant="body2" color="text.secondary">{t('billing.exclVat')}</Typography>
                <Divider sx={{ my: 1.5 }} />
                <Stack spacing={0.5}>
                  <Typography variant="body2">{t('billing.upTo.clinics', { n: p.limits.clinics })}</Typography>
                  <Typography variant="body2">{t('billing.upTo.doctors', { n: p.limits.doctors })}</Typography>
                  <Typography variant="body2">{t('billing.upTo.staff', { n: p.limits.staff })}</Typography>
                  <Typography variant="body2">{t('billing.upTo.ai', { n: p.limits.aiRequestsPerMonth })}</Typography>
                  {p.features.map((f) => <Typography key={f} variant="body2">✓ {t(`billing.feature.${f}`)}</Typography>)}
                </Stack>
              </CardContent>
              <CardActions sx={{ px: 2, pb: 2 }}>
                <Stack sx={{ width: '100%' }} spacing={0.5}>
                  <Button fullWidth variant={current ? 'outlined' : 'contained'} disabled={price == null || tooSmall} onClick={() => setPicked(p)}>
                    {current ? t('billing.renew') : s?.status === 'ACTIVE' ? t('billing.switch') : t('billing.choose')}
                  </Button>
                  {tooSmall && <Typography variant="caption" color="text.secondary" sx={{ textAlign: 'center' }}>{t('billing.tooSmall')}</Typography>}
                </Stack>
              </CardActions>
            </Card>
          );
        })}
      </Box>

      {o && o.invoices.length > 0 && (
        <>
          <Typography variant="h3" component="h2" sx={{ mb: 1.5 }}>{t('billing.invoices')}</Typography>
          <Card>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>{t('billing.invoiceNo')}</TableCell><TableCell>{t('billing.date')}</TableCell>
                  <TableCell>{t('billing.plan')}</TableCell><TableCell align="right">{t('billing.total')}</TableCell><TableCell>{t('billing.invoiceStatus')}</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {o.invoices.map((inv) => (
                  <TableRow key={inv.id} hover>
                    <TableCell><Button size="small" component={RouterLink} to={`/settings/billing/invoices/${inv.id}`} disabled={!inv.number}>
                      <bdi>{inv.number ?? t('billing.pending')}</bdi></Button></TableCell>
                    <TableCell>{formatDate(inv.paidAt ?? inv.createdAt, i18n.language)}</TableCell>
                    <TableCell>{inv.planCode} · {t(`billing.cycle.${inv.cycle}`)}</TableCell>
                    <TableCell align="right">{formatMoney(inv.totalMinor, inv.currency, i18n.language, inv.currencyDigits)}</TableCell>
                    <TableCell><Chip size="small" variant="outlined" color={inv.status === 'PAID' ? 'success' : 'default'} label={t(`billing.invoiceStatusValue.${inv.status}`)} /></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
        </>
      )}
      {picked && orgId && <QuoteDialog orgId={orgId} plan={picked} cycle={cycle} onClose={() => setPicked(null)} onDone={() => { setPicked(null); void refresh(); }} />}
    </Box>
  );
}

function UsageBar({ label, used, max }: { label: string; used: number; max: number }) {
  const pct = max > 0 ? Math.min(100, (used / max) * 100) : 0;
  return (
    <Box>
      <Box sx={{ display: 'flex', justifyContent: 'space-between' }}>
        <Typography variant="body2">{label}</Typography>
        <Typography variant="body2" color="text.secondary"><bdi>{used} / {max}</bdi></Typography>
      </Box>
      <LinearProgress variant="determinate" value={pct} color={pct >= 100 ? 'error' : pct >= 80 ? 'warning' : 'primary'} sx={{ mt: 0.5, height: 6, borderRadius: 3 }} />
    </Box>
  );
}

function QuoteDialog({ orgId, plan, cycle, onClose, onDone }: { orgId: string; plan: Plan; cycle: Cycle; onClose: () => void; onDone: () => void }) {
  const { t, i18n } = useTranslation();
  const [key] = useState(() => crypto.randomUUID());
  const q = useQuery({ queryKey: ['quote', orgId, plan.code, cycle], queryFn: () => billingApi.quote(orgId, plan.code, cycle), retry: false });
  const m = useMutation({
    mutationFn: () => billingApi.checkout(orgId, plan.code, cycle, key),
    onSuccess: (r) => { if (r.checkoutUrl) goToCheckout(r.checkoutUrl); else onDone(); },
  });
  const x: Quote | undefined = q.data;
  const money = (v: number) => (x ? formatMoney(v, x.currency, i18n.language) : '');
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{plan.name[i18n.language === 'ar' ? 'ar' : 'en']} · {t(`billing.cycle.${cycle}`)}</DialogTitle>
      <DialogContent>
        <ErrorAlert error={q.error ?? m.error} />
        {x && (
          <Stack spacing={1} sx={{ pt: 1 }}>
            {x.scheduled ? (
              <Alert severity="info">{t('billing.downgradeNote', { date: formatDate(x.effectiveAt, i18n.language) })}</Alert>
            ) : (
              <>
                <Row label={t('billing.price')} value={money(x.priceMinor)} />
                {x.creditMinor > 0 && <Row label={t('billing.credit')} value={`−${money(x.creditMinor)}`} />}
                <Row label={t('billing.subtotal')} value={money(x.subtotalMinor)} />
                <Row label={t('billing.vat')} value={money(x.vatMinor)} />
                <Divider />
                <Row label={t('billing.totalNow')} value={money(x.totalMinor)} bold />
                <Typography variant="body2" color="text.secondary">
                  {x.kind === 'RENEWAL' ? t('billing.renewalNote') : t('billing.startsNow')}
                </Typography>
              </>
            )}
          </Stack>
        )}
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!x || m.isPending} loading={m.isPending} onClick={() => m.mutate()}>
          {x?.scheduled ? t('billing.scheduleChange') : t('billing.payNow')}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

function Row({ label, value, bold }: { label: string; value: string; bold?: boolean }) {
  return (
    <Box sx={{ display: 'flex', justifyContent: 'space-between', fontWeight: bold ? 700 : 400 }}>
      <Typography sx={{ fontWeight: 'inherit' }}>{label}</Typography>
      <Typography sx={{ fontWeight: 'inherit' }}><bdi>{value}</bdi></Typography>
    </Box>
  );
}
