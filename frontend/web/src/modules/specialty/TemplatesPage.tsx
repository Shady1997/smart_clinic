import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Paper, Stack, Table, TableBody, TableCell,
  TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { lt, templatesApi } from './templatesApi';

export function TemplatesPage() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const q = useQuery({ queryKey: ['templates-manage'], queryFn: templatesApi.manageable });
  const [creating, setCreating] = useState<string | null>(null);
  return (
    <>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, mb: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('templates.title')}</Typography>
        <Button variant="contained" onClick={() => setCreating('')}>{t('templates.create')}</Button>
      </Box>
      <Typography color="text.secondary" sx={{ mb: 3, maxWidth: 760 }}>{t('templates.intro')}</Typography>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      <TableContainer component={Paper} variant="outlined" sx={{ borderRadius: 2.5 }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>{t('templates.name')}</TableCell>
              <TableCell>{t('templates.code')}</TableCell>
              <TableCell>{t('templates.version')}</TableCell>
              <TableCell>{t('templates.status')}</TableCell>
              <TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {(q.data ?? []).map((x) => (
              <TableRow key={x.id} hover sx={{ cursor: 'pointer' }} onClick={() => navigate(`/settings/templates/${x.id}`)}>
                <TableCell>{lt(x.name, i18n.language)} {!x.custom && <Chip size="small" variant="outlined" label={t('templates.builtIn')} sx={{ mx: 1 }} />}</TableCell>
                <TableCell><bdi dir="ltr">{x.code}</bdi></TableCell>
                <TableCell>v{x.version}</TableCell>
                <TableCell><Chip size="small" color={x.status === 'PUBLISHED' ? 'success' : x.status === 'DRAFT' ? 'warning' : 'default'} variant="outlined" label={t(`templates.statusValue.${x.status}`)} /></TableCell>
                <TableCell align="right" onClick={(e) => e.stopPropagation()}>
                  {!x.custom && <Button size="small" onClick={() => setCreating(x.id)}>{t('templates.copy')}</Button>}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {creating !== null && <CreateDialog cloneFromId={creating || undefined} sourceName={lt(q.data?.find((x) => x.id === creating)?.name, i18n.language)}
        onClose={() => setCreating(null)} onCreated={(id) => navigate(`/settings/templates/${id}`)} />}
    </>
  );
}

function CreateDialog({ cloneFromId, sourceName, onClose, onCreated }: { cloneFromId?: string; sourceName?: string; onClose: () => void; onCreated: (id: string) => void }) {
  const { t } = useTranslation();
  const [en, setEn] = useState(sourceName ? `${sourceName} (custom)` : '');
  const [ar, setAr] = useState('');
  const [code, setCode] = useState('');
  const m = useMutation({ mutationFn: () => templatesApi.create(code, { en, ar }, cloneFromId), onSuccess: (x) => onCreated(x.id) });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{cloneFromId ? t('templates.copyTitle', { name: sourceName }) : t('templates.create')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <TextField label={t('templates.nameEn')} value={en} onChange={(e) => setEn(e.target.value)} autoFocus />
          <TextField slotProps={{ htmlInput: { dir: 'rtl' } }} label={t('templates.nameAr')} value={ar} onChange={(e) => setAr(e.target.value)} />
          <TextField slotProps={{ htmlInput: { dir: 'ltr' } }} label={t('templates.code')} value={code} helperText={t('templates.codeHint')}
            onChange={(e) => setCode(e.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, '_'))} />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" disabled={!code || (!en && !ar) || m.isPending} loading={m.isPending} onClick={() => m.mutate()}>{t('templates.createDraft')}</Button>
      </DialogActions>
    </Dialog>
  );
}

export const FIELD_TYPES = ['TEXT', 'TEXTAREA', 'NUMBER', 'SCALE', 'SELECT', 'MULTISELECT', 'BOOLEAN', 'DATE'] as const;
export { MenuItem };
