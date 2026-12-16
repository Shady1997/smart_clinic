import { useEffect } from 'react';
import { useParams } from 'react-router-dom';
import { Box, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { formatDate } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { chartingApi, type ReferralLetter } from '@/modules/charting/chartingApi';

const SECTIONS: (keyof ReferralLetter)[] = ['reason', 'question', 'history', 'findings', 'diagnoses', 'medications', 'allergies', 'investigations'];

/** A4 referral letter for printing or saving as PDF. */
export function ReferralPrintPage() {
  const { id = '' } = useParams();
  const { clinic } = useWorkspace();
  const q = useQuery({ queryKey: ['referral', id], queryFn: () => chartingApi.referral(id), enabled: !!clinic });
  useEffect(() => { if (q.isSuccess) setTimeout(() => window.print(), 300); }, [q.isSuccess]);
  if (q.isLoading) return <FullPageSpinner />;
  if (q.error) return <ErrorAlert error={q.error} />;
  return <ReferralDocument r={q.data!} clinicName={clinic?.name} />;
}

/** The letter itself, shared by the staff print page and the patient portal. */
export function ReferralDocument({ r, clinicName }: { r: ReferralLetter; clinicName?: string }) {
  const { t, i18n } = useTranslation();
  return (
    <Box sx={{ maxWidth: 800, mx: 'auto', p: 4, bgcolor: '#fff', color: '#000', '@media print': { p: 0 } }}>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', borderBottom: 2, pb: 1.5, mb: 3 }}>
        <Box>
          <Typography variant="h4">{clinicName}</Typography>
          {r.doctorName && <Typography>{r.doctorName}</Typography>}
        </Box>
        <Box sx={{ textAlign: 'end' }}>
          <Typography variant="h5">{t('referrals.letter')}</Typography>
          {r.number && <Typography><bdi dir="ltr">{r.number}</bdi></Typography>}
          <Typography variant="body2">{formatDate(r.issuedAt ?? r.createdAt, i18n.language)}</Typography>
        </Box>
      </Box>
      <Typography sx={{ mb: 0.5 }}><b>{t('referrals.to')}:</b> {[r.toName, r.toSpecialty, r.toFacility].filter(Boolean).join(' — ')}</Typography>
      {r.toContact && <Typography sx={{ mb: 0.5 }}>{r.toContact}</Typography>}
      <Typography sx={{ mb: 0.5 }}><b>{t('referrals.patient')}:</b> {r.patientName}</Typography>
      <Typography sx={{ mb: 2 }}><b>{t('referrals.urgencyLabel')}:</b> {t(`referrals.urgency.${r.urgency ?? 'ROUTINE'}`)}</Typography>
      <Typography sx={{ mb: 2 }}>{t('referrals.greeting')}</Typography>
      {SECTIONS.filter((k) => r[k]).map((k) => (
        <Box key={k} sx={{ mb: 1.75, breakInside: 'avoid' }}>
          <Typography sx={{ fontWeight: 700 }}>{t(`referrals.field.${k}`)}</Typography>
          <Typography sx={{ whiteSpace: 'pre-wrap' }}>{String(r[k])}</Typography>
        </Box>
      ))}
      <Typography sx={{ mt: 3 }}>{t('referrals.closing')}</Typography>
      <Box sx={{ mt: 6, borderTop: 1, width: 260, pt: 0.5 }}>
        <Typography>{r.doctorName}</Typography>
        <Typography variant="body2">{t('referrals.signature')}</Typography>
      </Box>
    </Box>
  );
}

/** Patient portal: one of my issued referral letters, ready to print or show to the other doctor. */
export function MyReferralPrintPage() {
  const { id = '' } = useParams();
  const q = useQuery({ queryKey: ['my-referrals'], queryFn: chartingApi.myReferrals });
  const r = q.data?.find((x) => x.id === id);
  useEffect(() => { if (r) setTimeout(() => window.print(), 300); }, [r]);
  if (q.isLoading) return <FullPageSpinner />;
  if (q.error) return <ErrorAlert error={q.error} />;
  return r ? <ReferralDocument r={r} /> : null;
}
