import { useState } from 'react';
import { Box, Button, CircularProgress, MenuItem, TextField, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ApiError } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { clinicalApi } from '@/modules/clinical/clinicalApi';
import type { MedicalVisit } from '@/types/api';
import { SpecialtyFields } from './SpecialtyFields';
import { lt, templatesApi } from './templatesApi';

/** The visit's specialty form, always rendered with the exact template version the visit was recorded with. */
export function VisitSpecialtySection({ visit, values, editing, canSwitch, onChange, error }: {
  visit: MedicalVisit; values: Record<string, unknown>; editing: boolean; canSwitch: boolean;
  onChange: (v: Record<string, unknown>) => void; error: unknown;
}) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const [switching, setSwitching] = useState(false);
  const tq = useQuery({
    queryKey: ['template-version', visit.templateOwner, visit.templateCode, visit.templateVersion],
    queryFn: () => templatesApi.version(visit.templateOwner!, visit.templateCode!, visit.templateVersion!),
    enabled: !!visit.templateCode, staleTime: Infinity, // a version never changes
  });
  const available = useQuery({ queryKey: ['templates-available'], queryFn: templatesApi.available, enabled: switching });
  const change = useMutation({
    mutationFn: (code: string) => clinicalApi.changeTemplate(visit.id, code || null, visit.version),
    onSuccess: () => { setSwitching(false); void qc.invalidateQueries({ queryKey: ['visit'] }); },
  });
  const fieldErrors = error instanceof ApiError && error.code === 'SPECIALTY_VALUES_INVALID'
    ? ((error.details as { fields?: string[] })?.fields ?? []) : [];
  const empty = Object.keys(values).length === 0;

  return (
    <Box>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 1.5, flexWrap: 'wrap' }}>
        <Typography color="text.secondary" sx={{ flex: 1 }}>
          {tq.data ? `${lt(tq.data.name, i18n.language)} · ${t('templates.versionShort', { v: tq.data.version })}` : !visit.templateCode && t('templates.none')}
        </Typography>
        {canSwitch && empty && !switching && <Button size="small" onClick={() => setSwitching(true)}>{t('templates.switch')}</Button>}
      </Box>
      {switching && (
        <Box sx={{ display: 'flex', gap: 1, mb: 2, alignItems: 'center' }}>
          <TextField select size="small" label={t('templates.choose')} defaultValue={visit.templateCode ?? ''} sx={{ minWidth: 260 }}
            onChange={(e) => change.mutate(e.target.value)} disabled={change.isPending}>
            <MenuItem value=""><em>{t('templates.noTemplate')}</em></MenuItem>
            {(available.data ?? []).map((x) => <MenuItem key={x.id} value={x.code}>{lt(x.name, i18n.language)}{x.custom ? ` · ${t('templates.custom')}` : ''}</MenuItem>)}
          </TextField>
          <Button size="small" onClick={() => setSwitching(false)}>{t('common.cancel')}</Button>
          <ErrorAlert error={change.error} />
        </Box>
      )}
      {tq.isLoading && <CircularProgress size={24} />}
      <ErrorAlert error={tq.error} />
      {tq.data && <SpecialtyFields template={tq.data} values={values} editing={editing} onChange={onChange} errors={fieldErrors} />}
    </Box>
  );
}
