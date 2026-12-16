import { useState } from 'react';
import { Box, Button, Card, CardContent, Chip, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import Add from '@mui/icons-material/Add';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { formatMoney } from '@/modules/payments/money';
import { invoiceApi } from './invoicingApi';
import { InvoiceDetail, InvoiceEditor, statusColor } from './InvoiceEditor';

/** Patient record → Billing: balance, overdue amount and every invoice. */
export function PatientBillingTab({ patientId, patientName, clinicId, currency }: { patientId: string; patientName: string; clinicId?: string; currency: string }) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const canManage = useCan('CASH_MANAGE');
  const q = useQuery({ queryKey: ['statement', clinicId, patientId], queryFn: () => invoiceApi.statement(patientId), enabled: !!clinicId });
  const drafts = useQuery({ queryKey: ['invoices', clinicId, 'patient-drafts', patientId], queryFn: () => invoiceApi.list('DRAFT', false, patientId), enabled: !!clinicId });
  const [creating, setCreating] = useState(false);
  const [open, setOpen] = useState<string | null>(null);
  const money = (v: number) => formatMoney(v, q.data?.currency ?? currency, i18n.language);
  const list = [...(drafts.data?.invoices ?? []), ...(q.data?.invoices ?? [])];
  return (
    <>
      <ErrorAlert error={q.error} />
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', mb: 2 }}>
        {[['total', q.data?.totalMinor], ['paid', q.data?.paidMinor], ['balance', q.data?.balanceMinor], ['overdue', q.data?.overdueMinor]].map(([k, v]) => (
          <Card key={k as string}><CardContent>
            <Typography variant="body2" color="text.secondary">{t(`invoices.${k}`)}</Typography>
            <Typography sx={{ fontSize: 22, fontWeight: 700, color: k === 'overdue' && (v as number) > 0 ? 'error.main' : undefined }}>{money((v as number) ?? 0)}</Typography>
          </CardContent></Card>
        ))}
      </Box>
      <Stack direction="row" sx={{ mb: 1 }}>
        <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('invoices.title')}</Typography>
        {canManage && <Button startIcon={<Add />} variant="outlined" onClick={() => setCreating(true)}>{t('invoices.new')}</Button>}
      </Stack>
      <Card>
        <Table size="small">
          <TableHead><TableRow><TableCell>{t('invoices.number')}</TableCell><TableCell>{t('invoices.date')}</TableCell><TableCell align="right">{t('invoices.total')}</TableCell><TableCell align="right">{t('invoices.balance')}</TableCell><TableCell /></TableRow></TableHead>
          <TableBody>
            {list.length === 0 && <TableRow><TableCell colSpan={5}><Typography color="text.secondary">{t('invoices.empty')}</Typography></TableCell></TableRow>}
            {list.map((i) => (
              <TableRow key={i.id} hover sx={{ cursor: 'pointer' }} onClick={() => setOpen(i.id)}>
                <TableCell><bdi dir="ltr">{i.number ?? '—'}</bdi></TableCell><TableCell>{formatDate(i.issuedAt ?? i.createdAt, i18n.language)}</TableCell>
                <TableCell align="right">{money(i.totalMinor)}</TableCell><TableCell align="right">{money(i.balanceMinor)}</TableCell>
                <TableCell><Chip size="small" color={statusColor(i.status)} label={t(`invoices.status.${i.status}`)} /></TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
      {creating && <InvoiceEditor patient={{ id: patientId, name: patientName }} onClose={() => setCreating(false)}
        onSaved={(inv) => { setCreating(false); void qc.invalidateQueries({ queryKey: ['statement'] }); void qc.invalidateQueries({ queryKey: ['invoices'] }); setOpen(inv.id); }} />}
      {open && <InvoiceDetail id={open} onClose={() => { setOpen(null); void qc.invalidateQueries({ queryKey: ['statement'] }); void qc.invalidateQueries({ queryKey: ['invoices'] }); }} />}
    </>
  );
}
