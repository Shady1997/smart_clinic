import { useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Box, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { formatDate } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney } from '@/modules/payments/money';
import { invoiceApi } from './invoicingApi';
import { TotalsBox } from './InvoiceEditor';

/** A4 invoice for printing or saving as PDF from the browser. */
export function InvoicePrintPage() {
  const { id = '' } = useParams();
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const q = useQuery({ queryKey: ['invoice', id], queryFn: () => invoiceApi.get(id), enabled: !!clinic });
  const s = useQuery({ queryKey: ['billing-settings', clinic?.id], queryFn: invoiceApi.settings, enabled: !!clinic });
  useEffect(() => { if (q.isSuccess && s.isFetched) setTimeout(() => window.print(), 300); }, [q.isSuccess, s.isFetched]);
  if (q.isLoading) return <FullPageSpinner />;
  if (q.error) return <ErrorAlert error={q.error} />;
  const inv = q.data!;
  const money = (v: number) => formatMoney(v, inv.currency, i18n.language);
  return (
    <Box sx={{ maxWidth: 800, mx: 'auto', p: 4, bgcolor: '#fff', color: '#000', '@media print': { p: 0 } }}>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', mb: 3 }}>
        <Box>
          <Typography variant="h4">{s.data?.legalName ?? clinic?.name}</Typography>
          {s.data?.taxRegistrationNumber && <Typography variant="body2">{t('invoices.taxNo')}: <bdi dir="ltr">{s.data.taxRegistrationNumber}</bdi></Typography>}
        </Box>
        <Box sx={{ textAlign: 'end' }}>
          <Typography variant="h5">{t('invoices.invoice')}</Typography>
          <Typography><bdi dir="ltr">{inv.number}</bdi></Typography>
          <Typography variant="body2">{formatDate(inv.issuedAt, i18n.language)}</Typography>
        </Box>
      </Box>
      <Typography sx={{ mb: 2 }}>{t('invoices.billTo')}: <b>{inv.patientName}</b> · <bdi>{inv.medicalRecordNumber}</bdi>{inv.doctorName && <> · {inv.doctorName}</>}</Typography>
      <Table size="small" sx={{ mb: 2 }}>
        <TableHead><TableRow><TableCell>{t('invoices.description')}</TableCell><TableCell>{t('invoices.qty')}</TableCell><TableCell align="right">{t('invoices.unitPrice')}</TableCell><TableCell align="right">{t('invoices.discount')}</TableCell><TableCell align="right">{t('services.vat')}</TableCell><TableCell align="right">{t('invoices.lineTotal')}</TableCell></TableRow></TableHead>
        <TableBody>{inv.lines.map((l, i) => (
          <TableRow key={i}><TableCell>{l.description}</TableCell><TableCell>{l.quantity}</TableCell><TableCell align="right">{money(l.unitPriceMinor)}</TableCell>
            <TableCell align="right">{l.discountMinor ? money(l.discountMinor) : '—'}</TableCell><TableCell align="right">{l.taxRatePercent}%</TableCell><TableCell align="right">{money(l.totalMinor)}</TableCell></TableRow>
        ))}</TableBody>
      </Table>
      <Box sx={{ display: 'flex', flexDirection: 'column' }}>
        <TotalsBox currency={inv.currency} subtotal={inv.subtotalMinor} discount={inv.discountMinor} tax={inv.taxMinor} total={inv.totalMinor} paid={inv.paidMinor} balance={inv.balanceMinor} />
      </Box>
      {inv.etaReceipt?.uuid && <Typography variant="body2" sx={{ mt: 2 }}>{t('invoices.etaUuid')}: <bdi dir="ltr">{inv.etaReceipt.uuid}</bdi></Typography>}
      {inv.note && <Typography sx={{ mt: 2 }}>{inv.note}</Typography>}
      {s.data?.invoiceFooter && <Typography variant="body2" sx={{ mt: 4, borderTop: 1, pt: 1 }}>{s.data.invoiceFooter}</Typography>}
    </Box>
  );
}
