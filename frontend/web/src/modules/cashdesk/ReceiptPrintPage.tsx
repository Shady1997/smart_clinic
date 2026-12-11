import { useParams } from 'react-router-dom';
import { Avatar, Box, Button, CircularProgress, Divider, Typography } from '@mui/material';
import PrintOutlined from '@mui/icons-material/PrintOutlined';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { formatMoney } from '@/modules/payments/money';
import { profilesApi } from '@/modules/profiles/profilesApi';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { cashApi } from './cashApi';

/** Printable receipt (fits A5 or a thermal printer's width when scaled). */
export function ReceiptPrintPage() {
  const { id = '' } = useParams();
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const q = useQuery({ queryKey: ['cash-receipt', id], queryFn: () => cashApi.receipt(id) });
  const head = useQuery({ queryKey: ['print-header', clinic?.id], queryFn: () => profilesApi.printHeader(clinic!.id), enabled: !!clinic, retry: false }).data;
  if (q.isLoading) return <Box sx={{ p: 6, textAlign: 'center' }}><CircularProgress /></Box>;
  if (!q.data) return <Box sx={{ p: 3 }}><ErrorAlert error={q.error} /></Box>;
  const { entry: e, clinicName, clinicPhone, clinicAddress } = q.data;
  const row = (label: string, value?: string | number | null) => value == null || value === '' ? null : (
    <Box sx={{ display: 'flex', justifyContent: 'space-between', gap: 2, py: 0.5 }}>
      <Typography color="#555">{label}</Typography><Typography sx={{ fontWeight: 600, textAlign: 'end' }}>{value}</Typography>
    </Box>
  );
  return (
    <Box sx={{ bgcolor: '#eaf2fe', minHeight: '100vh', py: 4, '@media print': { bgcolor: '#fff', py: 0 } }}>
      <Box sx={{ maxWidth: 480, mx: 'auto', mb: 2, display: 'flex', justifyContent: 'space-between', '@media print': { display: 'none' } }}>
        <Button onClick={() => history.back()}>{t('common.back')}</Button>
        <Button variant="contained" startIcon={<PrintOutlined />} onClick={() => window.print()}>{t('cash.print')}</Button>
      </Box>
      <Box sx={{ maxWidth: 480, mx: 'auto', bgcolor: '#fff', color: '#111', p: 4, borderRadius: 1, boxShadow: 1, '@media print': { boxShadow: 'none', p: 1 } }}>
        <Box sx={{ textAlign: 'center' }}>
          {head?.logoUrl && <Avatar src={head.logoUrl} variant="rounded" alt="" sx={{ width: 56, height: 56, mx: 'auto', mb: 1 }} />}
          <Typography sx={{ fontWeight: 700, fontSize: '1.25rem' }}>{clinicName}</Typography>
          {clinicAddress && <Typography variant="body2">{clinicAddress}</Typography>}
          {clinicPhone && <Typography variant="body2"><bdi dir="ltr">{clinicPhone}</bdi></Typography>}
          <Typography sx={{ mt: 1.5, fontWeight: 700, letterSpacing: 1 }}>{e.type === 'REFUND' ? t('cash.refundReceipt') : t('cash.receiptTitle')}</Typography>
        </Box>
        <Divider sx={{ my: 2, borderStyle: 'dashed', borderColor: '#111' }} />
        {row(t('cash.receiptNo'), e.receiptNumber)}
        {row(t('cash.dateTime'), formatDateTime(e.recordedAt, i18n.language))}
        {row(t('cash.patient'), e.patientName)}
        {row(t('cash.mrn'), e.medicalRecordNumber)}
        {row(t('cash.doctor'), e.doctorName)}
        {row(t('cash.category'), t(`cash.categories.${e.category}`, { defaultValue: e.category }))}
        {row(t('cash.description'), e.description)}
        {row(t('cash.method'), t(`cash.methods.${e.method}`))}
        {e.pointsDiscountMinor ? row(t('loyalty.receiptLine', { points: e.pointsRedeemed }), `−${formatMoney(e.pointsDiscountMinor, e.currency ?? 'EGP', i18n.language)}`) : null}
        <Divider sx={{ my: 1.5, borderStyle: 'dashed', borderColor: '#111' }} />
        <Box sx={{ display: 'flex', justifyContent: 'space-between' }}>
          <Typography sx={{ fontWeight: 700, fontSize: '1.2rem' }}>{t('cash.total')}</Typography>
          <Typography sx={{ fontWeight: 700, fontSize: '1.2rem' }}><bdi>{formatMoney(e.amountMinor, e.currency ?? 'EGP', i18n.language)}</bdi></Typography>
        </Box>
        {row(t('cash.receivedBy'), e.recordedByName)}
        {e.voided && <Typography sx={{ mt: 2, color: '#b42318', fontWeight: 700, textAlign: 'center', fontSize: '1.4rem' }}>{t('cash.voidedStamp')}</Typography>}
        <Typography variant="body2" sx={{ mt: 3, textAlign: 'center' }}>{t('cash.thanks')}</Typography>
      </Box>
    </Box>
  );
}
