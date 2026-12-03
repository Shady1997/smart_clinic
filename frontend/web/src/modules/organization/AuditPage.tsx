import { Chip, Paper, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Typography } from '@mui/material';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { api } from '@/services/api';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { useWorkspace } from './WorkspaceContext';
import type { AuditEvent } from '@/types/api';

const outcomeColor = { SUCCESS: 'success', FAILURE: 'warning', DENIED: 'error' } as const;

export function AuditPage() {
  const { t, i18n } = useTranslation();
  const { organization } = useWorkspace();
  const q = useQuery({ queryKey: ['audit', organization?.id], enabled: !!organization,
    queryFn: () => api<AuditEvent[]>({ url: '/audit-events', params: { size: 100 } }) });

  return (
    <>
      <Typography variant="h2" component="h1" sx={{ mb: 3 }}>{t('audit.title')}</Typography>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      <TableContainer component={Paper} variant="outlined" sx={{ borderRadius: 2.5 }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>{t('audit.when')}</TableCell>
              <TableCell>{t('audit.action')}</TableCell>
              <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}>{t('audit.resource')}</TableCell>
              <TableCell>{t('audit.outcome')}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {(q.data ?? []).map((e) => (
              <TableRow key={e.id}>
                <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatDateTime(e.occurredAt, i18n.language)}</TableCell>
                <TableCell><bdi dir="ltr">{e.action}</bdi></TableCell>
                <TableCell sx={{ display: { xs: 'none', md: 'table-cell' } }}><bdi dir="ltr">{e.resourceType}</bdi></TableCell>
                <TableCell><Chip size="small" variant="outlined" color={outcomeColor[e.outcome]} label={e.outcome} /></TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </>
  );
}
