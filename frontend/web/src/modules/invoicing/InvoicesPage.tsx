import { useState } from 'react';
import { Box, Button, Card, CardContent, Chip, Stack, Table, TableBody, TableCell, TableHead, TableRow, ToggleButton, ToggleButtonGroup, Typography } from '@mui/material';
import Add from '@mui/icons-material/Add';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useCan } from '@/permissions/Can';
import { useWorkspace } from '@/modules/organization/WorkspaceContext';
import { formatMoney } from '@/modules/payments/money';
import { invoiceApi, type InvoiceStatus } from './invoicingApi';
import { InvoiceDetail, InvoiceEditor, statusColor } from './InvoiceEditor';

type Filter = 'open' | 'overdue' | 'DRAFT' | 'PAID' | 'VOID' | 'all';

/** Patient invoices: what's outstanding and overdue, new invoices, payments and instalments. */
export function InvoicesPage() {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const { clinic } = useWorkspace();
  const canManage = useCan('CASH_MANAGE');
  const [filter, setFilter] = useState<Filter>('open');
  const [creating, setCreating] = useState(false);
  const [open, setOpen] = useState<string | null>(null);
  const status: InvoiceStatus | undefined = filter === 'DRAFT' || filter === 'PAID' || filter === 'VOID' ? filter : undefined;
  const q = useQuery({ queryKey: ['invoices', clinic?.id, filter], queryFn: () => invoiceApi.list(status, filter === 'overdue'), enabled: !!clinic });
  const currency = clinic?.currency ?? 'EGP';
  const money = (v: number) => formatMoney(v, currency, i18n.language);
  const rows = (q.data?.invoices ?? []).filter((i) => filter !== 'open' || i.status === 'ISSUED' || i.status === 'PARTIALLY_PAID');
  return (
    <>
      <Stack direction="row" sx={{ alignItems: 'center', mb: 2, gap: 1 }}>
        <Typography variant="h2" component="h1" sx={{ flex: 1 }}>{t('invoices.title')}</Typography>
        {canManage && <Button variant="contained" startIcon={<Add />} onClick={() => setCreating(true)}>{t('invoices.new')}</Button>}
      </Stack>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', mb: 2 }}>
        <Card sx={{ borderTop: 3, borderTopColor: 'info.main' }}><CardContent>
          <Typography variant="body2" color="text.secondary">{t('invoices.outstanding')}</Typography>
          <Typography sx={{ fontSize: 24, fontWeight: 700 }}>{money(q.data?.outstandingMinor ?? 0)}</Typography>
        </CardContent></Card>
        <Card sx={{ borderTop: 3, borderTopColor: 'error.main', cursor: 'pointer' }} onClick={() => setFilter('overdue')}><CardContent>
          <Typography variant="body2" color="text.secondary">{t('invoices.overdue')}</Typography>
          <Typography sx={{ fontSize: 24, fontWeight: 700 }}>{money(q.data?.overdueMinor ?? 0)}</Typography>
          <Typography variant="body2" color="text.secondary">{t('invoices.overdueCount', { count: q.data?.overdueCount ?? 0 })}</Typography>
        </CardContent></Card>
      </Box>
      <ToggleButtonGroup size="small" exclusive value={filter} onChange={(_, v) => v && setFilter(v)} sx={{ mb: 1.5, flexWrap: 'wrap' }}>
        {(['open', 'overdue', 'DRAFT', 'PAID', 'VOID', 'all'] as const).map((f) => <ToggleButton key={f} value={f}>{t(`invoices.filter.${f}`)}</ToggleButton>)}
      </ToggleButtonGroup>
      <ErrorAlert error={q.error} />
      <Card>
        <Box sx={{ overflowX: 'auto' }}>
          <Table>
            <TableHead><TableRow>
              <TableCell>{t('invoices.number')}</TableCell><TableCell>{t('invoices.patient')}</TableCell><TableCell>{t('invoices.date')}</TableCell>
              <TableCell align="right">{t('invoices.total')}</TableCell><TableCell align="right">{t('invoices.balance')}</TableCell><TableCell>{t('invoices.statusLabel')}</TableCell>
            </TableRow></TableHead>
            <TableBody>
              {q.isSuccess && rows.length === 0 && <TableRow><TableCell colSpan={6}><Typography color="text.secondary" sx={{ py: 2 }}>{t('invoices.empty')}</Typography></TableCell></TableRow>}
              {rows.map((i) => (
                <TableRow key={i.id} hover sx={{ cursor: 'pointer' }} onClick={() => setOpen(i.id)}>
                  <TableCell><bdi dir="ltr">{i.number ?? '—'}</bdi></TableCell>
                  <TableCell>{i.patientName}<Typography variant="body2" color="text.secondary"><bdi>{i.medicalRecordNumber}</bdi></Typography></TableCell>
                  <TableCell>{formatDate(i.issuedAt ?? i.createdAt, i18n.language)}</TableCell>
                  <TableCell align="right">{money(i.totalMinor)}</TableCell>
                  <TableCell align="right">{money(i.balanceMinor)}</TableCell>
                  <TableCell><Chip size="small" color={statusColor(i.status)} label={t(`invoices.status.${i.status}`)} /></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Box>
      </Card>
      {creating && <InvoiceEditor onClose={() => setCreating(false)} onSaved={(inv) => { setCreating(false); void qc.invalidateQueries({ queryKey: ['invoices'] }); setOpen(inv.id); }} />}
      {open && <InvoiceDetail id={open} onClose={() => setOpen(null)} />}
    </>
  );
}
