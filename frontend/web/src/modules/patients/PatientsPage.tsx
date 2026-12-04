import { useEffect, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import {
  Box, Button, InputAdornment, Paper, Snackbar, Table, TableBody, TableCell, TableContainer, TableHead,
  TablePagination, TableRow, TextField, Typography,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { Can } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { patientApi } from './patientApi';
import { RegisterPatientDialog } from './RegisterPatientDialog';
import { ConnectPatientDialog } from './ConnectPatientDialog';

function useDebounced<T>(value: T, ms = 300) {
  const [v, setV] = useState(value);
  useEffect(() => { const id = setTimeout(() => setV(value), ms); return () => clearTimeout(id); }, [value, ms]);
  return v;
}

export function PatientsPage() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const { clinic } = useWorkspace();
  const [params, setParams] = useSearchParams();
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const [toast, setToast] = useState<string | null>(null);
  const q = useDebounced(query.trim());
  const dialogOpen = params.get('new') === '1';
  const connectOpen = params.get('connect') === '1';

  const result = useQuery({
    queryKey: ['patients', clinic?.id, q, page],
    queryFn: () => patientApi.search(q, page),
    placeholderData: keepPreviousData,
    enabled: !!clinic,
  });

  useEffect(() => setPage(0), [q]);
  const setDialog = (open: boolean) => setParams(open ? { new: '1' } : {}, { replace: true });

  const rows = result.data?.items ?? [];
  return (
    <>
      <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center', mb: 3 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('patients.title')}</Typography>
        <Can perform="PATIENT_CREATE">
          <Button onClick={() => setParams({ connect: '1' }, { replace: true })}>{t('connect.open')}</Button>
          <Button variant="contained" onClick={() => setDialog(true)}>{t('patients.register')}</Button>
        </Can>
      </Box>

      <TextField slotProps={{ htmlInput: { 'aria-label': t('common.search') }, input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }}
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        placeholder={t('patients.searchPlaceholder')}
       
       
        sx={{ maxWidth: 480, mb: 2 }}
      />

      <ErrorAlert error={result.error} onRetry={() => result.refetch()} />

      <TableContainer component={Paper} variant="outlined" sx={{ borderRadius: 2.5 }}>
        <Table size="small" aria-label={t('patients.title')}>
          <TableHead>
            <TableRow>
              <TableCell>{t('patients.name')}</TableCell>
              <TableCell>{t('patients.mrn')}</TableCell>
              <TableCell sx={{ display: { xs: 'none', sm: 'table-cell' } }}>{t('patients.phone')}</TableCell>
              <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>{t('patients.dob')}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((p) => (
              <TableRow key={p.id} hover sx={{ cursor: 'pointer' }} tabIndex={0}
                onClick={() => navigate(`/patients/${p.id}`)}
                onKeyDown={(e) => { if (e.key === 'Enter') navigate(`/patients/${p.id}`); }}>
                <TableCell sx={{ fontWeight: 500 }}>{p.fullName}</TableCell>
                <TableCell><bdi>{p.medicalRecordNumber}</bdi></TableCell>
                <TableCell sx={{ display: { xs: 'none', sm: 'table-cell' } }}><bdi dir="ltr">{p.phone ?? '—'}</bdi></TableCell>
                <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>{formatDate(p.dateOfBirth, i18n.language)}</TableCell>
              </TableRow>
            ))}
            {result.isSuccess && rows.length === 0 && (
              <TableRow>
                <TableCell colSpan={4} sx={{ py: 6, color: 'text.secondary' }}>
                  {q ? t('patients.noResults', { q }) : t('patients.empty')}
                </TableCell>
              </TableRow>
            )}
          </TableBody>
        </Table>
        {(result.data?.total ?? 0) > 20 && (
          <TablePagination component="div" count={result.data!.total} page={page} rowsPerPage={20}
            rowsPerPageOptions={[20]} onPageChange={(_, p) => setPage(p)} />
        )}
      </TableContainer>

      <RegisterPatientDialog
        open={dialogOpen}
        onClose={() => setDialog(false)}
        onCreated={(p) => { setToast(t('patients.registered')); void result.refetch(); navigate(`/patients/${p.id}`); }}
        onOpenExisting={(id) => navigate(`/patients/${id}`)}
      />
      <ConnectPatientDialog
        open={connectOpen}
        onClose={() => setParams({}, { replace: true })}
        onConnected={(p) => { setToast(t('connect.done')); void result.refetch(); navigate(`/patients/${p.id}`); }}
        onOpenExisting={(id) => navigate(`/patients/${id}`)}
      />
      <Snackbar open={!!toast} autoHideDuration={4000} onClose={() => setToast(null)} message={toast} />
    </>
  );
}
