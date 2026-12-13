import { useState } from 'react';
import { Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, MenuItem, Stack, TextField, Typography } from '@mui/material';
import Add from '@mui/icons-material/Add';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney } from '@/modules/payments/money';
import { ClaimDialog } from './InsurancePage';
import { insuranceApi, type Claim, type Coverage } from './insuranceApi';

/** On the patient's page: insurance coverage, claims, and making a new claim. */
export function PatientInsuranceCard({ patientId }: { patientId: string }) {
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const canView = useCan('INSURANCE_VIEW');
  const canManage = useCan('INSURANCE_MANAGE');
  const cov = useQuery({ queryKey: ['ins-coverage', clinic?.id, patientId], queryFn: () => insuranceApi.coverage(patientId), enabled: !!clinic && canView });
  const claims = useQuery({ queryKey: ['ins-claims', clinic?.id, 'patient', patientId], queryFn: () => insuranceApi.claims(undefined, patientId), enabled: !!clinic && canView });
  const [adding, setAdding] = useState(false);
  const [claimFor, setClaimFor] = useState<Coverage | null>(null);
  const [open, setOpen] = useState<Claim | null>(null);
  if (!canView) return null;
  const list = cov.data ?? [];
  return (
    <Card>
      <CardContent>
        <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
          <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('ins.patientTitle')}</Typography>
          {canManage && <Button size="small" startIcon={<Add />} onClick={() => setAdding(true)}>{t('ins.addCoverage')}</Button>}
        </Stack>
        <ErrorAlert error={cov.error ?? claims.error} />
        {cov.isSuccess && list.length === 0 && <Typography color="text.secondary">{t('ins.noCoverage')}</Typography>}
        <Stack spacing={1}>
          {list.map((c) => (
            <Box key={c.id} sx={{ p: 1.25, border: 1, borderColor: 'divider', borderRadius: 2, display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap', opacity: c.active ? 1 : 0.6 }}>
              <Box sx={{ flex: 1 }}>
                <Typography sx={{ fontWeight: 600 }}>{c.companyName}{c.planName ? ` · ${c.planName}` : ''}</Typography>
                <Typography variant="body2" color="text.secondary"><bdi>{c.memberNumber}</bdi>{c.validTo ? ` · ${t('ins.until', { date: formatDate(c.validTo, i18n.language) })}` : ''}{c.coveragePercent != null ? ` · ${c.coveragePercent}%` : ''}</Typography>
              </Box>
              {canManage && c.active && <Button size="small" variant="outlined" onClick={() => setClaimFor(c)}>{t('ins.newClaim')}</Button>}
            </Box>
          ))}
        </Stack>
        {(claims.data ?? []).length > 0 && (
          <>
            <Typography variant="body2" sx={{ fontWeight: 600, mt: 2, mb: 0.5 }}>{t('ins.claims')}</Typography>
            <Stack spacing={0.5}>
              {claims.data!.map((c) => (
                <Stack key={c.id} direction="row" sx={{ gap: 1, alignItems: 'center', cursor: 'pointer' }} onClick={() => setOpen(c)}>
                  <Typography variant="body2" sx={{ flex: 1 }}><bdi>{c.claimNumber}</bdi> · {formatMoney(c.claimedMinor, c.currency, i18n.language)}</Typography>
                  <Chip size="small" label={t(`ins.status.${c.status}`)} />
                </Stack>
              ))}
            </Stack>
          </>
        )}
      </CardContent>
      {adding && <CoverageDialog patientId={patientId} onClose={() => setAdding(false)} />}
      {claimFor && <NewClaimDialog patientId={patientId} coverage={claimFor} onClose={() => setClaimFor(null)} onCreated={(c) => { setClaimFor(null); setOpen(c); }} />}
      {open && <ClaimDialog claim={open} onClose={() => setOpen(null)} />}
    </Card>
  );
}

function CoverageDialog({ patientId, onClose }: { patientId: string; onClose: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const companies = useQuery({ queryKey: ['ins-companies'], queryFn: insuranceApi.companies });
  const [f, setF] = useState({ companyId: '', memberNumber: '', planName: '', coveragePercent: '', validFrom: '', validTo: '' });
  const m = useMutation({
    mutationFn: () => insuranceApi.saveCoverage(patientId, { companyId: f.companyId, memberNumber: f.memberNumber, planName: f.planName || undefined,
      coveragePercent: f.coveragePercent ? Number(f.coveragePercent) : undefined, validFrom: f.validFrom || undefined, validTo: f.validTo || undefined }),
    onSuccess: () => { void qc.invalidateQueries({ queryKey: ['ins-coverage'] }); onClose(); },
  });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t('ins.addCoverage')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <TextField select label={t('ins.company')} value={f.companyId} onChange={(e) => setF({ ...f, companyId: e.target.value })}
            helperText={companies.isSuccess && companies.data.length === 0 ? t('ins.addCompanyFirst') : undefined}>
            {(companies.data ?? []).filter((c) => c.active).map((c) => <MenuItem key={c.id} value={c.id}>{c.name} ({c.defaultCoveragePercent}%)</MenuItem>)}
          </TextField>
          <TextField label={t('ins.memberNumber')} value={f.memberNumber} onChange={(e) => setF({ ...f, memberNumber: e.target.value })} slotProps={{ htmlInput: { dir: 'ltr' } }} />
          <TextField label={t('ins.plan')} value={f.planName} onChange={(e) => setF({ ...f, planName: e.target.value })} />
          <TextField label={t('ins.percentOverride')} value={f.coveragePercent} onChange={(e) => setF({ ...f, coveragePercent: e.target.value.replace(/\D/g, '') })}
            helperText={t('ins.percentOverrideHint')} slotProps={{ htmlInput: { inputMode: 'numeric', dir: 'ltr' } }} />
          <Stack direction="row" spacing={1}>
            <TextField type="date" label={t('ins.from')} value={f.validFrom} onChange={(e) => setF({ ...f, validFrom: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField type="date" label={t('ins.to_')} value={f.validTo} onChange={(e) => setF({ ...f, validTo: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          <ErrorAlert error={m.error} />
        </Stack>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>{t('common.cancel')}</Button><Button variant="contained" disabled={!f.companyId || !f.memberNumber.trim()} loading={m.isPending} onClick={() => m.mutate()}>{t('common.save')}</Button></DialogActions>
    </Dialog>
  );
}

function NewClaimDialog({ patientId, coverage, onClose, onCreated }: { patientId: string; coverage: Coverage; onClose: () => void; onCreated: (c: Claim) => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const [lines, setLines] = useState([{ description: t('ins.consultation'), amount: '' }]);
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const valid = lines.every((l) => l.description.trim() && Number(l.amount) > 0);
  const m = useMutation({
    mutationFn: () => insuranceApi.createClaim({ patientId, coverageId: coverage.id, serviceDate: date,
      lines: lines.map((l) => ({ description: l.description.trim(), amountMinor: Math.round(Number(l.amount) * 100) })) }),
    onSuccess: (c) => { void qc.invalidateQueries({ queryKey: ['ins-claims'] }); void qc.invalidateQueries({ queryKey: ['ins-summary'] }); onCreated(c); },
  });
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('ins.newClaim')} — {coverage.companyName}</DialogTitle>
      <DialogContent>
        <Stack spacing={1.5} sx={{ pt: 1 }}>
          <TextField type="date" label={t('ins.serviceDate')} value={date} onChange={(e) => setDate(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} sx={{ maxWidth: 220 }} />
          {lines.map((l, i) => (
            <Stack key={i} direction="row" spacing={1}>
              <TextField label={t('ins.service')} value={l.description} onChange={(e) => setLines(lines.map((x, j) => j === i ? { ...x, description: e.target.value } : x))} />
              <TextField label={t('ins.amount')} value={l.amount} onChange={(e) => setLines(lines.map((x, j) => j === i ? { ...x, amount: e.target.value } : x))}
                sx={{ width: 140, flexShrink: 0 }} slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} />
              <IconButton aria-label={t('visits.remove')} disabled={lines.length === 1} onClick={() => setLines(lines.filter((_, j) => j !== i))}><DeleteOutline /></IconButton>
            </Stack>
          ))}
          <Box><Button size="small" startIcon={<Add />} onClick={() => setLines([...lines, { description: '', amount: '' }])}>{t('ins.addService')}</Button></Box>
          <Typography variant="body2" color="text.secondary">{t('ins.splitHint')}</Typography>
          <ErrorAlert error={m.error} />
        </Stack>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>{t('common.cancel')}</Button><Button variant="contained" disabled={!valid} loading={m.isPending} onClick={() => m.mutate()}>{t('ins.createClaim')}</Button></DialogActions>
    </Dialog>
  );
}
