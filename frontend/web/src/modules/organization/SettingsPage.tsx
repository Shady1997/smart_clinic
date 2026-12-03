import { useState } from 'react';
import { Card, CardContent, FormControlLabel, Snackbar, Stack, Switch, Typography } from '@mui/material';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useWorkspace } from './WorkspaceContext';
import type { Organization } from '@/types/api';

export function SettingsPage() {
  const { t } = useTranslation();
  const { organization } = useWorkspace();
  const qc = useQueryClient();
  const [toast, setToast] = useState(false);
  const save = useMutation({
    mutationFn: (patch: { requireMfa?: boolean; allowPatientSelfRegistration?: boolean; aiEnabled?: boolean; allowExternalAi?: boolean }) =>
      api<Organization>({ method: 'PUT', url: `/organizations/${organization!.id}/settings`, data: patch }),
    onSuccess: () => { setToast(true); void qc.invalidateQueries({ queryKey: ['workspaces'] }); },
  });
  const st = organization?.settings;
  if (!organization || !st) return null;

  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 3 }}>{t('settings.title')}</Typography>
      <ErrorAlert error={save.error} />
      <Card sx={{ mt: 2, maxWidth: 720 }}>
        <CardContent>
          <Stack spacing={3}>
            <div>
              <FormControlLabel
                control={<Switch checked={st.requireMfa} disabled={save.isPending}
                  onChange={(e) => save.mutate({ requireMfa: e.target.checked })} />}
                label={<Typography sx={{ fontWeight: 600 }}>{t('settings.requireMfa')}</Typography>}
              />
              <Typography variant="body2" color="text.secondary">{t('settings.requireMfaHint')}</Typography>
            </div>
            <div>
              <FormControlLabel
                control={<Switch checked={st.allowPatientSelfRegistration} disabled={save.isPending}
                  onChange={(e) => save.mutate({ allowPatientSelfRegistration: e.target.checked })} />}
                label={<Typography sx={{ fontWeight: 600 }}>{t('settings.allowSelf')}</Typography>}
              />
              <Typography variant="body2" color="text.secondary">{t('settings.allowSelfHint')}</Typography>
            </div>
            <div>
              <FormControlLabel
                control={<Switch checked={st.aiEnabled} disabled={save.isPending} onChange={(e) => save.mutate({ aiEnabled: e.target.checked })} />}
                label={<Typography sx={{ fontWeight: 600 }}>{t('settings.aiEnabled')}</Typography>}
              />
              <Typography variant="body2" color="text.secondary">{t('settings.aiEnabledHint')}</Typography>
            </div>
            <div>
              <FormControlLabel
                control={<Switch checked={!!st.allowExternalAi} disabled={save.isPending || !st.aiEnabled}
                  onChange={(e) => save.mutate({ allowExternalAi: e.target.checked })} />}
                label={<Typography sx={{ fontWeight: 600 }}>{t('settings.allowExternalAi')}</Typography>}
              />
              <Typography variant="body2" color="text.secondary">{t('settings.allowExternalAiHint')}</Typography>
            </div>
          </Stack>
        </CardContent>
      </Card>
      <Snackbar open={toast} autoHideDuration={3000} onClose={() => setToast(false)} message={t('settings.saved')} />
    </>
  );
}
