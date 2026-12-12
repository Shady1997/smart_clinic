import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, InputAdornment, Skeleton, Stack,
  Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import ChevronLeft from '@mui/icons-material/ChevronLeft';
import ChevronRight from '@mui/icons-material/ChevronRight';
import AddCardOutlined from '@mui/icons-material/AddCardOutlined';
import RemoveCircleOutline from '@mui/icons-material/RemoveCircleOutlineOutlined';
import ReceiptLongOutlined from '@mui/icons-material/ReceiptLongOutlined';
import BlockOutlined from '@mui/icons-material/BlockOutlined';
import LockOutlined from '@mui/icons-material/LockOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { formatMoney, toMinor } from '@/modules/payments/money';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import type { CashEntry, CashType } from '@/types/api';
import { cashApi } from './cashApi';
import { EntryDialog } from './EntryDialog';

const shift = (date: string, days: number) => {
  const d = new Date(`${date}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
};

/** The clinic's cash desk (الخزنة): today's receipts and expenses, totals by payment method, and closing the day. */
export function CashDeskPage() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canManage = useCan('CASH_MANAGE');
  const [date, setDate] = useState<string | undefined>();
  const day = useQuery({ queryKey: ['cash-day', clinic?.id, date ?? 'today'], queryFn: () => cashApi.day(date) });
  const [entry, setEntry] = useState<CashType | null>(null);
  const [voiding, setVoiding] = useState<CashEntry | null>(null);
  const [reason, setReason] = useState('');
  const [closing, setClosing] = useState(false);
  const [counted, setCounted] = useState('');
  const [note, setNote] = useState('');
  const currency = day.data?.currency ?? clinic?.currency ?? 'EGP';
  const money = (v: number) => formatMoney(v, currency, i18n.language);
  const refresh = () => qc.invalidateQueries({ queryKey: ['cash-day'] });

  const voidM = useMutation({
    mutationFn: () => cashApi.void(voiding!.id, reason.trim()),
    onSuccess: () => { setVoiding(null); setReason(''); void refresh(); },
  });
  const countedMinor = toMinor(counted, currency);
  const closeM = useMutation({
    mutationFn: () => cashApi.close(day.data!.date, countedMinor, note.trim() || undefined),
    onSuccess: () => { setClosing(false); void refresh(); },
  });

  const d = day.data;
  const s = d?.summary;
  const open = !!d && !d.closed;
  const current = d?.date;
  return (
    <Box>
      <Box sx={{ display: 'flex', gap: 2, alignItems: 'center', flexWrap: 'wrap', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('cash.title')}</Typography>
        {canManage && open && (
          <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap' }}>
            <Button variant="contained" startIcon={<AddCardOutlined />} onClick={() => setEntry('INCOME')}>{t('cash.receive')}</Button>
            <Button variant="outlined" startIcon={<RemoveCircleOutline />} onClick={() => setEntry('EXPENSE')}>{t('cash.expense')}</Button>
          </Stack>
        )}
      </Box>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('cash.intro')}</Typography>

      <Stack direction="row" sx={{ alignItems: 'center', gap: 1, mb: 2, flexWrap: 'wrap' }}>
        <IconButton aria-label={t('cash.prevDay')} onClick={() => current && setDate(shift(current, -1))}><ChevronRight sx={{ transform: i18n.dir() === 'rtl' ? 'none' : 'rotate(180deg)' }} /></IconButton>
        <TextField type="date" size="small" fullWidth={false} sx={{ width: 180 }} value={current ?? ''} onChange={(e) => setDate(e.target.value || undefined)} slotProps={{ htmlInput: { 'aria-label': t('cash.date') } }} />
        <IconButton aria-label={t('cash.nextDay')} disabled={!!d?.today} onClick={() => current && setDate(shift(current, 1))}><ChevronLeft sx={{ transform: i18n.dir() === 'rtl' ? 'none' : 'rotate(180deg)' }} /></IconButton>
        {!d?.today && <Button onClick={() => setDate(undefined)}>{t('cash.today')}</Button>}
        {d && <Typography color="text.secondary">{formatDate(`${d.date}T12:00:00Z`, i18n.language)}</Typography>}
      </Stack>

      <ErrorAlert error={day.error} onRetry={() => day.refetch()} />
      {day.isLoading && <Skeleton variant="rounded" height={120} />}
      {d?.closed && (
        <Alert severity="success" icon={<LockOutlined />} sx={{ mb: 2 }}>
          {t('cash.closedBy', { name: d.closed.closedByName ?? '', expected: money(d.closed.expectedCashMinor), counted: money(d.closed.countedCashMinor) })}
          {d.closed.differenceMinor !== 0 && <> — <b>{t(d.closed.differenceMinor > 0 ? 'cash.over' : 'cash.short', { amount: money(Math.abs(d.closed.differenceMinor)) })}</b></>}
          {d.closed.note && <> · {d.closed.note}</>}
        </Alert>
      )}

      {s && (
        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(5, 1fr)' }, gap: 1.5, mb: 2 }}>
          <Stat label={t('cash.income')} value={money(s.incomeMinor)} sub={t('cash.receipts', { count: s.receipts })} />
          <Stat label={t('cash.expenses')} value={money(s.expenseMinor)} />
          <Stat label={t('cash.refunds')} value={money(s.refundMinor)} />
          <Stat label={t('cash.net')} value={money(s.netMinor)} strong />
          <Stat label={t('cash.inDrawer')} value={money(s.expectedCashMinor)} sub={t('cash.inDrawerHint')} />
        </Box>
      )}
      {s && (s.byMethod.length > 0 || s.onlinePayments > 0) && (
        <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap', mb: 2 }}>
          {s.byMethod.map((m) => <Chip key={m.method} variant="outlined" label={`${t(`cash.methods.${m.method}`)}: ${money(m.netMinor)}`} />)}
          {s.onlinePayments > 0 && <Chip color="info" variant="outlined" label={t('cash.onlineToday', { amount: money(s.onlinePaidMinor), count: s.onlinePayments })} />}
        </Stack>
      )}

      {d && (
        <Card>
          <TableContainer>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>{t('cash.time')}</TableCell>
                  <TableCell>{t('cash.receiptNo')}</TableCell>
                  <TableCell>{t('cash.details')}</TableCell>
                  <TableCell>{t('cash.method')}</TableCell>
                  <TableCell align="right">{t('cash.amount')}</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {d.entries.length === 0 && (
                  <TableRow><TableCell colSpan={6}><Typography color="text.secondary" sx={{ py: 2, textAlign: 'center' }}>{t('cash.empty')}</Typography></TableCell></TableRow>
                )}
                {d.entries.map((e) => (
                  <TableRow key={e.id} sx={{ opacity: e.voided ? 0.55 : 1 }}>
                    <TableCell><bdi dir="ltr">{new Intl.DateTimeFormat(i18n.language === 'ar' ? 'ar-EG' : 'en-GB', { timeStyle: 'short' }).format(new Date(e.recordedAt))}</bdi></TableCell>
                    <TableCell>{e.receiptNumber ?? '—'}</TableCell>
                    <TableCell>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>
                        {t(`cash.type.${e.type}`)} · {t(`cash.categories.${e.category}`, { defaultValue: e.category })}
                        {e.voided && <Chip size="small" color="error" label={t('cash.voided')} sx={{ mx: 1 }} />}
                      </Typography>
                      <Typography variant="body2" color="text.secondary">
                        {[e.patientName, e.doctorName, e.description, e.recordedByName && t('cash.by', { name: e.recordedByName })].filter(Boolean).join(' · ')}
                      </Typography>
                      {e.voided && e.voidReason && <Typography variant="caption" color="error">{t('cash.voidReasonShown', { reason: e.voidReason })}</Typography>}
                    </TableCell>
                    <TableCell>{t(`cash.methods.${e.method}`)}</TableCell>
                    <TableCell align="right" sx={{ fontWeight: 600, color: e.type === 'INCOME' ? 'success.main' : 'error.main', whiteSpace: 'nowrap' }}>
                      {e.type === 'INCOME' ? '+' : '−'}{money(e.amountMinor)}
                    </TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      {e.receiptNumber && (
                        <Tooltip title={t('cash.printReceipt')}><IconButton size="small" aria-label={t('cash.printReceipt')} onClick={() => navigate(`/cash/receipts/${e.id}`)}><ReceiptLongOutlined fontSize="small" /></IconButton></Tooltip>
                      )}
                      {canManage && open && !e.voided && (
                        <Tooltip title={t('cash.void')}><IconButton size="small" aria-label={t('cash.void')} onClick={() => { voidM.reset(); setVoiding(e); }}><BlockOutlined fontSize="small" /></IconButton></Tooltip>
                      )}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
          {canManage && open && (
            <CardContent sx={{ display: 'flex', justifyContent: 'flex-end', gap: 1 }}>
              <Button variant="outlined" startIcon={<LockOutlined />} onClick={() => { closeM.reset(); setCounted(''); setNote(''); setClosing(true); }}>{t('cash.closeDay')}</Button>
            </CardContent>
          )}
        </Card>
      )}

      {entry && (
        <EntryDialog currency={currency} prefill={{ type: entry }} onClose={() => setEntry(null)} onSaved={(e) => {
          setEntry(null); void refresh();
          if (e.receiptNumber && e.type === 'INCOME') navigate(`/cash/receipts/${e.id}`);
        }} />
      )}

      <Dialog open={!!voiding} onClose={() => setVoiding(null)} maxWidth="xs" fullWidth>
        <DialogTitle>{t('cash.voidTitle')}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <ErrorAlert error={voidM.error} />
            <Typography variant="body2">{t('cash.voidHint')}</Typography>
            <TextField label={t('cash.voidReason')} value={reason} onChange={(e) => setReason(e.target.value)} required autoFocus slotProps={{ htmlInput: { maxLength: 300 } }} />
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setVoiding(null)}>{t('common.cancel')}</Button>
          <Button color="error" variant="contained" disabled={!reason.trim() || voidM.isPending} loading={voidM.isPending} onClick={() => voidM.mutate()}>{t('cash.void')}</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={closing} onClose={() => setClosing(false)} maxWidth="xs" fullWidth>
        <DialogTitle>{t('cash.closeTitle')}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <ErrorAlert error={closeM.error} />
            {s && <Typography>{t('cash.expectedInDrawer', { amount: money(s.expectedCashMinor) })}</Typography>}
            <TextField label={t('cash.counted')} value={counted} onChange={(e) => setCounted(e.target.value)} autoFocus required
              slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' }, input: { endAdornment: <InputAdornment position="end">{currency}</InputAdornment> } }} />
            {s && counted !== '' && Number.isFinite(countedMinor) && countedMinor !== s.expectedCashMinor && (
              <Alert severity="warning">{t(countedMinor > s.expectedCashMinor ? 'cash.over' : 'cash.short', { amount: money(Math.abs(countedMinor - s.expectedCashMinor)) })}</Alert>
            )}
            <TextField label={`${t('cash.note')} (${t('common.optional')})`} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2} />
            <Typography variant="body2" color="text.secondary">{t('cash.closeHint')}</Typography>
          </Stack>
        </DialogContent>
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setClosing(false)}>{t('common.cancel')}</Button>
          <Button variant="contained" disabled={counted === '' || !Number.isFinite(countedMinor) || closeM.isPending} loading={closeM.isPending} onClick={() => closeM.mutate()}>{t('cash.closeDay')}</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}

function Stat({ label, value, sub, strong }: { label: string; value: string; sub?: string; strong?: boolean }) {
  return (
    <Card variant="outlined" sx={{ borderColor: strong ? 'primary.main' : undefined }}>
      <CardContent sx={{ py: 1.5, '&:last-child': { pb: 1.5 } }}>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
        <Typography variant="h4" component="p" sx={{ fontWeight: 700 }}><bdi>{value}</bdi></Typography>
        {sub && <Typography variant="caption" color="text.secondary">{sub}</Typography>}
      </CardContent>
    </Card>
  );
}
