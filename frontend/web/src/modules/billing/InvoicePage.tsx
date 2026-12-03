import { useParams } from 'react-router-dom';
import { Box, Button, CircularProgress, Divider, Typography } from '@mui/material';
import PrintOutlined from '@mui/icons-material/PrintOutlined';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney } from '@/modules/payments/money';
import { billingApi } from './billingApi';

/** Printable subscription invoice (not an official tax e-invoice — see ADR-027). */
export function InvoicePage() {
  const { id = '' } = useParams();
  const { t, i18n } = useTranslation();
  const { organization } = useWorkspace();
  const q = useQuery({ queryKey: ['invoice', id], queryFn: () => billingApi.invoice(organization!.id, id), enabled: !!organization });
  if (q.isLoading) return <CircularProgress />;
  const inv = q.data;
  if (!inv) return <ErrorAlert error={q.error} />;
  const m = (v: number) => formatMoney(v, inv.currency, i18n.language, inv.currencyDigits);
  return (
    <Box>
      <Box sx={{ textAlign: 'end', mb: 2, '@media print': { display: 'none' } }}>
        <Button variant="contained" startIcon={<PrintOutlined />} onClick={() => window.print()}>{t('rx.print')}</Button>
      </Box>
      <Box sx={{ maxWidth: 720, mx: 'auto', bgcolor: '#fff', color: '#111', p: 5, borderRadius: 1, boxShadow: 1, '@media print': { boxShadow: 'none', p: 0 } }}>
        <Box sx={{ display: 'flex', justifyContent: 'space-between' }}>
          <Box>
            <Typography sx={{ fontWeight: 700, fontSize: '1.3rem' }}>Smart Clinic</Typography>
            <Typography variant="body2">{t('billing.invoiceTitle')}</Typography>
          </Box>
          <Box sx={{ textAlign: 'end' }}>
            <Typography sx={{ fontWeight: 700 }}><bdi>{inv.number}</bdi></Typography>
            <Typography variant="body2">{formatDate(inv.paidAt ?? inv.createdAt, i18n.language)}</Typography>
          </Box>
        </Box>
        <Divider sx={{ my: 2, borderColor: '#111' }} />
        <Typography><b>{t('billing.billedTo')}:</b> {inv.organizationName}</Typography>
        {inv.periodStart && <Typography variant="body2">{t('billing.period')}: {formatDate(inv.periodStart, i18n.language)} – {formatDate(inv.periodEnd, i18n.language)}</Typography>}
        <Box component="table" sx={{ width: '100%', mt: 3, borderCollapse: 'collapse', '& td': { py: 0.75, borderBottom: '1px solid #ddd' } }}>
          <tbody>
            {inv.lines.map((l, i) => <tr key={i}><td>{l.description}</td><td style={{ textAlign: 'end' }}><bdi>{m(l.amountMinor)}</bdi></td></tr>)}
            <tr><td>{t('billing.subtotal')}</td><td style={{ textAlign: 'end' }}><bdi>{m(inv.subtotalMinor)}</bdi></td></tr>
            <tr><td>{t('billing.vatRate', { rate: inv.vatRate })}</td><td style={{ textAlign: 'end' }}><bdi>{m(inv.vatMinor)}</bdi></td></tr>
            <tr><td><b>{t('billing.total')}</b></td><td style={{ textAlign: 'end' }}><b><bdi>{m(inv.totalMinor)}</bdi></b></td></tr>
          </tbody>
        </Box>
        <Typography variant="body2" sx={{ mt: 3 }}>{t(`billing.invoiceStatusValue.${inv.status}`)}</Typography>
      </Box>
    </Box>
  );
}
