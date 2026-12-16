import { useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Stack, Table, TableBody, TableCell, TableHead, TableRow, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import UploadFileOutlined from '@mui/icons-material/UploadFileOutlined';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { api } from '@/services/api';
import { arabicServerMessage } from '@/localization/serverMessages';

type Kind = 'patients' | 'appointments';
interface RowResult { line: number; status: 'OK' | 'SKIPPED' | 'ERROR'; message?: string; name?: string }
interface Report { committed: boolean; rows: number; ok: number; skipped: number; errors: number; columns: string[]; results: RowResult[] }

function upload(kind: Kind, file: File, commit: boolean) {
  const form = new FormData();
  form.append('file', file);
  return api<Report>({ method: 'POST', url: `/imports/${kind}`, params: { commit }, data: form, timeout: 300_000 });
}

/** Moving from another system: upload Excel or CSV, check the preview, then import. */
export function ImportPage() {
  const { t, i18n } = useTranslation();
  const msg = (m?: string) => (m && i18n.language === 'ar' ? arabicServerMessage(m) ?? m : m);
  const [kind, setKind] = useState<Kind>('patients');
  const [file, setFile] = useState<File | null>(null);
  const preview = useMutation({ mutationFn: () => upload(kind, file!, false) });
  const run = useMutation({ mutationFn: () => upload(kind, file!, true) });
  const report = run.data ?? preview.data;
  const reset = () => { preview.reset(); run.reset(); };
  return (
    <Box sx={{ maxWidth: 1000 }}>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('import.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('import.intro')}</Typography>
      <Card sx={{ mb: 2 }}><CardContent>
        <Stack spacing={2}>
          <ToggleButtonGroup exclusive value={kind} onChange={(_, v) => { if (v) { setKind(v); reset(); } }}>
            <ToggleButton value="patients">{t('import.patients')}</ToggleButton>
            <ToggleButton value="appointments">{t('import.appointments')}</ToggleButton>
          </ToggleButtonGroup>
          <Alert severity="info">{t(`import.columns.${kind}`)}</Alert>
          <Stack direction="row" spacing={1.5} sx={{ alignItems: 'center', flexWrap: 'wrap' }}>
            <Button component="label" variant="outlined" startIcon={<UploadFileOutlined />}>
              {t('import.choose')}
              <input hidden type="file" accept=".csv,.xlsx,text/csv,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                onChange={(e) => { setFile(e.target.files?.[0] ?? null); reset(); }} />
            </Button>
            {file && <Typography>{file.name}</Typography>}
            <Button variant="contained" disabled={!file} loading={preview.isPending} onClick={() => preview.mutate()}>{t('import.preview')}</Button>
          </Stack>
          <ErrorAlert error={preview.error ?? run.error} />
        </Stack>
      </CardContent></Card>
      {report && (
        <Card><CardContent>
          <Stack direction="row" sx={{ gap: 1, flexWrap: 'wrap', alignItems: 'center', mb: 2 }}>
            <Typography variant="h4" component="h2" sx={{ flex: 1 }}>{report.committed ? t('import.done') : t('import.previewTitle')}</Typography>
            <Chip color="success" label={t('import.okCount', { count: report.ok })} />
            {report.skipped > 0 && <Chip color="warning" label={t('import.skippedCount', { count: report.skipped })} />}
            {report.errors > 0 && <Chip color="error" label={t('import.errorCount', { count: report.errors })} />}
          </Stack>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{t('import.recognised')}: {report.columns.map((c) => t(`import.col.${c}`, { defaultValue: c })).join('، ')}</Typography>
          {!report.committed && report.ok > 0 && (
            <Alert severity="warning" sx={{ mb: 2 }} action={<Button color="inherit" variant="outlined" loading={run.isPending} onClick={() => run.mutate()}>{t('import.run', { count: report.ok })}</Button>}>
              {t('import.nothingSaved')}
            </Alert>
          )}
          <Box sx={{ maxHeight: 480, overflow: 'auto' }}>
            <Table size="small" stickyHeader>
              <TableHead><TableRow><TableCell>{t('import.line')}</TableCell><TableCell>{t('import.name')}</TableCell><TableCell>{t('import.result')}</TableCell><TableCell>{t('import.message')}</TableCell></TableRow></TableHead>
              <TableBody>
                {report.results.filter((r) => r.status !== 'OK' || report.results.length <= 200).map((r) => (
                  <TableRow key={r.line}>
                    <TableCell>{r.line}</TableCell><TableCell>{r.name}</TableCell>
                    <TableCell><Chip size="small" color={r.status === 'OK' ? 'success' : r.status === 'SKIPPED' ? 'warning' : 'error'} label={t(`import.status.${r.status}`)} /></TableCell>
                    <TableCell>{msg(r.message)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </CardContent></Card>
      )}
    </Box>
  );
}
