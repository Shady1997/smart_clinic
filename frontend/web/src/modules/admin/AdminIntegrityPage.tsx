import { Alert, Box, Button, Card, CardContent, Chip, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { api } from '@/services/api';

interface Problem { chain: string; seq: number; eventId?: string; kind: string }
interface AuditReport { checkedAt: string; linksChecked: number; chains: number; unsealedOlderThanHour: number; intact: boolean; problems: Problem[] }
interface OpsCheck { type: string; ok: boolean; at: string; summary?: string }
interface Status { audit: AuditReport | null; restoreTest: { last: OpsCheck | null; stale: boolean } }

/** Is the audit log untouched, and does the last backup really restore? */
export function AdminIntegrityPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin', 'integrity'], queryFn: () => api<Status>({ url: '/admin/integrity' }) });
  const verify = useMutation({
    mutationFn: () => api<AuditReport>({ method: 'POST', url: '/admin/integrity/verify-audit' }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['admin', 'integrity'] }),
  });
  const audit = verify.data ?? q.data?.audit ?? null;
  const restore = q.data?.restoreTest;
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('admin.integrity.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('admin.integrity.intro')}</Typography>
      <ErrorAlert error={q.error ?? verify.error} />
      <Stack spacing={2}>
        <Card variant="outlined">
          <CardContent>
            <Stack direction="row" spacing={1} sx={{ alignItems: 'center', mb: 1, flexWrap: 'wrap' }}>
              <Typography variant="h6" component="h2" sx={{ flex: 1 }}>{t('admin.integrity.auditTitle')}</Typography>
              {audit && <Chip color={audit.intact ? 'success' : 'error'} label={audit.intact ? t('admin.integrity.intact') : t('admin.integrity.broken')} />}
              <Button variant="contained" onClick={() => verify.mutate()} loading={verify.isPending}>{t('admin.integrity.verifyNow')}</Button>
            </Stack>
            {!audit && <Typography color="text.secondary">{t('admin.integrity.notVerified')}</Typography>}
            {audit && (
              <Typography color="text.secondary">
                {t('admin.integrity.auditSummary', { links: audit.linksChecked.toLocaleString(i18n.language), chains: audit.chains, at: formatDateTime(audit.checkedAt, i18n.language) })}
              </Typography>
            )}
            {audit && audit.unsealedOlderThanHour > 0 && <Alert severity="warning" sx={{ mt: 1 }}>{t('admin.integrity.unsealed', { count: audit.unsealedOlderThanHour })}</Alert>}
            {audit && audit.problems.length > 0 && (
              <Box sx={{ mt: 1.5, overflowX: 'auto' }}>
                <Alert severity="error" sx={{ mb: 1 }}>{t('admin.integrity.brokenHelp')}</Alert>
                <Table size="small">
                  <TableHead><TableRow><TableCell>{t('admin.integrity.chain')}</TableCell><TableCell>#</TableCell><TableCell>{t('admin.integrity.problem')}</TableCell><TableCell>{t('admin.integrity.event')}</TableCell></TableRow></TableHead>
                  <TableBody>
                    {audit.problems.map((p) => (
                      <TableRow key={`${p.chain}-${p.seq}-${p.kind}`}>
                        <TableCell><bdi dir="ltr">{p.chain}</bdi></TableCell><TableCell>{p.seq}</TableCell>
                        <TableCell>{t(`admin.integrity.kind.${p.kind}`)}</TableCell><TableCell><bdi dir="ltr">{p.eventId ?? '—'}</bdi></TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            )}
          </CardContent>
        </Card>
        <Card variant="outlined">
          <CardContent>
            <Stack direction="row" spacing={1} sx={{ alignItems: 'center', mb: 1 }}>
              <Typography variant="h6" component="h2" sx={{ flex: 1 }}>{t('admin.integrity.restoreTitle')}</Typography>
              {restore?.last && <Chip color={restore.last.ok && !restore.stale ? 'success' : 'error'}
                label={!restore.last.ok ? t('admin.integrity.failed') : restore.stale ? t('admin.integrity.stale') : t('admin.integrity.passed')} />}
            </Stack>
            {!restore?.last && <Alert severity="warning">{t('admin.integrity.noRestoreTest')}</Alert>}
            {restore?.last && (
              <Typography color="text.secondary">
                {formatDateTime(restore.last.at, i18n.language)} — <bdi dir="ltr">{restore.last.summary}</bdi>
              </Typography>
            )}
            <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>{t('admin.integrity.restoreHelp')}</Typography>
          </CardContent>
        </Card>
      </Stack>
    </>
  );
}
