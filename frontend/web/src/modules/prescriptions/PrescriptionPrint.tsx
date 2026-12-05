import { useParams } from 'react-router-dom';
import { Avatar, Box, Button, CircularProgress, Divider, Typography } from '@mui/material';
import PrintOutlined from '@mui/icons-material/PrintOutlined';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import type { Prescription } from '@/types/api';
import { rxApi } from './prescriptionsApi';
import { profilesApi } from '@/modules/profiles/profilesApi';

function age(dob?: string) {
  if (!dob) return null;
  const d = new Date(dob);
  const now = new Date();
  let a = now.getFullYear() - d.getFullYear();
  if (now.getMonth() < d.getMonth() || (now.getMonth() === d.getMonth() && now.getDate() < d.getDate())) a--;
  return a;
}

/** Printable prescription (A5-friendly). Used by staff and by patients for their own prescriptions. */
export function PrescriptionPrintPage({ patient = false }: { patient?: boolean }) {
  const { id = '' } = useParams();
  const q = useQuery({ queryKey: ['prescription-print', id, patient], queryFn: () => (patient ? rxApi.mineOne(id) : rxApi.get(id)) });
  if (q.isLoading) return <Box sx={{ p: 6, textAlign: 'center' }}><CircularProgress /></Box>;
  if (!q.data) return <Box sx={{ p: 3 }}><ErrorAlert error={q.error} /></Box>;
  return <PrintSheet rx={q.data} />;
}

function PrintSheet({ rx }: { rx: Prescription }) {
  const { t, i18n } = useTranslation();
  const a = age(rx.patientDateOfBirth);
  // Letterhead: the clinic logo and the doctor's title, name and specialty from their published profiles (optional).
  const head = useQuery({
    queryKey: ['print-header', rx.clinicId, rx.finalizedBy],
    queryFn: () => profilesApi.printHeader(rx.clinicId!, rx.finalizedBy),
    enabled: !!rx.clinicId, retry: false, staleTime: 300_000,
  }).data;
  const doctor = [head?.doctorTitle, head?.doctorName ?? rx.finalizedByName].filter(Boolean).join(' ');
  return (
    <Box sx={{ bgcolor: '#eaf2fe', minHeight: '100vh', py: 4, '@media print': { bgcolor: '#fff', py: 0 } }}>
      <Box sx={{ maxWidth: 680, mx: 'auto', mb: 2, textAlign: 'end', '@media print': { display: 'none' } }}>
        <Button variant="contained" startIcon={<PrintOutlined />} onClick={() => window.print()}>{t('rx.print')}</Button>
      </Box>
      <Box sx={{ maxWidth: 680, mx: 'auto', bgcolor: '#fff', color: '#111', p: 5, borderRadius: 1, boxShadow: 1,
        '@media print': { boxShadow: 'none', p: 2, maxWidth: 'none' } }}>
        <Box sx={{ display: 'flex', justifyContent: 'space-between', gap: 2 }}>
          <Box sx={{ display: 'flex', gap: 2, alignItems: 'flex-start' }}>
            {head?.logoUrl && <Avatar src={head.logoUrl} variant="rounded" alt="" sx={{ width: 64, height: 64 }} />}
            <Box>
              <Typography sx={{ fontWeight: 700, fontSize: '1.3rem' }}>{rx.clinicName}</Typography>
              <Typography variant="body2">{[head?.address ?? rx.clinicCity, (head?.phone ?? rx.clinicPhone) && <bdi key="p" dir="ltr">{head?.phone ?? rx.clinicPhone}</bdi>].filter(Boolean).map((x, i) => <span key={i}>{i > 0 && ' · '}{x}</span>)}</Typography>
              <Typography sx={{ mt: 0.75, fontWeight: 700 }}>{doctor}</Typography>
              {head?.doctorSpecialtyCode && <Typography variant="body2">{t(`specialties.${head.doctorSpecialtyCode}`, { defaultValue: head.doctorSpecialtyCode })}</Typography>}
              {head?.doctorHeadline && <Typography variant="body2">{head.doctorHeadline}</Typography>}
            </Box>
          </Box>
          <Box sx={{ textAlign: 'end' }}>
            <Typography sx={{ fontWeight: 700 }}><bdi>{rx.prescriptionNumber}</bdi></Typography>
            <Typography variant="body2">{formatDate(rx.finalizedAt, i18n.language)}</Typography>
          </Box>
        </Box>
        <Divider sx={{ my: 2, borderColor: '#111' }} />
        <Typography>
          <b>{t('rx.printPatient')}:</b> {rx.patientName}
          {a != null && ` · ${t('rx.printAge', { age: a })}`}
          {rx.patientGender && rx.patientGender !== 'UNSPECIFIED' && ` · ${t(`patients.genderValue.${rx.patientGender}`)}`}
          {rx.medicalRecordNumber && <> · <bdi>{rx.medicalRecordNumber}</bdi></>}
        </Typography>
        <Typography sx={{ fontSize: '2rem', fontWeight: 700, mt: 2, fontFamily: 'serif' }} aria-hidden>℞</Typography>
        <Box component="ol" sx={{ pl: 3, m: 0 }}>
          {rx.items.map((i) => (
            <Box component="li" key={i.id} sx={{ mb: 1.75 }}>
              <Typography sx={{ fontWeight: 700 }}>{i.displayName}</Typography>
              <Typography>
                {[i.dose, i.route && t(`rx.route.${i.route}`, { defaultValue: i.route }), i.frequency && t(`rx.freq.${i.frequency}`, { defaultValue: i.frequency }),
                  i.duration && t('rx.forDuration', { duration: i.duration })].filter(Boolean).join(' — ')}
                {i.asNeeded && ` (${t('rx.asNeeded')})`}
              </Typography>
              {i.instructions && <Typography variant="body2">{i.instructions}</Typography>}
              {i.quantity && <Typography variant="body2">{t('rx.quantity')}: {i.quantity}</Typography>}
            </Box>
          ))}
        </Box>
        {rx.notes && <Typography sx={{ mt: 2, whiteSpace: 'pre-wrap' }}>{rx.notes}</Typography>}
        <Box sx={{ mt: 6, display: 'flex', justifyContent: 'flex-end' }}>
          <Box sx={{ borderTop: '1px solid #111', pt: 0.5, minWidth: 220, textAlign: 'center' }}>
            <Typography variant="body2">{t('rx.signature')}</Typography>
          </Box>
        </Box>
        {rx.status === 'CANCELLED' && (
          <Typography sx={{ mt: 3, color: '#b42318', fontWeight: 700, textAlign: 'center', fontSize: '1.4rem' }}>{t('rx.cancelledStamp')}</Typography>
        )}
      </Box>
    </Box>
  );
}
