import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, Skeleton, Stack, Switch,
  Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs, TextField, Typography, alpha, useTheme,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate, formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney } from '@/modules/payments/money';
import { NEXT_STATUS, insuranceApi, type Claim, type ClaimStatus, type InsuranceCompany } from './insuranceApi';

const STATUS_COLOR: Record<ClaimStatus, 'default' | 'info' | 'success' | 'warning' | 'error' | 'primary'> = {
  DRAFT: 'default', SUBMITTED: 'info', APPROVED: 'success', PARTIALLY_APPROVED: 'warning', REJECTED: 'error', PAID: 'primary',
};

/** Insurance companies and claims of the clinic. New claims are made from the patient's page (their coverage). */
export function InsurancePage() {
  const { t, i18n } = useTranslation();
  const theme = useTheme();
  const { clinic } = useWorkspace();
  const canManage = useCan('INSURANCE_MANAGE');
  const [tab, setTab] = useState<'claims' | 'companies'>('claims');
  const [status, setStatus] = useState<ClaimStatus | ''>('');
  const [open, setOpen] = useState<Claim | null>(null);
  const [editing, setEditing] = useState<InsuranceCompany | 'new' | null>(null);
  const summary = useQuery({ queryKey: ['ins-summary', clinic?.id], queryFn: insuranceApi.summary, enabled: !!clinic });
  const claims = useQuery({ queryKey: ['ins-claims', clinic?.id, status], queryFn: () => insuranceApi.claims(status || undefined), enabled: !!clinic && tab === 'claims' });
  const companies = useQuery({ queryKey: ['ins-companies', clinic?.id], queryFn: insuranceApi.companies, enabled: !!clinic });
  const s = summary.data;
  const money = (m: number, c = s?.currency ?? 'EGP') => formatMoney(m, c, i18n.language);
  const pal = theme.palette;
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 2, gap: 1, flexWrap: 'wrap' }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('ins.title')}</Typography>
        {canManage && tab === 'companies' && <Button variant="contained" startIcon={<Add />} onClick={() => setEditing('new')}>{t('ins.addCompany')}</Button>}
      </Stack>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', mb: 2 }}>
        {[
          { k: 'awaiting', v: s ? money(s.awaitingMinor) : null, sub: t('ins.claimsN', { n: s?.counts.SUBMITTED ?? 0 }), c: pal.info.main },
          { k: 'approvedUnpaid', v: s ? money(s.approvedUnpaidMinor) : null, sub: t('ins.claimsN', { n: (s?.counts.APPROVED ?? 0) + (s?.counts.PARTIALLY_APPROVED ?? 0) }), c: pal.warning.main },
          { k: 'paidMonth', v: s ? money(s.paidThisMonthMinor) : null, sub: t('ins.thisMonth'), c: pal.success.main },
          { k: 'rejected', v: s ? String(s.counts.REJECTED ?? 0) : null, sub: t('ins.toResubmit'), c: pal.error.main },
        ].map((x) => (
          <Card key={x.k} sx={{ borderTop: 3, borderTopColor: x.c }}>
            <CardContent>
              <Typography variant="body2" color="text.secondary">{t(`ins.card.${x.k}`)}</Typography>
              {x.v == null ? <Skeleton width={90} height={36} /> : <Typography sx={{ fontSize: 24, fontWeight: 700, color: x.c }}>{x.v}</Typography>}
              <Typography variant="caption" color="text.secondary">{x.sub}</Typography>
            </CardContent>
          </Card>
        ))}
      </Box>
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2, borderBottom: 1, borderColor: 'divider' }}>
        <Tab value="claims" label={t('ins.claims')} /><Tab value="companies" label={t('ins.companies')} />
      </Tabs>
      {tab === 'claims' && (
        <>
          <Stack direction="row" sx={{ gap: 0.75, flexWrap: 'wrap', mb: 1.5 }}>
            {(['', 'DRAFT', 'SUBMITTED', 'APPROVED', 'PARTIALLY_APPROVED', 'REJECTED', 'PAID'] as const).map((st) => (
              <Chip key={st || 'all'} label={st ? `${t(`ins.status.${st}`)} (${s?.counts[st] ?? 0})` : t('ins.all')} color={status === st ? 'primary' : 'default'}
                variant={status === st ? 'filled' : 'outlined'} onClick={() => setStatus(st)} />
            ))}
          </Stack>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('ins.newFromPatient')}</Typography>
          <ErrorAlert error={claims.error} />
          <Card>
            <Box sx={{ overflowX: 'auto' }}>
              <Table>
                <TableHead><TableRow>
                  <TableCell>{t('ins.number')}</TableCell><TableCell>{t('ins.patient')}</TableCell><TableCell>{t('ins.company')}</TableCell>
                  <TableCell>{t('ins.claimed')}</TableCell><TableCell>{t('ins.statusLabel')}</TableCell>
                </TableRow></TableHead>
                <TableBody>
                  {claims.isPending && <TableRow><TableCell colSpan={5}><Skeleton /></TableCell></TableRow>}
                  {claims.isSuccess && claims.data.length === 0 && <TableRow><TableCell colSpan={5} sx={{ textAlign: 'center', color: 'text.secondary', py: 4 }}>{t('ins.noClaims')}</TableCell></TableRow>}
                  {(claims.data ?? []).map((c) => (
                    <TableRow key={c.id} hover sx={{ cursor: 'pointer' }} onClick={() => setOpen(c)}>
                      <TableCell><bdi>{c.claimNumber}</bdi><Typography variant="caption" color="text.secondary" component="div">{formatDate(c.serviceDate, i18n.language)}</Typography></TableCell>
                      <TableCell>{c.patientName}</TableCell>
                      <TableCell>{c.companyName}<Typography variant="caption" color="text.secondary" component="div"><bdi>{c.memberNumber}</bdi></Typography></TableCell>
                      <TableCell sx={{ fontWeight: 600 }}>{money(c.claimedMinor, c.currency)}</TableCell>
                      <TableCell><Chip size="small" color={STATUS_COLOR[c.status]} label={t(`ins.status.${c.status}`)} /></TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Box>
          </Card>
        </>
      )}
      {tab === 'companies' && (
        <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fill, minmax(260px, 1fr))' }}>
          {companies.isSuccess && companies.data.length === 0 && <Typography color="text.secondary">{t('ins.noCompanies')}</Typography>}
          {(companies.data ?? []).map((c) => (
            <Card key={c.id} sx={{ opacity: c.active ? 1 : 0.6, bgcolor: alpha(pal.primary.main, 0.02) }}>
              <CardContent>
                <Stack direction="row" sx={{ alignItems: 'flex-start' }}>
                  <Box sx={{ flex: 1 }}>
                    <Typography sx={{ fontWeight: 700 }}>{c.name}</Typography>
                    <Typography variant="body2" color="text.secondary">{t('ins.pays', { percent: c.defaultCoveragePercent })}</Typography>
                    {c.phone && <Typography variant="body2"><bdi>{c.phone}</bdi></Typography>}
                  </Box>
                  {!c.active && <Chip size="small" label={t('ins.inactive')} />}
                </Stack>
                {canManage && <Button size="small" sx={{ mt: 1 }} onClick={() => setEditing(c)}>{t('ins.edit')}</Button>}
              </CardContent>
            </Card>
          ))}
        </Box>
      )}
      {open && <ClaimDialog claim={open} onClose={() => setOpen(null)} />}
      {editing && <CompanyDialog company={editing === 'new' ? undefined : editing} onClose={() => setEditing(null)} />}
    </>
  );
}

function CompanyDialog({ company, onClose }: { company?: InsuranceCompany; onClose: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const [f, setF] = useState({ name: company?.name ?? '', phone: company?.phone ?? '', email: company?.email ?? '', defaultCoveragePercent: company?.defaultCoveragePercent ?? 80, active: company?.active ?? true });
  const m = useMutation({ mutationFn: () => insuranceApi.saveCompany(f, company?.id), onSuccess: () => { void qc.invalidateQueries({ queryKey: ['ins-companies'] }); onClose(); } });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{company ? t('ins.edit') : t('ins.addCompany')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <TextField autoFocus label={t('ins.companyName')} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
          <TextField label={t('ins.defaultPercent')} value={f.defaultCoveragePercent} onChange={(e) => setF({ ...f, defaultCoveragePercent: Number(e.target.value.replace(/\D/g, '')) || 0 })}
            slotProps={{ htmlInput: { inputMode: 'numeric', dir: 'ltr' } }} helperText={t('ins.defaultPercentHint')} />
          <TextField label={t('patients.phone')} value={f.phone} onChange={(e) => setF({ ...f, phone: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr' } }} />
          <TextField label={t('patients.email')} value={f.email} onChange={(e) => setF({ ...f, email: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr' } }} />
          {company && <FormControlLabel control={<Switch checked={f.active} onChange={(e) => setF({ ...f, active: e.target.checked })} />} label={t('ins.active')} />}
          <ErrorAlert error={m.error} />
        </Stack>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>{t('common.cancel')}</Button><Button variant="contained" disabled={!f.name.trim()} loading={m.isPending} onClick={() => m.mutate()}>{t('common.save')}</Button></DialogActions>
    </Dialog>
  );
}

export function ClaimDialog({ claim, onClose }: { claim: Claim; onClose: () => void }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canManage = useCan('INSURANCE_MANAGE');
  const [c, setC] = useState(claim);
  const [next, setNext] = useState<ClaimStatus | null>(null);
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const money = (m: number) => formatMoney(m, c.currency, i18n.language);
  const m = useMutation({
    mutationFn: () => insuranceApi.setStatus(c.id, next!, {
      approvedMinor: next === 'PARTIALLY_APPROVED' ? Math.round(Number(amount) * 100) : undefined,
      paidMinor: next === 'PAID' && amount ? Math.round(Number(amount) * 100) : undefined, note: note || undefined }),
    onSuccess: (r) => { setC(r); setNext(null); setAmount(''); setNote(''); void qc.invalidateQueries({ queryKey: ['ins-claims'] }); void qc.invalidateQueries({ queryKey: ['ins-summary'] }); },
  });
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>
        <bdi>{c.claimNumber}</bdi> <Chip size="small" color={STATUS_COLOR[c.status]} label={t(`ins.status.${c.status}`)} sx={{ ms: 1 }} />
      </DialogTitle>
      <DialogContent>
        <Typography><RouterLink to={`/patients/${c.patientId}`}>{c.patientName}</RouterLink> · {c.companyName} · <bdi>{c.memberNumber}</bdi></Typography>
        <Typography variant="body2" color="text.secondary">{t('ins.serviceDate')}: {formatDate(c.serviceDate, i18n.language)}</Typography>
        <Table size="small" sx={{ my: 1.5 }}>
          <TableBody>
            {c.lines.map((l, i) => <TableRow key={i}><TableCell>{l.description}{l.code ? ` (${l.code})` : ''}</TableCell><TableCell align="right">{money(l.amountMinor)}</TableCell></TableRow>)}
            <TableRow><TableCell sx={{ fontWeight: 700 }}>{t('ins.total')}</TableCell><TableCell align="right" sx={{ fontWeight: 700 }}>{money(c.totalMinor)}</TableCell></TableRow>
            <TableRow><TableCell>{t('ins.companyShare', { percent: c.coveragePercent })}</TableCell><TableCell align="right">{money(c.claimedMinor)}</TableCell></TableRow>
            <TableRow><TableCell>{t('ins.patientShare')}</TableCell><TableCell align="right">{money(c.patientShareMinor)}</TableCell></TableRow>
            {c.approvedMinor != null && <TableRow><TableCell>{t('ins.approved')}</TableCell><TableCell align="right">{money(c.approvedMinor)}</TableCell></TableRow>}
            {c.paidMinor > 0 && <TableRow><TableCell>{t('ins.paid')}</TableCell><TableCell align="right" sx={{ color: 'success.main', fontWeight: 700 }}>{money(c.paidMinor)}</TableCell></TableRow>}
          </TableBody>
        </Table>
        {c.rejectionReason && <Typography color="error.main" variant="body2">{t('ins.rejectedBecause', { reason: c.rejectionReason })}</Typography>}
        <Typography variant="body2" sx={{ fontWeight: 600, mt: 1.5 }}>{t('ins.history')}</Typography>
        {c.history.map((h, i) => (
          <Typography key={i} variant="body2" color="text.secondary">{formatDateTime(h.at, i18n.language)} · {t(`ins.status.${h.status}`)}{h.byName ? ` · ${h.byName}` : ''}{h.note ? ` — ${h.note}` : ''}</Typography>
        ))}
        {canManage && NEXT_STATUS[c.status].length > 0 && (
          <Box sx={{ mt: 2, p: 1.5, border: 1, borderColor: 'divider', borderRadius: 2 }}>
            <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap' }}>
              {NEXT_STATUS[c.status].map((s) => <Button key={s} size="small" variant={next === s ? 'contained' : 'outlined'} onClick={() => setNext(s)}>{t(`ins.to.${s}`)}</Button>)}
            </Stack>
            {next && (
              <Stack spacing={1.5} sx={{ mt: 1.5 }}>
                {(next === 'PARTIALLY_APPROVED' || next === 'PAID') && (
                  <TextField label={next === 'PAID' ? t('ins.paidAmount') : t('ins.approvedAmount')} value={amount} onChange={(e) => setAmount(e.target.value)}
                    helperText={next === 'PAID' ? t('ins.paidHint') : undefined} slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} />
                )}
                <TextField label={next === 'REJECTED' ? t('ins.rejectReason') : t('ins.note')} value={note} onChange={(e) => setNote(e.target.value)} required={next === 'REJECTED'} />
                <ErrorAlert error={m.error} />
                <Box><Button variant="contained" loading={m.isPending} disabled={(next === 'REJECTED' && !note.trim()) || (next === 'PARTIALLY_APPROVED' && !amount)} onClick={() => m.mutate()}>{t('common.save')}</Button></Box>
              </Stack>
            )}
          </Box>
        )}
      </DialogContent>
      <DialogActions><Button onClick={onClose}>{t('common.close')}</Button></DialogActions>
    </Dialog>
  );
}
