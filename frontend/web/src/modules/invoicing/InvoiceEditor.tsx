import { useMemo, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Divider, IconButton, MenuItem, Stack, Table,
  TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import Add from '@mui/icons-material/Add';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import PrintOutlined from '@mui/icons-material/PrintOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { PatientPicker } from '@/components/PatientPicker';
import { formatDate, formatDateTime } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney, toMajor, toMinor } from '@/modules/payments/money';
import type { PatientSummary } from '@/types/api';
import { catalogApi, invoiceApi, type Invoice, type PayMethod, type ServiceItem } from './invoicingApi';
import { invoiceTotals, lineTotals } from './invoiceMath';

interface DraftLine { serviceId?: string; description: string; quantity: number; unitPrice: string; discount: string; taxRatePercent: number }
const METHODS: PayMethod[] = ['CASH', 'CARD', 'WALLET', 'INSTAPAY', 'BANK_TRANSFER', 'OTHER'];

export function statusColor(s: Invoice['status']) {
  return s === 'PAID' ? 'success' : s === 'PARTIALLY_PAID' ? 'warning' : s === 'ISSUED' ? 'info' : s === 'VOID' ? 'default' : 'secondary';
}

/** New invoice or a draft: patient, price list, lines from the catalog (or free text), totals with VAT. */
export function InvoiceEditor({ invoice, patient: fixedPatient, appointmentId, onClose, onSaved }: {
  invoice?: Invoice; patient?: { id: string; name: string }; appointmentId?: string; onClose: () => void; onSaved: (inv: Invoice) => void;
}) {
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const currency = invoice?.currency ?? clinic?.currency ?? 'EGP';
  const services = useQuery({ queryKey: ['catalog', clinic?.id], queryFn: catalogApi.list, enabled: !!clinic });
  const active = (services.data ?? []).filter((s) => s.active);
  const lists = useMemo(() => Array.from(new Set(active.flatMap((s) => s.prices.map((p) => p.list)))), [active]);
  const [patient, setPatient] = useState<PatientSummary | null>(null);
  const [priceList, setPriceList] = useState(invoice?.priceList ?? '');
  const [note, setNote] = useState(invoice?.note ?? '');
  const [lines, setLines] = useState<DraftLine[]>(() => (invoice?.lines ?? []).map((l) => ({
    serviceId: l.serviceId, description: l.description, quantity: l.quantity, unitPrice: toMajor(l.unitPriceMinor, currency),
    discount: l.discountMinor ? toMajor(l.discountMinor, currency) : '', taxRatePercent: l.taxRatePercent,
  })));
  const priceOf = (s: ServiceItem) => s.prices.find((p) => p.list.toLowerCase() === priceList.trim().toLowerCase())?.priceMinor ?? s.priceMinor;
  const addService = (s: ServiceItem | null) => {
    if (!s) return;
    setLines([...lines, { serviceId: s.id, description: i18n.language === 'ar' && s.nameAr ? s.nameAr : s.name, quantity: 1, unitPrice: toMajor(priceOf(s), currency), discount: '', taxRatePercent: s.taxRatePercent }]);
  };
  const minorLines = lines.map((l) => ({ unitPriceMinor: toMinor(l.unitPrice || '0', currency) || 0, quantity: l.quantity, discountMinor: toMinor(l.discount || '0', currency) || 0, taxRatePercent: l.taxRatePercent }));
  const totals = invoiceTotals(minorLines);
  const money = (v: number) => formatMoney(v, currency, i18n.language);
  const patientId = invoice?.patientId ?? fixedPatient?.id ?? patient?.id;
  const save = useMutation({
    mutationFn: async (issue: boolean) => {
      const body = {
        patientId, appointmentId, priceList: priceList || undefined, note: note || undefined,
        lines: lines.map((l, i) => ({ serviceId: l.serviceId, description: l.description, quantity: l.quantity, unitPriceMinor: minorLines[i].unitPriceMinor,
          discountMinor: minorLines[i].discountMinor || undefined, taxRatePercent: l.taxRatePercent })),
      };
      let inv = invoice ? await invoiceApi.update(invoice.id, body) : await invoiceApi.create(body);
      if (issue) inv = await invoiceApi.issue(inv.id);
      return inv;
    },
    onSuccess: onSaved,
  });
  const set = (i: number, patch: Partial<DraftLine>) => setLines(lines.map((x, j) => (j === i ? { ...x, ...patch } : x)));
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{invoice ? t('invoices.editDraft') : t('invoices.new')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={save.error ?? services.error} />
          {invoice || fixedPatient ? <Typography><b>{t('invoices.patient')}:</b> {invoice?.patientName ?? fixedPatient?.name}</Typography>
            : <PatientPicker value={patient} onChange={setPatient} />}
          <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 2fr' } }}>
            <Autocomplete freeSolo options={lists} value={priceList} onInputChange={(_, v) => setPriceList(v)}
              renderInput={(p) => <TextField {...p} label={t('invoices.priceList')} helperText={t('invoices.priceListHelp')} />} />
            <Autocomplete options={active} value={null} onChange={(_, v) => addService(v)} blurOnSelect clearOnBlur
              getOptionLabel={(s) => `${s.code} — ${i18n.language === 'ar' && s.nameAr ? s.nameAr : s.name} (${money(priceOf(s))})`}
              renderInput={(p) => <TextField {...p} label={t('invoices.addService')} />}
              noOptionsText={t('invoices.noServices')} />
          </Box>
          {services.isSuccess && active.length === 0 && <Alert severity="info">{t('invoices.setUpServices')}</Alert>}
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead><TableRow>
                <TableCell>{t('invoices.description')}</TableCell><TableCell width={80}>{t('invoices.qty')}</TableCell>
                <TableCell width={120}>{t('invoices.unitPrice')}</TableCell><TableCell width={110}>{t('invoices.discount')}</TableCell>
                <TableCell width={70}>{t('services.vat')}</TableCell><TableCell align="right">{t('invoices.lineTotal')}</TableCell><TableCell />
              </TableRow></TableHead>
              <TableBody>
                {lines.map((l, i) => (
                  <TableRow key={i}>
                    <TableCell><TextField size="small" fullWidth value={l.description} onChange={(e) => set(i, { description: e.target.value })} /></TableCell>
                    <TableCell><TextField size="small" value={l.quantity} slotProps={{ htmlInput: { inputMode: 'numeric' } }}
                      onChange={(e) => set(i, { quantity: Math.max(1, Number(e.target.value.replace(/\D/g, '')) || 1) })} /></TableCell>
                    <TableCell><TextField size="small" value={l.unitPrice} slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} onChange={(e) => set(i, { unitPrice: e.target.value })} /></TableCell>
                    <TableCell><TextField size="small" value={l.discount} slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} onChange={(e) => set(i, { discount: e.target.value })} /></TableCell>
                    <TableCell>{l.taxRatePercent}%</TableCell>
                    <TableCell align="right">{money(lineTotals(minorLines[i].unitPriceMinor, l.quantity, minorLines[i].discountMinor, l.taxRatePercent).total)}</TableCell>
                    <TableCell><IconButton size="small" aria-label={t('services.remove')} onClick={() => setLines(lines.filter((_, j) => j !== i))}><DeleteOutline /></IconButton></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
          <Box><Button size="small" startIcon={<Add />} onClick={() => setLines([...lines, { description: '', quantity: 1, unitPrice: '', discount: '', taxRatePercent: 0 }])}>{t('invoices.freeLine')}</Button></Box>
          <TotalsBox currency={currency} subtotal={totals.subtotal} discount={totals.discount} tax={totals.tax} total={totals.total} />
          <TextField label={t('invoices.note')} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button disabled={!patientId || lines.length === 0 || save.isPending} onClick={() => save.mutate(false)}>{t('invoices.saveDraft')}</Button>
        <Button variant="contained" disabled={!patientId || lines.length === 0} loading={save.isPending} onClick={() => save.mutate(true)}>{t('invoices.issue')}</Button>
      </DialogActions>
    </Dialog>
  );
}

export function TotalsBox({ currency, subtotal, discount, tax, total, paid, balance }: { currency: string; subtotal: number; discount: number; tax: number; total: number; paid?: number; balance?: number }) {
  const { t, i18n } = useTranslation();
  const money = (v: number) => formatMoney(v, currency, i18n.language);
  const row = (label: string, v: number, bold = false) => (
    <Stack direction="row" sx={{ justifyContent: 'space-between' }}><Typography sx={{ fontWeight: bold ? 700 : 400 }}>{label}</Typography><Typography sx={{ fontWeight: bold ? 700 : 400 }}>{money(v)}</Typography></Stack>
  );
  return (
    <Box sx={{ maxWidth: 320, width: '100%', alignSelf: 'flex-end' }}>
      {row(t('invoices.subtotal'), subtotal)}
      {discount > 0 && row(t('invoices.discount'), -discount)}
      {row(t('invoices.vatTotal'), tax)}
      <Divider sx={{ my: 0.5 }} />
      {row(t('invoices.total'), total, true)}
      {paid !== undefined && row(t('invoices.paid'), paid)}
      {balance !== undefined && row(t('invoices.balance'), balance, true)}
    </Box>
  );
}

/** An issued invoice: payments, instalments, void, print. */
export function InvoiceDetail({ id, onClose }: { id: string; onClose: () => void }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canManage = useCan('CASH_MANAGE');
  const q = useQuery({ queryKey: ['invoice', id], queryFn: () => invoiceApi.get(id) });
  const [editing, setEditing] = useState(false);
  const [amount, setAmount] = useState('');
  const [method, setMethod] = useState<PayMethod>('CASH');
  const [plan, setPlan] = useState({ count: '3', first: new Date().toISOString().slice(0, 10) });
  const [reason, setReason] = useState('');
  const [voiding, setVoiding] = useState<string | 'invoice' | null>(null);
  const done = (inv: Invoice) => { qc.setQueryData(['invoice', id], inv); void qc.invalidateQueries({ queryKey: ['invoices'] }); void qc.invalidateQueries({ queryKey: ['statement'] }); };
  const inv = q.data;
  const currency = inv?.currency ?? 'EGP';
  const money = (v: number) => formatMoney(v, currency, i18n.language);
  const pay = useMutation({ mutationFn: () => invoiceApi.pay(id, toMinor(amount, currency), method), onSuccess: (x) => { done(x); setAmount(''); } });
  const issue = useMutation({ mutationFn: () => invoiceApi.issue(id), onSuccess: done });
  const instal = useMutation({ mutationFn: () => invoiceApi.plan(id, Number(plan.count), plan.first), onSuccess: done });
  const doVoid = useMutation({
    mutationFn: () => voiding === 'invoice' ? invoiceApi.void(id, reason) : invoiceApi.voidPayment(id, voiding!, reason),
    onSuccess: (x) => { done(x); setVoiding(null); setReason(''); },
  });
  if (editing && inv) return <InvoiceEditor invoice={inv} onClose={() => setEditing(false)} onSaved={(x) => { done(x); setEditing(false); }} />;
  const open = inv && (inv.status === 'ISSUED' || inv.status === 'PARTIALLY_PAID');
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
        <Box sx={{ flex: 1 }}>{inv?.number ?? t('invoices.draft')} — {inv?.patientName}</Box>
        {inv && <Chip color={statusColor(inv.status)} label={t(`invoices.status.${inv.status}`)} />}
        {inv?.number && <IconButton aria-label={t('invoices.print')} onClick={() => window.open(`/invoices/${id}/print`, '_blank')}><PrintOutlined /></IconButton>}
      </DialogTitle>
      <DialogContent>
        <ErrorAlert error={q.error ?? pay.error ?? issue.error ?? instal.error ?? doVoid.error} />
        {inv && (
          <Stack spacing={2}>
            <Typography color="text.secondary">
              <bdi>{inv.medicalRecordNumber}</bdi>{inv.issuedAt && <> · {t('invoices.issuedOn')} {formatDate(inv.issuedAt, i18n.language)}</>}
              {inv.dueDate && <> · {t('invoices.due')} {formatDate(inv.dueDate, i18n.language)}</>}{inv.priceList && <> · {inv.priceList}</>}
            </Typography>
            <Table size="small">
              <TableHead><TableRow><TableCell>{t('invoices.description')}</TableCell><TableCell>{t('invoices.qty')}</TableCell><TableCell align="right">{t('invoices.unitPrice')}</TableCell><TableCell align="right">{t('services.vat')}</TableCell><TableCell align="right">{t('invoices.lineTotal')}</TableCell></TableRow></TableHead>
              <TableBody>{inv.lines.map((l, i) => (
                <TableRow key={i}><TableCell>{l.description}{l.discountMinor > 0 && <Typography variant="body2" color="text.secondary">{t('invoices.discount')}: {money(l.discountMinor)}</Typography>}</TableCell>
                  <TableCell>{l.quantity}</TableCell><TableCell align="right">{money(l.unitPriceMinor)}</TableCell><TableCell align="right">{money(l.taxMinor)}</TableCell><TableCell align="right">{money(l.totalMinor)}</TableCell></TableRow>
              ))}</TableBody>
            </Table>
            <TotalsBox currency={currency} subtotal={inv.subtotalMinor} discount={inv.discountMinor} tax={inv.taxMinor} total={inv.totalMinor} paid={inv.paidMinor} balance={inv.balanceMinor} />
            {inv.etaReceipt && (
              <Alert severity={inv.etaReceipt.status === 'REJECTED' || inv.etaReceipt.status === 'FAILED' ? 'error' : 'info'}>
                {t(`invoices.eta.${inv.etaReceipt.status}`)}{inv.etaReceipt.uuid && <> — <bdi dir="ltr">{inv.etaReceipt.uuid.slice(0, 16)}…</bdi></>}{inv.etaReceipt.error && <> — {inv.etaReceipt.error}</>}
              </Alert>
            )}
            {inv.instalments.length > 0 && (
              <Box>
                <Typography variant="subtitle2" sx={{ mb: 0.5 }}>{t('invoices.instalments')}</Typography>
                {inv.instalments.map((x, i) => (
                  <Stack key={i} direction="row" spacing={2} sx={{ py: 0.25 }}>
                    <Typography sx={{ minWidth: 110 }}>{formatDate(x.dueDate, i18n.language)}</Typography>
                    <Typography sx={{ minWidth: 110 }}>{money(x.amountMinor)}</Typography>
                    <Chip size="small" color={x.paidMinor >= x.amountMinor ? 'success' : x.paidMinor > 0 ? 'warning' : new Date(x.dueDate) < new Date() ? 'error' : 'default'}
                      label={x.paidMinor >= x.amountMinor ? t('invoices.status.PAID') : x.paidMinor > 0 ? `${t('invoices.paid')} ${money(x.paidMinor)}` : t('invoices.unpaid')} />
                  </Stack>
                ))}
              </Box>
            )}
            {inv.payments.length > 0 && (
              <Box>
                <Typography variant="subtitle2" sx={{ mb: 0.5 }}>{t('invoices.payments')}</Typography>
                {inv.payments.map((p) => (
                  <Stack key={p.cashEntryId} direction="row" spacing={2} sx={{ alignItems: 'center', py: 0.25, opacity: p.voided ? 0.5 : 1 }}>
                    <Typography sx={{ minWidth: 150 }}>{formatDateTime(p.at, i18n.language)}</Typography>
                    <Typography sx={{ minWidth: 110, textDecoration: p.voided ? 'line-through' : undefined }}>{money(p.amountMinor)}</Typography>
                    <Typography sx={{ flex: 1 }}>{t(`cash.methods.${p.method}`)}{p.receiptNumber && <> · #{p.receiptNumber}</>}{p.voided && <> · {p.voidReason}</>}</Typography>
                    {canManage && !p.voided && <Button size="small" color="error" onClick={() => setVoiding(p.cashEntryId)}>{t('cash.void')}</Button>}
                  </Stack>
                ))}
              </Box>
            )}
            {canManage && open && (
              <Box sx={{ p: 2, borderRadius: 2, bgcolor: 'action.hover' }}>
                <Typography variant="subtitle2" sx={{ mb: 1 }}>{t('invoices.takePayment')}</Typography>
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
                  <TextField size="small" label={t('cash.amount')} value={amount} onChange={(e) => setAmount(e.target.value)} slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} />
                  <TextField size="small" select label={t('cash.method')} value={method} onChange={(e) => setMethod(e.target.value as PayMethod)} sx={{ minWidth: 150 }}>
                    {METHODS.map((m) => <MenuItem key={m} value={m}>{t(`cash.methods.${m}`)}</MenuItem>)}
                  </TextField>
                  <Button size="small" onClick={() => setAmount(toMajor(inv.balanceMinor, currency))}>{t('invoices.fullBalance')}</Button>
                  <Button variant="contained" disabled={!amount} loading={pay.isPending} onClick={() => pay.mutate()}>{t('invoices.receive')}</Button>
                </Stack>
                <Typography variant="subtitle2" sx={{ mt: 2, mb: 1 }}>{t('invoices.splitInto')}</Typography>
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
                  <TextField size="small" select label={t('invoices.instalmentCount')} value={plan.count} onChange={(e) => setPlan({ ...plan, count: e.target.value })} sx={{ minWidth: 140 }}>
                    {[1, 2, 3, 4, 6, 9, 12].map((n) => <MenuItem key={n} value={String(n)}>{n === 1 ? t('invoices.noPlan') : n}</MenuItem>)}
                  </TextField>
                  <TextField size="small" type="date" label={t('invoices.firstDue')} value={plan.first} onChange={(e) => setPlan({ ...plan, first: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
                  <Button onClick={() => instal.mutate()} loading={instal.isPending}>{t('invoices.setPlan')}</Button>
                </Stack>
              </Box>
            )}
            {voiding && (
              <Stack direction="row" spacing={1}>
                <TextField size="small" fullWidth label={t('cash.voidReason')} value={reason} onChange={(e) => setReason(e.target.value)} />
                <Button color="error" variant="contained" disabled={!reason.trim()} loading={doVoid.isPending} onClick={() => doVoid.mutate()}>{t('cash.void')}</Button>
                <Button onClick={() => setVoiding(null)}>{t('common.cancel')}</Button>
              </Stack>
            )}
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        {canManage && inv?.status === 'DRAFT' && <Button onClick={() => setEditing(true)}>{t('common.edit')}</Button>}
        {canManage && inv?.status === 'DRAFT' && <Button variant="contained" loading={issue.isPending} onClick={() => issue.mutate()}>{t('invoices.issue')}</Button>}
        {canManage && inv && inv.status !== 'VOID' && inv.paidMinor === 0 && <Button color="error" onClick={() => setVoiding('invoice')}>{t('invoices.voidInvoice')}</Button>}
        <Button onClick={onClose}>{t('common.close')}</Button>
      </DialogActions>
    </Dialog>
  );
}
