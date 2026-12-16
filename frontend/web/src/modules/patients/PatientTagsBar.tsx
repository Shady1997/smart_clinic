import { useState } from 'react';
import { Autocomplete, Box, Chip, LinearProgress, Stack, TextField, Tooltip, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useCan } from '@/permissions/Can';
import type { PatientView } from '@/types/api';
import { patientApi } from './patientApi';

const COLORS = ['primary', 'secondary', 'success', 'warning', 'info', 'error'] as const;
/** The same label always gets the same colour. */
export function tagColor(tag: string) {
  let h = 0;
  for (const c of tag) h = (h * 31 + c.charCodeAt(0)) >>> 0;
  return COLORS[h % COLORS.length];
}

/** How complete the record is: the details reception should collect. */
export function completeness(p: PatientView) {
  const d = p.demographics;
  const checks = [d.phone, p.dateOfBirth, p.gender && p.gender !== 'UNSPECIFIED', p.nationalIdMasked, d.email, d.city, d.emergencyContactName];
  return Math.round((checks.filter(Boolean).length / checks.length) * 100);
}

/** Label chips (Diabetic, VIP, Pregnant…) and the record-completeness bar under the patient's name. */
export function PatientTagsBar({ patient }: { patient: PatientView }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const canEdit = useCan('PATIENT_UPDATE');
  const [editing, setEditing] = useState(false);
  const suggestions = useQuery({ queryKey: ['patient-tags'], queryFn: patientApi.clinicTags, enabled: editing });
  const save = useMutation({
    mutationFn: (tags: string[]) => patientApi.setTags(patient.id, tags),
    onSuccess: (p) => { qc.setQueriesData({ queryKey: ['patient'] }, (old: PatientView | undefined) => (old && old.id === p.id ? p : old)); void qc.invalidateQueries({ queryKey: ['patient-tags'] }); },
  });
  const tags = patient.tags ?? [];
  const pct = completeness(patient);
  return (
    <Box sx={{ mt: 1 }}>
      <ErrorAlert error={save.error} />
      {editing ? (
        <Autocomplete multiple freeSolo size="small" options={suggestions.data ?? []} value={tags} sx={{ maxWidth: 520 }}
          onChange={(_, v) => save.mutate(v.map((x) => x.trim()).filter(Boolean))}
          onBlur={() => setEditing(false)}
          renderInput={(p) => <TextField {...p} autoFocus label={t('tags.label')} placeholder={t('tags.placeholder')} />} />
      ) : (
        <Stack direction="row" sx={{ gap: 0.5, flexWrap: 'wrap', alignItems: 'center' }}>
          {tags.map((tag) => <Chip key={tag} size="small" color={tagColor(tag)} label={tag} />)}
          {canEdit && <Chip size="small" variant="outlined" label={tags.length ? t('tags.edit') : t('tags.add')} onClick={() => setEditing(true)} />}
        </Stack>
      )}
      <Tooltip title={t('tags.completenessHelp')}>
        <Stack direction="row" sx={{ alignItems: 'center', gap: 1, mt: 1, maxWidth: 320 }}>
          <LinearProgress variant="determinate" value={pct} color={pct >= 80 ? 'success' : pct >= 50 ? 'warning' : 'error'} sx={{ flex: 1, height: 6, borderRadius: 3 }} />
          <Typography variant="body2" color="text.secondary">{t('tags.complete', { pct })}</Typography>
        </Stack>
      </Tooltip>
    </Box>
  );
}
