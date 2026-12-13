import { useEffect, useMemo, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Autocomplete, Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  IconButton, Menu, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import MoreVert from '@mui/icons-material/MoreVert';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { Can, useCan } from '@/permissions/Can';
import type { Medication, Prescription, RxAlert } from '@/types/api';
import { FREQUENCIES, ROUTES, rxApi, type RxItemInput } from './prescriptionsApi';
import { SafetyAlerts, alertText } from './SafetyAlerts';
import { RxSetsBar } from './RxSets';

/** Prescriptions of one visit: drafts are editable; finalized ones are read-only with print. */
export function VisitPrescriptions({ visitId }: { visitId: string }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const key = ['prescriptions', 'visit', visitId];
  const q = useQuery({ queryKey: key, queryFn: () => rxApi.forVisit(visitId) });
  const create = useMutation({ mutationFn: () => rxApi.create(visitId), onSuccess: () => qc.invalidateQueries({ queryKey: key }) });
  return (
    <Stack spacing={2}>
      <ErrorAlert error={q.error ?? create.error} />
      {(q.data ?? []).map((p) => p.status === 'DRAFT' ? <DraftEditor key={p.id} rx={p} onChanged={() => qc.invalidateQueries({ queryKey: ['prescriptions'] })} />
        : <PrescriptionSummary key={p.id} rx={p} />)}
      {q.isSuccess && q.data.length === 0 && <Typography color="text.secondary">{t('rx.none')}</Typography>}
      <Can perform="PRESCRIPTION_CREATE">
        <Box><Button variant="outlined" onClick={() => create.mutate()} disabled={create.isPending} loading={create.isPending}>{t('rx.new')}</Button></Box>
      </Can>
    </Stack>
  );
}

interface Row extends RxItemInput { key: string; label: string; verified: boolean; controlled?: boolean; ingredientsText?: string; ai?: boolean }

function toRow(i: Prescription['items'][number]): Row {
  return {
    key: i.id, label: i.displayName,
    medicationId: i.medicationId, displayName: i.medicationId ? undefined : i.displayName, dose: i.dose ?? '', route: i.route ?? '',
    frequency: i.frequency ?? '', duration: i.duration ?? '', quantity: i.quantity ?? '', instructions: i.instructions ?? '',
    asNeeded: i.asNeeded, verified: i.verified, controlled: i.controlled, ingredientsText: i.ingredients?.map((x) => x.name).join(' + '),
    ai: i.source === 'AI_SUGGESTED',
  };
}

function DraftEditor({ rx, onChanged }: { rx: Prescription; onChanged: () => void }) {
  const { t } = useTranslation();
  const canApprove = useCan('PRESCRIPTION_APPROVE');
  const [rows, setRows] = useState<Row[]>(rx.items.map(toRow));
  const [notes, setNotes] = useState(rx.notes ?? '');
  const [current, setCurrent] = useState(rx);
  const [acking, setAcking] = useState<RxAlert[] | null>(null);
  useEffect(() => { setCurrent(rx); }, [rx]);
  const dirty = useMemo(() => JSON.stringify(rows.map(strip)) !== JSON.stringify(rx.items.map(toRow).map(strip)) || notes !== (rx.notes ?? ''), [rows, notes, rx]);

  const save = useMutation({
    mutationFn: () => rxApi.save(rx.id, rows.map(strip), notes || undefined, current.version),
    onSuccess: (p) => { setCurrent(p); setRows(p.items.map(toRow)); onChanged(); },
  });
  const finalize = useMutation({
    mutationFn: async (acks: { code: string; reason: string }[]) => {
      const saved = dirty ? await rxApi.save(rx.id, rows.map(strip), notes || undefined, current.version) : current;
      return rxApi.finalize(rx.id, acks, saved.version);
    },
    onSuccess: () => { setAcking(null); onChanged(); },
    onError: (e) => {
      if (e instanceof ApiError && e.code === 'SAFETY_ACKNOWLEDGEMENT_REQUIRED') setAcking((e.details as { alerts: RxAlert[] }).alerts);
    },
  });
  const cancel = useMutation({ mutationFn: () => rxApi.cancel(rx.id), onSuccess: onChanged });
  const set = (i: number, patch: Partial<Row>) => setRows((r) => r.map((x, j) => (j === i ? { ...x, ...patch } : x)));
  const blocking = (current.safety?.alerts ?? []).filter((a) => a.level === 'BLOCKING');

  return (
    <Card variant="outlined">
      <CardContent>
        <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 1.5, flexWrap: 'wrap' }}>
          <Typography variant="h4" component="h3" sx={{ flex: 1 }}><bdi>{rx.prescriptionNumber}</bdi> · {t('rx.draft')}</Typography>
          <Button size="small" color="error" onClick={() => cancel.mutate()}>{t('rx.discard')}</Button>
        </Box>
        <Stack spacing={2}>
          {rows.map((r, i) => (
            <Box key={r.key} sx={{ border: 1, borderColor: 'divider', borderRadius: 2, p: 1.5 }}>
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 1, flexWrap: 'wrap' }}>
                <Typography sx={{ fontWeight: 600, flex: 1 }}>{r.label}</Typography>
                {r.ingredientsText && <Typography variant="body2" color="text.secondary">{r.ingredientsText}</Typography>}
                {!r.verified && <Chip size="small" color="warning" variant="outlined" label={t('rx.notInCatalogue')} />}
                {r.controlled && <Chip size="small" color="error" variant="outlined" label={t('rx.controlled')} />}
                {r.ai && <Chip size="small" variant="outlined" label={t('ai.suggestedBadge')} sx={{ borderColor: 'secondary.main' }} />}
                {r.medicationId && <Alternatives medicationId={r.medicationId}
                  onPick={(m) => set(i, { medicationId: m.id, label: `${m.brandName}`, ingredientsText: m.ingredients.map((x) => x.name).join(' + '), verified: true })} />}
                <IconButton aria-label={t('visits.remove')} onClick={() => setRows(rows.filter((_, j) => j !== i))}><DeleteOutline /></IconButton>
              </Box>
              <Box sx={{ display: 'grid', gap: 1, gridTemplateColumns: { xs: '1fr 1fr', md: '1fr 1fr 1.3fr 1fr' } }}>
                <TextField slotProps={{ htmlInput: { dir: 'auto' } }} label={t('rx.dose')} placeholder={t('rx.dosePh')} value={r.dose} onChange={(e) => set(i, { dose: e.target.value })} required />
                <Autocomplete freeSolo options={ROUTES} value={r.route ?? ''}
                  onInputChange={(_, v) => set(i, { route: fromLabel(v, ROUTES, (o) => t(`rx.route.${o}`, { defaultValue: o })) })}
                  getOptionLabel={(o) => t(`rx.route.${o}`, { defaultValue: o })}
                  renderInput={(p) => <TextField {...p} slotProps={{ ...p.slotProps, htmlInput: { ...p.slotProps.htmlInput, dir: 'auto' } }} label={t('rx.routeLabel')} required />} />
                <Autocomplete freeSolo options={FREQUENCIES} value={r.frequency ?? ''}
                  onInputChange={(_, v) => set(i, { frequency: fromLabel(v, FREQUENCIES, (o) => t(`rx.freq.${o}`, { defaultValue: o })) })}
                  getOptionLabel={(o) => t(`rx.freq.${o}`, { defaultValue: o })}
                  renderInput={(p) => <TextField {...p} slotProps={{ ...p.slotProps, htmlInput: { ...p.slotProps.htmlInput, dir: 'auto' } }} label={t('rx.frequency')} required />} />
                <TextField slotProps={{ htmlInput: { dir: 'auto' } }} label={t('rx.duration')} placeholder={t('rx.durationPh')} value={r.duration} onChange={(e) => set(i, { duration: e.target.value })} required />
                <TextField slotProps={{ htmlInput: { dir: 'auto' } }} label={t('rx.quantity')} value={r.quantity} onChange={(e) => set(i, { quantity: e.target.value })} />
                <TextField slotProps={{ htmlInput: { dir: 'auto' } }} label={t('rx.instructions')} placeholder={t('rx.instructionsPh')} value={r.instructions}
                  onChange={(e) => set(i, { instructions: e.target.value })} sx={{ gridColumn: { md: 'span 2' } }} />
                <FormControlLabel label={t('rx.asNeeded')} control={<Checkbox checked={r.asNeeded} onChange={(e) => set(i, { asNeeded: e.target.checked })} />} />
              </Box>
            </Box>
          ))}
          <RxSetsBar current={rows.map((r) => ({ ...strip(r), label: r.label }))} onApply={(items) => setRows((prev) => [...prev, ...items
            .filter((it) => !prev.some((p) => (it.medicationId && p.medicationId === it.medicationId) || (!it.medicationId && p.label === it.label)))
            .map((it) => ({ key: crypto.randomUUID(), label: it.label ?? '', medicationId: it.medicationId, displayName: it.medicationId ? undefined : it.label,
              verified: !!it.medicationId, dose: it.dose ?? '', route: it.route ?? '', frequency: it.frequency ?? '', duration: it.duration ?? '',
              quantity: it.quantity ?? '', instructions: it.instructions ?? '', asNeeded: it.asNeeded }))])} />
          <MedicationPicker onPick={(m) => setRows([...rows, {
            key: crypto.randomUUID(), label: m ? m.brandName : '', medicationId: m?.id, verified: !!m, controlled: m?.controlled,
            ingredientsText: m?.ingredients.map((x) => x.name).join(' + '), route: m?.defaultRoute ?? '', dose: '', frequency: '', duration: '', asNeeded: false,
          }])} onFreeText={(name) => setRows([...rows, { key: crypto.randomUUID(), label: name, displayName: name, verified: false, dose: '', route: '', frequency: '', duration: '', asNeeded: false }])} />
          <TextField slotProps={{ htmlInput: { dir: 'auto' } }} label={t('rx.notes')} value={notes} onChange={(e) => setNotes(e.target.value)} multiline minRows={2} />

          <Typography variant="h4" component="h4">{t('rx.safetyTitle')}</Typography>
          {dirty && <Typography variant="body2" color="text.secondary">{t('rx.saveToRecheck')}</Typography>}
          <SafetyAlerts alerts={current.safety?.alerts ?? []} demo={current.safety?.demoData} />
          <ErrorAlert error={save.error ?? (finalize.error instanceof ApiError && finalize.error.code === 'SAFETY_ACKNOWLEDGEMENT_REQUIRED' ? null : finalize.error) ?? cancel.error} />
          <Box sx={{ display: 'flex', gap: 1.5, flexWrap: 'wrap' }}>
            <Button variant="outlined" onClick={() => save.mutate()} disabled={save.isPending} loading={save.isPending}>{t('rx.saveAndCheck')}</Button>
            {canApprove ? (
              <Button variant="contained" disabled={rows.length === 0 || finalize.isPending} loading={finalize.isPending}
                onClick={() => (blocking.length && !dirty ? setAcking(blocking) : finalize.mutate([]))}>{t('rx.finalize')}</Button>
            ) : (
              <Typography variant="body2" color="text.secondary" sx={{ alignSelf: 'center' }}>{t('rx.doctorApproves')}</Typography>
            )}
          </Box>
        </Stack>
      </CardContent>
      {acking && <AcknowledgeDialog alerts={acking} pending={finalize.isPending} onClose={() => setAcking(null)} onConfirm={(acks) => finalize.mutate(acks)} />}
    </Card>
  );
}

/** The box shows translated labels; store the canonical option (e.g. "oral"), or the free text the doctor typed. */
function fromLabel(v: string, options: string[], label: (o: string) => string) {
  return options.find((o) => label(o) === v || o === v) ?? v;
}

function strip(r: Row): RxItemInput {
  return { medicationId: r.medicationId, displayName: r.medicationId ? undefined : r.displayName, dose: r.dose, route: r.route,
    frequency: r.frequency, duration: r.duration, quantity: r.quantity, instructions: r.instructions, asNeeded: r.asNeeded };
}

function MedicationPicker({ onPick, onFreeText }: { onPick: (m: Medication | null) => void; onFreeText: (name: string) => void }) {
  const { t, i18n } = useTranslation();
  const [input, setInput] = useState('');
  const [q, setQ] = useState('');
  useEffect(() => { const id = setTimeout(() => setQ(input.trim()), 250); return () => clearTimeout(id); }, [input]);
  const s = useQuery({ queryKey: ['med-search', q], queryFn: () => rxApi.search(q), enabled: q.length >= 2 });
  return (
    <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
      <Autocomplete sx={{ flex: 1, minWidth: 260 }} options={s.data ?? []} filterOptions={(x) => x} value={null} inputValue={input}
        onInputChange={(_, v) => setInput(v)} onChange={(_, m) => { if (m) { onPick(m); setInput(''); } }}
        getOptionLabel={(m) => m.brandName} loading={s.isFetching}
        noOptionsText={q.length < 2 ? t('rx.typeToSearch') : t('rx.noMatch')}
        renderOption={(props, m) => (
          <li {...props} key={m.id}>
            <Box>
              <Typography sx={{ fontWeight: 500 }}>{i18n.language === 'ar' && m.brandNameAr ? m.brandNameAr : m.brandName}</Typography>
              <Typography variant="body2" color="text.secondary">{m.ingredients.map((x) => `${x.name} ${x.strength ?? ''}`).join(' + ')} · {t(`rx.form.${m.form}`, { defaultValue: m.form })}</Typography>
            </Box>
          </li>
        )}
        renderInput={(p) => <TextField {...p} label={t('rx.addMedicine')} placeholder={t('rx.searchPh')} />} />
      {q.length >= 2 && s.isSuccess && (
        <Button onClick={() => { onFreeText(input.trim()); setInput(''); }}>{t('rx.addFreeText', { name: input.trim() })}</Button>
      )}
    </Box>
  );
}

function Alternatives({ medicationId, onPick }: { medicationId: string; onPick: (m: Medication) => void }) {
  const { t } = useTranslation();
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);
  const q = useQuery({ queryKey: ['alternatives', medicationId], queryFn: () => rxApi.alternatives(medicationId), enabled: !!anchor });
  return (
    <>
      <IconButton aria-label={t('rx.alternatives')} onClick={(e) => setAnchor(e.currentTarget)}><MoreVert /></IconButton>
      <Menu anchorEl={anchor} open={!!anchor} onClose={() => setAnchor(null)}>
        <MenuItem disabled><Typography variant="body2">{t('rx.alternatives')}</Typography></MenuItem>
        {q.isSuccess && q.data.length === 0 && <MenuItem disabled>{t('rx.noAlternatives')}</MenuItem>}
        {(q.data ?? []).map((m) => <MenuItem key={m.id} onClick={() => { onPick(m); setAnchor(null); }}>{m.brandName}</MenuItem>)}
      </Menu>
    </>
  );
}

function AcknowledgeDialog({ alerts, pending, onClose, onConfirm }: {
  alerts: RxAlert[]; pending: boolean; onClose: () => void; onConfirm: (acks: { code: string; reason: string }[]) => void;
}) {
  const { t } = useTranslation();
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const ok = alerts.every((a) => (reasons[a.code] ?? '').trim().length >= 3);
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('rx.ackTitle')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <Typography color="text.secondary">{t('rx.ackBody')}</Typography>
          {alerts.map((a) => (
            <Box key={a.code}>
              <Typography sx={{ fontWeight: 600, color: 'error.main', mb: 0.75 }}>{alertText(a, t)}</Typography>
              <TextField label={t('rx.ackReason')} value={reasons[a.code] ?? ''} onChange={(e) => setReasons({ ...reasons, [a.code]: e.target.value })}
                multiline minRows={2} />
            </Box>
          ))}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('rx.reviewAgain')}</Button>
        <Button variant="contained" color="error" disabled={!ok || pending}
          onClick={() => onConfirm(alerts.map((a) => ({ code: a.code, reason: reasons[a.code].trim() })))}>{t('rx.ackConfirm')}</Button>
      </DialogActions>
    </Dialog>
  );
}

export function PrescriptionSummary({ rx, printHref }: { rx: Prescription; printHref?: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canApprove = useCan('PRESCRIPTION_APPROVE');
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState('');
  const cancel = useMutation({ mutationFn: () => rxApi.cancel(rx.id, reason), onSuccess: () => { setCancelling(false); void qc.invalidateQueries({ queryKey: ['prescriptions'] }); } });
  return (
    <Card variant="outlined" sx={{ opacity: rx.status === 'CANCELLED' ? 0.6 : 1 }}>
      <CardContent>
        <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, flexWrap: 'wrap', mb: 1 }}>
          <Typography sx={{ fontWeight: 600, flex: 1 }}>
            <bdi>{rx.prescriptionNumber}</bdi> · {rx.finalizedByName ?? rx.createdByName} · {formatDateTime(rx.finalizedAt ?? rx.createdAt, i18n.language)}
          </Typography>
          <Chip size="small" color={rx.status === 'FINALIZED' ? 'success' : rx.status === 'CANCELLED' ? 'default' : 'warning'} label={t(`rx.status.${rx.status}`)} />
          {rx.status === 'FINALIZED' && <Button size="small" component={RouterLink} to={printHref ?? `/prescriptions/${rx.id}/print`}>{t('rx.print')}</Button>}
          {rx.status === 'FINALIZED' && canApprove && <Button size="small" color="error" onClick={() => setCancelling(true)}>{t('rx.cancel')}</Button>}
        </Box>
        <Stack spacing={0.5}>
          {rx.items.map((i) => (
            <Typography key={i.id}>• <b>{i.displayName}</b> — {[i.dose, i.route && t(`rx.route.${i.route}`, { defaultValue: i.route }), i.frequency && t(`rx.freq.${i.frequency}`, { defaultValue: i.frequency }), i.duration].filter(Boolean).join(' · ')}{i.asNeeded && ` (${t('rx.asNeeded')})`}</Typography>
          ))}
        </Stack>
        {rx.acknowledgements.length > 0 && (
          <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{t('rx.acknowledged', { count: rx.acknowledgements.length })}</Typography>
        )}
        {rx.cancelReason && <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{t('rx.cancelledBecause', { reason: rx.cancelReason })}</Typography>}
      </CardContent>
      <Dialog open={cancelling} onClose={() => setCancelling(false)} maxWidth="xs" fullWidth>
        <DialogTitle>{t('rx.cancelTitle')}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <ErrorAlert error={cancel.error} />
            <TextField label={t('rx.cancelReason')} value={reason} onChange={(e) => setReason(e.target.value)} autoFocus />
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setCancelling(false)}>{t('common.back')}</Button>
          <Button color="error" variant="contained" disabled={!reason.trim() || cancel.isPending} loading={cancel.isPending} onClick={() => cancel.mutate()}>{t('rx.cancel')}</Button>
        </DialogActions>
      </Dialog>
    </Card>
  );
}
