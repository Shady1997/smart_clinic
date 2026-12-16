import { useState } from 'react';
import { Button, Card, CardContent, IconButton, List, ListItem, ListItemText, MenuItem, Stack, TextField, Typography } from '@mui/material';
import DeleteOutline from '@mui/icons-material/DeleteOutlineOutlined';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { PatientPicker } from '@/components/PatientPicker';
import { useCan } from '@/permissions/Can';
import type { PatientSummary } from '@/types/api';
import { RELATIONSHIPS, familyApi, type Relationship } from './familyApi';

/** Who may book and see appointments for this patient from their own app account (parents, guardians). */
export function GuardiansCard({ patientId }: { patientId: string }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const canEdit = useCan('PATIENT_UPDATE');
  const q = useQuery({ queryKey: ['guardians', patientId], queryFn: () => familyApi.guardians(patientId) });
  const [adding, setAdding] = useState(false);
  const [g, setG] = useState<PatientSummary | null>(null);
  const [rel, setRel] = useState<Relationship>('PARENT');
  const refresh = () => void qc.invalidateQueries({ queryKey: ['guardians', patientId] });
  const add = useMutation({ mutationFn: () => familyApi.add(patientId, g!.id, rel), onSuccess: () => { refresh(); setAdding(false); setG(null); } });
  const remove = useMutation({ mutationFn: (id: string) => familyApi.remove(patientId, id), onSuccess: refresh });
  return (
    <Card>
      <CardContent>
        <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
          <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{t('family.guardians')}</Typography>
          {canEdit && !adding && <Button size="small" onClick={() => setAdding(true)}>{t('family.add')}</Button>}
        </Stack>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('family.guardiansHelp')}</Typography>
        <ErrorAlert error={q.error ?? add.error ?? remove.error} />
        <List dense>
          {q.data?.length === 0 && <Typography color="text.secondary">{t('family.none')}</Typography>}
          {q.data?.map((l) => (
            <ListItem key={l.id} secondaryAction={canEdit && <IconButton aria-label={t('services.remove')} onClick={() => remove.mutate(l.id)}><DeleteOutline /></IconButton>}>
              <ListItemText primary={l.guardianName} secondary={t(`family.relationship.${l.relationship}`)} />
            </ListItem>
          ))}
        </List>
        {adding && (
          <Stack spacing={1.5}>
            <PatientPicker value={g} onChange={setG} exclude={patientId} label={t('family.guardian')} />
            <TextField select size="small" label={t('family.relationshipLabel')} value={rel} onChange={(e) => setRel(e.target.value as Relationship)}>
              {RELATIONSHIPS.map((r) => <MenuItem key={r} value={r}>{t(`family.relationship.${r}`)}</MenuItem>)}
            </TextField>
            <Stack direction="row" spacing={1}>
              <Button variant="contained" disabled={!g} loading={add.isPending} onClick={() => add.mutate()}>{t('family.link')}</Button>
              <Button onClick={() => setAdding(false)}>{t('common.cancel')}</Button>
            </Stack>
          </Stack>
        )}
      </CardContent>
    </Card>
  );
}
