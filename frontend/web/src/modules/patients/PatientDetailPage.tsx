import { Link as RouterLink, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Box, Button, Card, CardContent, Tab, Tabs, Typography } from '@mui/material';
import ArrowBack from '@mui/icons-material/ArrowBack';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import type { ReactNode } from 'react';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { formatDate } from '@/components/format';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { patientApi } from './patientApi';
import { ConsentsCard } from './ConsentsCard';
import { PatientPointsCard } from '@/modules/loyalty/PatientPointsCard';
import { AllergyBanner } from '@/modules/clinical/AllergyBanner';
import { HistoryPanel } from '@/modules/clinical/HistoryPanel';
import { VisitsPanel } from '@/modules/clinical/VisitsPanel';
import { TimelinePanel } from '@/modules/clinical/TimelinePanel';
import { OrdersPanel } from '@/modules/clinical/OrdersPanel';
import { clinicalApi } from '@/modules/clinical/clinicalApi';
import { useCan } from '@/permissions/Can';

import { DocumentsPanel } from '@/modules/documents/DocumentsPanel';
import { PatientPrescriptionsTab } from '@/modules/prescriptions/PatientPrescriptions';
import { PatientAiSummary } from '@/modules/ai/AiPanel';
import { Patient360Panel } from '@/modules/clinical/Patient360Panel';
import { PatientInsuranceCard } from '@/modules/insurance/PatientInsuranceCard';
import { BookAppointmentDialog } from '@/modules/appointments/BookAppointmentDialog';
import { appointmentsApi, dateIn, timeIn } from '@/modules/appointments/appointmentsApi';
import { Can } from '@/permissions/Can';
import { Chip, Stack } from '@mui/material';
import { useState } from 'react';
import { PatientTagsBar } from './PatientTagsBar';
import { MergePatientDialog } from './MergePatientDialog';
import { PatientBillingTab } from '@/modules/invoicing/PatientBillingTab';
import { GuardiansCard } from '@/modules/family/GuardiansCard';
import { IntakeCard } from '@/modules/intake/IntakeCard';
import { PatientHeaderCard } from '@/modules/clinical/PatientHeaderCard';
import { DiagnosisTimeline } from '@/modules/clinical/DiagnosisTimeline';
import { PatientChartsTab } from '@/modules/charting/PatientChartsTab';
import { LabTrendsPanel } from '@/modules/lab/LabTrendsPanel';
import { ReferralsPanel } from '@/modules/referrals/ReferralsPanel';
import { useEmergencyAccess } from '@/modules/platform/EmergencyAccessPage';
import { Alert } from '@mui/material';

const TABS = ['overview', 'p360', 'timeline', 'visits', 'history', 'charts', 'prescriptions', 'orders', 'labs', 'referrals', 'documents', 'billing'] as const;
type TabKey = typeof TABS[number];

/** Renders a dash when the value is missing; ltr values (phones, emails, IDs) are isolated with <bdi>. */
function Field({ label, children, ltr }: { label: string; children?: ReactNode; ltr?: boolean }) {
  const empty = children === undefined || children === null || children === '';
  return (
    <Box component="div" sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '180px 1fr' }, gap: { xs: 0, sm: 2 }, py: 1 }}>
      <Typography variant="body2" color="text.secondary" component="dt">{label}</Typography>
      <Typography component="dd" sx={{ m: 0 }}>{empty ? '—' : ltr ? <bdi dir="ltr">{children}</bdi> : children}</Typography>
    </Box>
  );
}

export function PatientDetailPage() {
  const { id = '' } = useParams();
  const { t, i18n } = useTranslation();
  const { clinic } = useWorkspace();
  const q = useQuery({ queryKey: ['patient', clinic?.id, id], queryFn: () => patientApi.get(id), enabled: !!clinic });
  const navigate = useNavigate();
  const [booking, setBooking] = useState(false);
  const canAppointments = useCan('APPOINTMENT_VIEW');
  const canAiView = useCan('AI_ANALYSIS_VIEW');
  const apptQ = useQuery({
    queryKey: ['patient-appointments', clinic?.id, id], queryFn: () => appointmentsApi.forPatient(id),
    enabled: !!clinic && canAppointments,
  });
  const [params, setParams] = useSearchParams();
  const emergency = useEmergencyAccess(id);
  const canClinical = useCan('MEDICAL_HISTORY_VIEW') || emergency;
  const canDocs = useCan('DOCUMENT_VIEW') || emergency;
  const canCash = useCan('CASH_VIEW');
  const canMerge = useCan('PATIENT_UPDATE');
  const [merging, setMerging] = useState(false);
  const allowed = TABS.filter((k) => k === 'overview' || (k === 'documents' ? canDocs : k === 'billing' ? canCash : canClinical));
  const requested = params.get('tab') as TabKey | null;
  const tab: TabKey = requested && allowed.includes(requested) ? requested : 'overview';
  const ordersQ = useQuery({
    queryKey: ['patient-orders', clinic?.id, id], queryFn: () => clinicalApi.patientOrders(id),
    enabled: !!clinic && canClinical && tab === 'orders',
  });

  if (q.isLoading) return <FullPageSpinner />;
  if (q.error) return <ErrorAlert error={q.error} onRetry={() => q.refetch()} />;
  const p = q.data!;
  const d = p.demographics;

  return (
    <>
      <Button component={RouterLink} to="/patients" startIcon={<ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />} sx={{ mb: 2 }}>
        {t('patients.title')}
      </Button>
      {/* Persistent patient identity header (blueprint 8.3). Physical left/right flip automatically via stylis-plugin-rtl. */}
      <Box sx={{ borderLeft: 4, borderColor: 'primary.main', pl: 2, mb: 3 }}>
        <Typography variant="h2" component="h1">{d.fullName}</Typography>
        <Typography color="text.secondary">
          <bdi>{p.medicalRecordNumber}</bdi> · {t(`patients.genderValue.${p.gender}`)} · {formatDate(p.dateOfBirth, i18n.language)}
        </Typography>
        <PatientTagsBar patient={p} />
        <AllergyBanner patientId={p.id} clinicId={clinic?.id} />
        <PatientHeaderCard patientId={p.id} clinicId={clinic?.id} />
        <Can perform="APPOINTMENT_CREATE">
          <Button size="small" variant="outlined" sx={{ mt: 1.5 }} onClick={() => setBooking(true)}>{t('appointments.book')}</Button>
        </Can>
        {canMerge && <Button size="small" sx={{ mt: 1.5, ms: 1 }} onClick={() => setMerging(true)}>{t('merge.button')}</Button>}
      </Box>
      {emergency && <Alert severity="warning" sx={{ mb: 2 }}>{t('breakGlass.banner')}</Alert>}
      {merging && <MergePatientDialog keep={{ id: p.id, name: d.fullName }} onClose={() => setMerging(false)} onMerged={() => { setMerging(false); void q.refetch(); }} />}
      {booking && <BookAppointmentDialog patient={{ id: p.id, name: d.fullName }} onClose={() => setBooking(false)}
        onBooked={() => { setBooking(false); void apptQ.refetch(); }} />}

      {allowed.length > 1 && (
        <Tabs value={tab} onChange={(_, v) => setParams(v === 'overview' ? {} : { tab: v }, { replace: true })}
          variant="scrollable" allowScrollButtonsMobile sx={{ mb: 3, borderBottom: 1, borderColor: 'divider' }}>
          {allowed.map((k) => <Tab key={k} value={k} label={t(`patientTabs.${k}`)} />)}
        </Tabs>
      )}
      {tab === 'p360' && <Stack spacing={2}><DiagnosisTimeline patientId={p.id} clinicId={clinic?.id} /><Patient360Panel patientId={p.id} clinicId={clinic?.id} /></Stack>}
      {tab === 'charts' && <PatientChartsTab patientId={p.id} clinicId={clinic?.id} />}
      {tab === 'labs' && <LabTrendsPanel patientId={p.id} clinicId={clinic?.id} />}
      {tab === 'referrals' && <ReferralsPanel patientId={p.id} clinicId={clinic?.id} />}
      {tab === 'timeline' && <TimelinePanel patientId={p.id} clinicId={clinic?.id} />}
      {tab === 'visits' && <VisitsPanel patientId={p.id} clinicId={clinic?.id} />}
      {tab === 'history' && <HistoryPanel patientId={p.id} clinicId={clinic?.id} />}
      {tab === 'orders' && (
        <OrdersPanel orders={ordersQ.data ?? []} patientId={p.id} clinicId={clinic?.id} onChanged={() => void ordersQ.refetch()}
          showVisitLink={(visitId) => navigate(`/patients/${p.id}/visits/${visitId}`)} />
      )}
      {tab === 'prescriptions' && <PatientPrescriptionsTab patientId={p.id} clinicId={clinic?.id} />}
      {tab === 'documents' && <DocumentsPanel patientId={p.id} clinicId={clinic?.id} />}
      {tab === 'billing' && <PatientBillingTab patientId={p.id} patientName={d.fullName} clinicId={clinic?.id} currency={clinic?.currency ?? 'EGP'} />}
      {tab === 'overview' && (<>

      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
        <Card>
          <CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('patients.identity')}</Typography>
            <Box component="dl" sx={{ m: 0 }}>
              <Field label={t('patients.nationalId')} ltr>{p.nationalIdMasked}</Field>
              <Field label={t('patients.dob')}>{formatDate(p.dateOfBirth, i18n.language)}</Field>
              <Field label={t('patients.gender')}>{t(`patients.genderValue.${p.gender}`)}</Field>
            </Box>
          </CardContent>
        </Card>
        <Card>
          <CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('patients.contact')}</Typography>
            <Box component="dl" sx={{ m: 0 }}>
              <Field label={t('patients.phone')} ltr>{d.phone}</Field>
              <Field label={t('patients.whatsapp')}>{d.whatsappOptIn ? t('patients.whatsappYes') : t('patients.whatsappNo')}</Field>
              <Field label={t('patients.email')} ltr>{d.email}</Field>
              <Field label={t('patients.city')}>{d.city}</Field>
              <Field label={t('patients.emergencyName')}>
                {d.emergencyContactName || d.emergencyContactPhone
                  ? <>{d.emergencyContactName}{d.emergencyContactPhone && <> · <bdi dir="ltr">{d.emergencyContactPhone}</bdi></>}</>
                  : undefined}
              </Field>
            </Box>
          </CardContent>
        </Card>
      </Box>
      <Box sx={{ mt: 2 }}><PatientPointsCard patientId={p.id} /></Box>
      <Box sx={{ mt: 2 }}><PatientInsuranceCard patientId={p.id} /></Box>
      <Box sx={{ mt: 2, display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
        <IntakeCard patientId={p.id} phone={d.phone} />
        <GuardiansCard patientId={p.id} />
      </Box>
      {(apptQ.data ?? []).some((a) => (a.status === 'BOOKED' || a.status === 'CHECKED_IN') && new Date(a.endAt) > new Date()) && (
        <Card sx={{ mt: 2 }}>
          <CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('appointments.upcoming')}</Typography>
            <Stack spacing={1}>
              {apptQ.data!.filter((a) => (a.status === 'BOOKED' || a.status === 'CHECKED_IN') && new Date(a.endAt) > new Date())
                .sort((a, b) => a.startAt.localeCompare(b.startAt)).map((a) => (
                  <Box key={a.id} sx={{ display: 'flex', gap: 1.5, alignItems: 'center', flexWrap: 'wrap' }}>
                    <Typography sx={{ fontWeight: 500 }}>
                      {dateIn(a.startAt, a.timezone, i18n.language)} · <bdi>{timeIn(a.startAt, a.timezone, i18n.language)}</bdi>
                    </Typography>
                    <Typography color="text.secondary">{a.doctorName}</Typography>
                    <Chip size="small" variant="outlined" label={t(`appointments.status.${a.status}`)} />
                  </Box>
                ))}
            </Stack>
          </CardContent>
        </Card>
      )}
      {canAiView && (
        <Card sx={{ mt: 2 }}>
          <CardContent>
            <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('ai.summaryCardTitle')}</Typography>
            <PatientAiSummary patientId={p.id} clinicId={clinic?.id} />
          </CardContent>
        </Card>
      )}
      <Box sx={{ mt: 2 }}><ConsentsCard patientId={p.id} clinicId={clinic?.id} /></Box>
      <Typography variant="body2" color="text.secondary" sx={{ mt: 3 }}>
        {t('patients.linkedSince', { date: formatDate(p.linkedAt, i18n.language) })}.
      </Typography>
      </>)}
    </>
  );
}
