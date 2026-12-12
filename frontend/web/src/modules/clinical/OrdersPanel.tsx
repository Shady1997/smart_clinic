import { useState } from 'react';
import {
  Box, Button, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem,
  Paper, Stack, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDateTime } from '@/components/format';
import { Can } from '@/permissions/Can';
import type { DocumentType, ExamOrder, MedicalDocument, OrderCategory } from '@/types/api';
import AttachFileOutlined from '@mui/icons-material/AttachFileOutlined';
import { usePatientDocuments } from '@/modules/documents/DocumentsPanel';
import { UploadDocumentDialog } from '@/modules/documents/UploadDocumentDialog';
import { DocumentViewerDialog } from '@/modules/documents/DocumentViewerDialog';
import { useQueryClient } from '@tanstack/react-query';
import { clinicalApi, type OrderInput } from './clinicalApi';

const CATEGORIES: OrderCategory[] = ['LABORATORY', 'IMAGING', 'CARDIOLOGY', 'PATHOLOGY', 'OTHER'];

/** Common tests as quick picks; free text is always allowed. A coded catalog arrives with Epic 10. */
const QUICK: Record<OrderCategory, string[]> = {
  LABORATORY: ['CBC', 'HbA1c', 'Fasting blood glucose', 'Lipid profile', 'Liver function tests', 'Kidney function tests', 'TSH', 'Urinalysis', 'CRP'],
  IMAGING: ['Chest X-ray', 'Abdominal ultrasound', 'CT brain', 'MRI lumbar spine', 'Knee X-ray'],
  CARDIOLOGY: ['ECG', 'Echocardiogram', 'Holter 24h', 'Stress test'],
  PATHOLOGY: ['Biopsy histopathology', 'Pap smear'],
  OTHER: [],
};

const DOC_TYPE: Record<OrderCategory, DocumentType> = {
  LABORATORY: 'LAB_REPORT', PATHOLOGY: 'LAB_REPORT', IMAGING: 'IMAGING', CARDIOLOGY: 'IMAGING', OTHER: 'OTHER',
};

interface Props {
  orders: ExamOrder[]; patientId: string; clinicId?: string; visitId?: string;
  onChanged: () => void; showVisitLink?: (visitId: string) => void;
}

export function OrdersPanel({ orders, patientId, clinicId, visitId, onChanged, showVisitLink }: Props) {
  const { t, i18n } = useTranslation();
  const qc = useQueryClient();
  const docsQ = usePatientDocuments(patientId, clinicId);
  const [attaching, setAttaching] = useState<ExamOrder | null>(null);
  const [viewing, setViewing] = useState<MedicalDocument | null>(null);
  const refreshDocs = () => qc.invalidateQueries({ queryKey: ['documents', clinicId, patientId] });
  const [placing, setPlacing] = useState(false);
  const [resulting, setResulting] = useState<ExamOrder | null>(null);
  const [cancelling, setCancelling] = useState<ExamOrder | null>(null);

  return (
    <Stack spacing={1.5}>
      {visitId && (
        <Can perform="MEDICAL_HISTORY_CREATE">
          <Box><Button variant="outlined" onClick={() => setPlacing(true)}>{t('orders.place')}</Button></Box>
        </Can>
      )}
      {orders.length === 0 && <Typography color="text.secondary">{t('orders.none')}</Typography>}
      {orders.map((o) => (
        <Paper key={o.id} variant="outlined" sx={{ p: 2, borderRadius: 2 }}>
          <Box sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
            <Typography sx={{ fontWeight: 600, flex: 1, minWidth: 160 }}>{o.testName}</Typography>
            <Chip size="small" variant="outlined" label={t(`orders.category.${o.category}`)} />
            {o.priority === 'URGENT' && <Chip size="small" color="error" label={t('orders.priority.URGENT')} />}
            {o.origin === 'AI_SUGGESTED_ACCEPTED' && <Chip size="small" variant="outlined" label={t('ai.suggestedBadge')} />}
            <Chip size="small" color={o.status === 'RESULTED' ? (o.resultAbnormal ? 'warning' : 'success') : 'default'}
              variant={o.status === 'ORDERED' ? 'outlined' : 'filled'}
              label={o.status === 'RESULTED' && o.resultAbnormal ? t('orders.abnormal') : t(`orders.status.${o.status}`)} />
          </Box>
          {o.clinicalIndication && (
            <Typography variant="body2" sx={{ mt: 0.5 }}><b>{t('orders.indication')}:</b> {o.clinicalIndication}</Typography>
          )}
          {o.instructions && <Typography variant="body2" color="text.secondary">{o.instructions}</Typography>}
          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
            {t('orders.orderedBy', { name: o.orderedByName ?? '—', date: formatDateTime(o.orderedAt, i18n.language) })}
          </Typography>
          {o.status === 'RESULTED' && (
            <Box sx={{ mt: 1, p: 1.5, bgcolor: 'action.hover', borderRadius: 1 }}>
              <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{o.resultSummary}</Typography>
              <Typography variant="body2" color="text.secondary">
                {t('orders.resultedBy', { name: o.resultedByName ?? '—', date: formatDateTime(o.resultedAt, i18n.language) })}
              </Typography>
            </Box>
          )}
          {(docsQ.data ?? []).some((d) => d.orderId === o.id) && (
            <Box sx={{ display: 'flex', gap: 0.75, flexWrap: 'wrap', mt: 1 }}>
              {(docsQ.data ?? []).filter((d) => d.orderId === o.id).map((d) => (
                <Chip key={d.id} size="small" icon={<AttachFileOutlined />} label={d.title} clickable onClick={() => setViewing(d)} />
              ))}
            </Box>
          )}
          {o.status === 'CANCELLED' && (
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>{t('orders.cancelledReason', { reason: o.cancelReason })}</Typography>
          )}
          <Stack direction="row" spacing={1} sx={{ mt: 1 }}>
            {o.status === 'ORDERED' && (
              <Can perform="MEDICAL_HISTORY_UPDATE">
                <Button size="small" onClick={() => setResulting(o)}>{t('orders.recordResult')}</Button>
                <Button size="small" color="error" onClick={() => setCancelling(o)}>{t('orders.cancel')}</Button>
              </Can>
            )}
            {o.status !== 'CANCELLED' && (
              <Can perform="DOCUMENT_UPLOAD">
                <Button size="small" startIcon={<AttachFileOutlined />} onClick={() => setAttaching(o)}>{t('orders.attach')}</Button>
              </Can>
            )}
            {showVisitLink && <Button size="small" onClick={() => showVisitLink(o.visitId)}>{t('orders.openVisit')}</Button>}
          </Stack>
        </Paper>
      ))}

      {attaching && (
        <UploadDocumentDialog patientId={patientId} orderId={attaching.id} defaultType={DOC_TYPE[attaching.category]}
          defaultTitle={attaching.testName} onClose={() => setAttaching(null)}
          onUploaded={() => { setAttaching(null); void refreshDocs(); }} />
      )}
      {viewing && <DocumentViewerDialog doc={viewing} onClose={() => setViewing(null)} onChanged={() => void refreshDocs()} />}
      {placing && visitId && <PlaceOrderDialog visitId={visitId} onClose={() => setPlacing(false)} onDone={() => { setPlacing(false); onChanged(); }} />}
      {resulting && <ResultDialog order={resulting} onClose={() => setResulting(null)} onDone={() => { setResulting(null); onChanged(); }} />}
      {cancelling && <CancelDialog order={cancelling} onClose={() => setCancelling(null)} onDone={() => { setCancelling(null); onChanged(); }} />}
    </Stack>
  );
}

function PlaceOrderDialog({ visitId, onClose, onDone }: { visitId: string; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [f, setF] = useState<OrderInput>({ category: 'LABORATORY', testName: '', priority: 'ROUTINE', clinicalIndication: '', instructions: '' });
  const m = useMutation({ mutationFn: () => clinicalApi.placeOrder(visitId, f), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('orders.place')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <TextField select label={t('orders.categoryLabel')} value={f.category}
            onChange={(e) => setF({ ...f, category: e.target.value as OrderCategory, testName: '' })}>
            {CATEGORIES.map((c) => <MenuItem key={c} value={c}>{t(`orders.category.${c}`)}</MenuItem>)}
          </TextField>
          {QUICK[f.category].length > 0 && (
            <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 0.75 }}>
              {QUICK[f.category].map((q) => (
                <Chip key={q} label={q} size="small" clickable color={f.testName === q ? 'primary' : 'default'}
                  variant={f.testName === q ? 'filled' : 'outlined'} onClick={() => setF({ ...f, testName: q })} />
              ))}
            </Box>
          )}
          <TextField label={t('orders.testName')} value={f.testName} onChange={(e) => setF({ ...f, testName: e.target.value })} required />
          <Box>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 0.5 }}>{t('orders.priorityLabel')}</Typography>
            <ToggleButtonGroup exclusive size="small" value={f.priority} onChange={(_, v) => v && setF({ ...f, priority: v })}>
              <ToggleButton value="ROUTINE">{t('orders.priority.ROUTINE')}</ToggleButton>
              <ToggleButton value="URGENT">{t('orders.priority.URGENT')}</ToggleButton>
            </ToggleButtonGroup>
          </Box>
          <TextField label={t('orders.indication')} helperText={t('orders.indicationHint')} value={f.clinicalIndication}
            onChange={(e) => setF({ ...f, clinicalIndication: e.target.value })} multiline minRows={2} />
          <TextField label={t('orders.instructions')} value={f.instructions} onChange={(e) => setF({ ...f, instructions: e.target.value })} />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={!f.testName.trim() || m.isPending} loading={m.isPending}>{t('orders.placeShort')}</Button>
      </DialogActions>
    </Dialog>
  );
}

function ResultDialog({ order, onClose, onDone }: { order: ExamOrder; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [summary, setSummary] = useState('');
  const [abnormal, setAbnormal] = useState(false);
  const m = useMutation({ mutationFn: () => clinicalApi.resultOrder(order.id, summary, abnormal), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('orders.recordResult')}: {order.testName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <TextField label={t('orders.resultSummary')} value={summary} onChange={(e) => setSummary(e.target.value)} multiline minRows={4} autoFocus />
          <FormControlLabel control={<Checkbox checked={abnormal} onChange={(e) => setAbnormal(e.target.checked)} />} label={t('orders.markAbnormal')} />
          <Typography variant="body2" color="text.secondary">{t('orders.attachLater')}</Typography>
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={!summary.trim() || m.isPending} loading={m.isPending}>{t('common.save')}</Button>
      </DialogActions>
    </Dialog>
  );
}

function CancelDialog({ order, onClose, onDone }: { order: ExamOrder; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const [reason, setReason] = useState('');
  const m = useMutation({ mutationFn: () => clinicalApi.cancelOrder(order.id, reason), onSuccess: onDone });
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>{t('orders.cancel')}: {order.testName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <TextField label={t('orders.cancelReason')} value={reason} onChange={(e) => setReason(e.target.value)} autoFocus />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose}>{t('common.back')}</Button>
        <Button color="error" variant="contained" onClick={() => m.mutate()} disabled={!reason.trim() || m.isPending} loading={m.isPending}>{t('orders.cancel')}</Button>
      </DialogActions>
    </Dialog>
  );
}
