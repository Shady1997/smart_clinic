import { useState } from 'react';
import {
  Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Pagination, Paper, Stack, Table, TableBody, TableCell,
  TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { useCan } from '@/permissions/Can';
import type { PaymentStatus, PaymentTransaction } from '@/types/api';
import { formatMoney, toMajor, toMinor } from './money';
import { paymentsApi } from './paymentsApi';

export const STATUS_COLOR: Record<PaymentStatus, 'default' | 'success' | 'warning' | 'error' | 'info'> = {
  CREATED: 'default', PENDING: 'info', PAID: 'success', FAILED: 'error', EXPIRED: 'default', REFUNDED: 'warning', PARTIALLY_REFUNDED: 'warning',
};

export function PaymentsPage() {
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const qc = useQueryClient();
  const canRefund = useCan('PAYMENT_REFUND');
  const [page, setPage] = useState(0);
  const [refunding, setRefunding] = useState<PaymentTransaction | null>(null);
  const q = useQuery({ queryKey: ['payments', clinic?.id, page], queryFn: () => paymentsApi.clinicList(page), enabled: !!clinic });
  const total = q.data?.total ?? 0;

  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 3 }}>{t('payments.title')}</Typography>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      <TableContainer component={Paper} variant="outlined" sx={{ borderRadius: 2.5 }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>{t('payments.date')}</TableCell>
              <TableCell>{t('payments.patient')}</TableCell>
              <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>{t('payments.description')}</TableCell>
              <TableCell align="right">{t('payments.amount')}</TableCell>
              <TableCell>{t('payments.status')}</TableCell>
              <TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {(q.data?.items ?? []).map((p) => (
              <TableRow key={p.id}>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatDateTime(p.paidAt ?? p.createdAt, i18n.language)}</TableCell>
                <TableCell>{p.patientName}</TableCell>
                <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>
                  {t(`payments.purpose.${p.purpose}`, { defaultValue: p.description })}
                  <Typography variant="body2" color="text.secondary"><bdi dir="ltr">{p.provider}</bdi></Typography>
                </TableCell>
                <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                  {formatMoney(p.amountMinor, p.currency, i18n.language, p.currencyDigits)}
                  {p.refundedMinor > 0 && (
                    <Typography variant="body2" color="warning.main">{t('payments.refunded')}: <bdi>{formatMoney(p.refundedMinor, p.currency, i18n.language, p.currencyDigits)}</bdi></Typography>
                  )}
                </TableCell>
                <TableCell><Chip size="small" color={STATUS_COLOR[p.status]} variant="outlined" label={t(`payments.statusValue.${p.status}`)} /></TableCell>
                <TableCell>
                  {canRefund && (p.status === 'PAID' || p.status === 'PARTIALLY_REFUNDED') && (
                    <Button size="small" onClick={() => setRefunding(p)}>{t('payments.refund')}</Button>
                  )}
                </TableCell>
              </TableRow>
            ))}
            {q.isSuccess && total === 0 && (
              <TableRow><TableCell colSpan={6} sx={{ py: 5, color: 'text.secondary' }}>{t('payments.none')}</TableCell></TableRow>
            )}
          </TableBody>
        </Table>
      </TableContainer>
      {total > 30 && (
        <Box sx={{ display: 'flex', justifyContent: 'center', mt: 2 }}>
          <Pagination count={Math.ceil(total / 30)} page={page + 1} onChange={(_, p) => setPage(p - 1)} />
        </Box>
      )}
      {refunding && <RefundDialog p={refunding} onClose={() => setRefunding(null)}
        onDone={() => { setRefunding(null); void qc.invalidateQueries({ queryKey: ['payments'] }); }} />}
    </>
  );
}

function RefundDialog({ p, onClose, onDone }: { p: PaymentTransaction; onClose: () => void; onDone: () => void }) {
  const { t, i18n } = useTranslation();
  const remaining = p.amountMinor - p.refundedMinor;
  const [amount, setAmount] = useState(toMajor(remaining, p.currency));
  const [reason, setReason] = useState('');
  const minor = toMinor(amount, p.currency);
  const valid = Number.isFinite(minor) && minor > 0 && minor <= remaining;
  const m = useMutation({ mutationFn: () => paymentsApi.refund(p.id, minor, reason), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t('payments.refundTitle')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <Typography color="text.secondary">
            {p.patientName} · {t('payments.remaining', { amount: formatMoney(remaining, p.currency, i18n.language, p.currencyDigits) })}
          </Typography>
          <ErrorAlert error={m.error} />
          <TextField slotProps={{ htmlInput: { inputMode: 'decimal', dir: 'ltr' } }} label={t('payments.refundAmount', { currency: p.currency })} value={amount} onChange={(e) => setAmount(e.target.value)}
            error={!valid} />
          <TextField label={t('payments.refundReason')} value={reason} onChange={(e) => setReason(e.target.value)} />
          <Typography variant="body2" color="text.secondary">{t('payments.refundNote')}</Typography>
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" color="warning" onClick={() => m.mutate()} disabled={!valid || m.isPending} loading={m.isPending}>{t('payments.refund')}</Button>
      </DialogActions>
    </Dialog>
  );
}
