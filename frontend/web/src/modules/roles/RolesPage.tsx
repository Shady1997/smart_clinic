import { useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Accordion, AccordionDetails, AccordionSummary, Alert, Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions,
  DialogContent, DialogTitle, FormControlLabel, Snackbar, Stack, Switch, TextField, Tooltip, Typography,
} from '@mui/material';
import ArrowBack from '@mui/icons-material/ArrowBack';
import ExpandMore from '@mui/icons-material/ExpandMore';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { useCan } from '@/permissions/Can';
import type { CustomRole, Permission } from '@/types/api';
import { CLINIC_ROLES, groupPermissions, rolesApi } from './rolesApi';

interface Draft { id?: string; name: string; description: string; clinicOnly: boolean; permissions: Permission[] }

/** The doctor/manager decides exactly what each kind of staff member may do, by building roles from permissions. */
export function RolesPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { permissions: mine } = useWorkspace();
  const canManage = useCan('ROLE_MANAGE');
  const catalog = useQuery({ queryKey: ['role-catalog'], queryFn: rolesApi.catalog });
  const roles = useQuery({ queryKey: ['custom-roles'], queryFn: rolesApi.list });
  const [draft, setDraft] = useState<Draft | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const refresh = () => { void qc.invalidateQueries({ queryKey: ['custom-roles'] }); void qc.invalidateQueries({ queryKey: ['members'] }); };

  const save = useMutation({
    mutationFn: (d: Draft) => {
      const body = { name: d.name.trim(), description: d.description.trim() || undefined, permissions: d.permissions, clinicOnly: d.clinicOnly };
      return d.id ? rolesApi.update(d.id, body) : rolesApi.create(body);
    },
    onSuccess: () => { setDraft(null); refresh(); setToast(t('rolesPage.saved')); },
  });
  const remove = useMutation({ mutationFn: (id: string) => rolesApi.remove(id), onSuccess: () => { refresh(); setToast(t('rolesPage.deleted')); } });

  const permLabel = (p: Permission) => t(`permissions.${p}.label`);
  const builtIn = (catalog.data?.systemRoles ?? []).filter((r) => (CLINIC_ROLES as readonly string[]).includes(r.code));
  const groups = groupPermissions(catalog.data?.clinicPermissions ?? []);

  return (
    <Box sx={{ maxWidth: 960 }}>
      <Button component={RouterLink} to="/staff" startIcon={<ArrowBack sx={{ transform: i18n.dir() === 'rtl' ? 'scaleX(-1)' : undefined }} />} sx={{ mb: 2 }}>
        {t('staff.title')}
      </Button>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, flexWrap: 'wrap', mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('rolesPage.title')}</Typography>
        {canManage && (
          <Button variant="contained" onClick={() => { save.reset(); setDraft({ name: '', description: '', clinicOnly: true, permissions: [] }); }}>
            {t('rolesPage.create')}
          </Button>
        )}
      </Box>
      <Typography color="text.secondary" sx={{ mb: 3 }}>{t('rolesPage.intro')}</Typography>
      {!canManage && <Alert severity="info" sx={{ mb: 2 }}>{t('rolesPage.readOnly')}</Alert>}
      <ErrorAlert error={catalog.error ?? roles.error ?? remove.error} />

      <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('rolesPage.custom')}</Typography>
      {roles.isSuccess && roles.data.length === 0 && <Typography color="text.secondary" sx={{ mb: 3 }}>{t('rolesPage.noCustom')}</Typography>}
      <Stack spacing={1.5} sx={{ mb: 4 }}>
        {(roles.data ?? []).map((r: CustomRole) => (
          <Card key={r.id}>
            <CardContent>
              <Box sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
                <Typography sx={{ fontWeight: 700, flex: 1 }}>{r.name}</Typography>
                <Chip size="small" variant="outlined" label={r.clinicId ? t('rolesPage.thisClinic') : t('rolesPage.allClinics')} />
                {canManage && (
                  <>
                    <Button size="small" onClick={() => { save.reset(); setDraft({ id: r.id, name: r.name, description: r.description ?? '', clinicOnly: !!r.clinicId, permissions: r.permissions }); }}>
                      {t('common.edit')}
                    </Button>
                    <Button size="small" color="error" disabled={remove.isPending} loading={remove.isPending} onClick={() => remove.mutate(r.id)}>{t('rolesPage.delete')}</Button>
                  </>
                )}
              </Box>
              {r.description && <Typography variant="body2" color="text.secondary">{r.description}</Typography>}
              <Stack direction="row" sx={{ flexWrap: 'wrap', gap: 0.5, mt: 1 }}>
                {r.permissions.map((p) => <Chip key={p} size="small" label={permLabel(p)} />)}
              </Stack>
            </CardContent>
          </Card>
        ))}
      </Stack>

      <Typography variant="h4" component="h2" sx={{ mb: 1.5 }}>{t('rolesPage.builtIn')}</Typography>
      {builtIn.map((r) => (
        <Accordion key={r.code} disableGutters>
          <AccordionSummary expandIcon={<ExpandMore />}>
            <Typography sx={{ fontWeight: 600 }}>{t(`roles.${r.code}`)}</Typography>
            <Typography color="text.secondary" sx={{ mx: 1 }}>· {t('rolesPage.permissionCount', { count: r.permissions.length })}</Typography>
          </AccordionSummary>
          <AccordionDetails>
            <Stack direction="row" sx={{ flexWrap: 'wrap', gap: 0.5 }}>
              {r.permissions.map((p) => <Chip key={p} size="small" variant="outlined" label={permLabel(p)} />)}
            </Stack>
          </AccordionDetails>
        </Accordion>
      ))}
      <Typography variant="body2" color="text.secondary" sx={{ mt: 2 }}>{t('rolesPage.doctorOnly')}</Typography>

      <Dialog open={!!draft} onClose={() => setDraft(null)} fullWidth maxWidth="md">
        <DialogTitle>{draft?.id ? t('rolesPage.edit') : t('rolesPage.create')}</DialogTitle>
        {draft && (
          <DialogContent>
            <Stack spacing={2} sx={{ pt: 1 }}>
              <ErrorAlert error={save.error} />
              <TextField label={t('rolesPage.name')} value={draft.name} required autoFocus helperText={t('rolesPage.nameHint')}
                onChange={(e) => setDraft({ ...draft, name: e.target.value })} />
              <TextField label={t('rolesPage.description')} value={draft.description} onChange={(e) => setDraft({ ...draft, description: e.target.value })} />
              {!draft.id && (
                <FormControlLabel label={t('rolesPage.clinicOnly')}
                  control={<Switch checked={draft.clinicOnly} onChange={(e) => setDraft({ ...draft, clinicOnly: e.target.checked })} />} />
              )}
              {groups.map((g) => (
                <Box key={g.key}>
                  <Typography sx={{ fontWeight: 700, mb: 0.5 }}>{t(`permissionGroups.${g.key}`)}</Typography>
                  <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, columnGap: 2 }}>
                    {g.permissions.map((p) => {
                      const allowed = mine.has(p);
                      const box = (
                        <FormControlLabel disabled={!allowed} sx={{ alignItems: 'flex-start', my: 0.5 }}
                          control={<Checkbox size="small" checked={draft.permissions.includes(p)} sx={{ pt: 0.25 }}
                            onChange={(e) => setDraft({ ...draft, permissions: e.target.checked ? [...draft.permissions, p] : draft.permissions.filter((x) => x !== p) })} />}
                          label={<Box><Typography variant="body2" sx={{ fontWeight: 600 }}>{permLabel(p)}</Typography>
                            <Typography variant="caption" color="text.secondary">{t(`permissions.${p}.hint`)}</Typography></Box>} />
                      );
                      return allowed ? <Box key={p}>{box}</Box> : <Tooltip key={p} title={t('rolesPage.notYours')}><Box>{box}</Box></Tooltip>;
                    })}
                  </Box>
                </Box>
              ))}
            </Stack>
          </DialogContent>
        )}
        <DialogActions sx={{ px: 3, pb: 2 }}>
          <Button onClick={() => setDraft(null)}>{t('common.cancel')}</Button>
          <Button variant="contained" disabled={!draft || draft.name.trim().length < 2 || draft.permissions.length === 0 || save.isPending} loading={save.isPending}
            onClick={() => draft && save.mutate(draft)}>{t('common.save')}</Button>
        </DialogActions>
      </Dialog>
      <Snackbar open={!!toast} autoHideDuration={3000} onClose={() => setToast(null)} message={toast} />
    </Box>
  );
}
