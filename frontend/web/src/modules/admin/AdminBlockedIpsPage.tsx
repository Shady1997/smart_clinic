import { Button, Card, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Typography } from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { api } from '@/services/api';

interface BlockedIp { ip: string; blockedAt: string; until: string; attempts: number }

/** Public IPs blocked after too many failed sign-ins / sign-ups, with a button to lift the block early. */
export function AdminBlockedIpsPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ['admin', 'blocked-ips'], queryFn: () => api<BlockedIp[]>({ url: '/admin/blocked-ips' }), refetchInterval: 30_000 });
  const unblock = useMutation({
    mutationFn: (ip: string) => api({ method: 'DELETE', url: `/admin/blocked-ips/${encodeURIComponent(ip)}` }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['admin', 'blocked-ips'] }),
  });
  const rows = q.data ?? [];
  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 1 }}>{t('admin.blockedIps.title')}</Typography>
      <Typography color="text.secondary" sx={{ mb: 2 }}>{t('admin.blockedIps.intro')}</Typography>
      <ErrorAlert error={q.error ?? unblock.error} />
      <Card variant="outlined">
        <TableContainer>
          <Table size="small">
            <TableHead><TableRow>
              <TableCell>{t('admin.blockedIps.ip')}</TableCell><TableCell>{t('admin.blockedIps.since')}</TableCell>
              <TableCell>{t('admin.blockedIps.until')}</TableCell><TableCell>{t('admin.blockedIps.attempts')}</TableCell><TableCell />
            </TableRow></TableHead>
            <TableBody>
              {q.isSuccess && rows.length === 0 && (
                <TableRow><TableCell colSpan={5}><Typography color="text.secondary" sx={{ py: 1 }}>{t('admin.blockedIps.none')}</Typography></TableCell></TableRow>
              )}
              {rows.map((r) => (
                <TableRow key={r.ip}>
                  <TableCell><bdi dir="ltr">{r.ip}</bdi></TableCell>
                  <TableCell>{formatDateTime(r.blockedAt, i18n.language)}</TableCell>
                  <TableCell>{formatDateTime(r.until, i18n.language)}</TableCell>
                  <TableCell>{r.attempts}</TableCell>
                  <TableCell align="right">
                    <Button size="small" disabled={unblock.isPending} loading={unblock.isPending} onClick={() => unblock.mutate(r.ip)}>{t('admin.blockedIps.unblock')}</Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      </Card>
    </>
  );
}
