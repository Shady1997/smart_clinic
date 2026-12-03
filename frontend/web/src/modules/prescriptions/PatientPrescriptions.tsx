import { useNavigate } from 'react-router-dom';
import { Card, CardContent, Chip, List, ListItemButton, ListItemText, Stack, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { rxApi } from './prescriptionsApi';
import { PrescriptionSummary } from './PrescriptionEditor';

/** Staff: all prescriptions of a patient at this clinic. */
export function PatientPrescriptionsTab({ patientId, clinicId }: { patientId: string; clinicId?: string }) {
  const { t } = useTranslation();
  const q = useQuery({ queryKey: ['prescriptions', 'patient', clinicId, patientId], queryFn: () => rxApi.forPatient(patientId), enabled: !!clinicId });
  return (
    <Stack spacing={2}>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      {q.isSuccess && q.data.length === 0 && <Typography color="text.secondary">{t('rx.noneForPatient')}</Typography>}
      {(q.data ?? []).filter((p) => p.status !== 'DRAFT').map((p) => <PrescriptionSummary key={p.id} rx={p} />)}
    </Stack>
  );
}

/** Patient portal: own finalized prescriptions across connected clinics. */
export function MyPrescriptions() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const q = useQuery({ queryKey: ['prescriptions', 'mine'], queryFn: rxApi.mine });
  if (!q.data?.length) return null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{t('rx.myPrescriptions')}</Typography>
        <List disablePadding>
          {q.data.map((p) => (
            <ListItemButton key={p.id} onClick={() => navigate(`/me/prescriptions/${p.id}`)} sx={{ borderRadius: 2 }}>
              <ListItemText primary={`${p.finalizedByName ?? ''} · ${p.clinicName ?? ''}`}
                secondary={`${formatDate(p.finalizedAt, i18n.language)} · ${p.items.map((i) => i.displayName).join('، ')}`} />
              {p.status === 'CANCELLED' && <Chip size="small" label={t('rx.status.CANCELLED')} />}
            </ListItemButton>
          ))}
        </List>
      </CardContent>
    </Card>
  );
}
