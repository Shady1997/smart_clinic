import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, CircularProgress, Dialog, DialogActions, DialogContent, DialogTitle, Stack, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Chip } from '@mui/material';
import VerifiedUserOutlined from '@mui/icons-material/VerifiedUserOutlined';
import { tokens } from '@/theme/tokens';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { useCan } from '@/permissions/Can';
import type { MedicalDocument } from '@/types/api';
import { documentsApi, formatBytes } from './documentsApi';
import { platformApi } from '@/modules/platform/platformApi';

export function DocumentViewerDialog({ doc, onClose, onChanged }: { doc: MedicalDocument; onClose: () => void; onChanged: () => void }) {
  const { t, i18n } = useTranslation();
  const canOpen = useCan('DOCUMENT_DOWNLOAD');
  const canRetire = useCan('MEDICAL_HISTORY_UPDATE');
  const [url, setUrl] = useState<string | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [zoom, setZoom] = useState(false);
  const [retiring, setRetiring] = useState(false);
  const [reason, setReason] = useState('');
  const previewable = doc.mediaKind !== 'DICOM' && doc.contentType !== 'image/heic';

  useEffect(() => {
    if (!canOpen || !previewable) return;
    let revoked = false;
    let objectUrl: string | null = null;
    documentsApi.objectUrl(doc.id)
      .then((u) => { objectUrl = u; if (!revoked) setUrl(u); else URL.revokeObjectURL(u); })
      .catch(setError);
    return () => { revoked = true; if (objectUrl) URL.revokeObjectURL(objectUrl); };
  }, [doc.id, canOpen, previewable]);

  const download = useMutation({ mutationFn: () => documentsApi.download(doc) });
  const dicom = useQuery({ queryKey: ['dicom-status'], queryFn: platformApi.dicomStatus, enabled: doc.mediaKind === 'DICOM', staleTime: 300_000 });
  const viewer = useMutation({ mutationFn: () => platformApi.openViewer(doc.id), onSuccess: (l) => { window.open(l.ohif, '_blank', 'noopener'); } });
  const retire = useMutation({ mutationFn: () => documentsApi.markError(doc.id, reason), onSuccess: () => { onChanged(); onClose(); } });

  return (
    <Dialog open onClose={onClose} maxWidth="lg" fullWidth>
      <DialogTitle sx={{ pb: 0.5 }}>
        {doc.title}
        <Typography variant="body2" color="text.secondary">
          {t(`documents.type.${doc.documentType}`)}
          {doc.takenOn && ` · ${formatDate(doc.takenOn, i18n.language)}`}
          {` · ${formatBytes(doc.sizeBytes)} · ${doc.uploadedByName ?? ''}`}
        </Typography>
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={error ?? download.error ?? retire.error} />
          {doc.scanStatus === 'CLEAN'
            ? <Box><Chip size="small" color="success" variant="outlined" icon={<VerifiedUserOutlined />} label={t('documents.scannedClean')} /></Box>
            : <Alert severity="info" variant="outlined">{t('documents.notScanned')}</Alert>}
          {doc.description && <Typography sx={{ whiteSpace: 'pre-wrap' }}>{doc.description}</Typography>}
          {!canOpen && <Alert severity="warning">{t('documents.noViewPermission')}</Alert>}
          {canOpen && !previewable && !(doc.mediaKind === 'DICOM' && dicom.data?.enabled) && <Alert severity="info">{doc.mediaKind === 'DICOM' ? t('documents.dicomHint') : t('documents.noPreview')}</Alert>}
          {doc.mediaKind === 'DICOM' && dicom.data?.enabled && (
            <Alert severity="info" action={<Button color="inherit" loading={viewer.isPending} disabled={doc.dicomStatus !== 'STORED'} onClick={() => viewer.mutate()}>{t('dicom.open')}</Button>}>
              {doc.dicomStatus === 'STORED' ? t('dicom.ready') : doc.dicomStatus === 'FAILED' ? t('dicom.failed') : t('dicom.preparing')}
            </Alert>
          )}
          <ErrorAlert error={viewer.error} />
          {canOpen && previewable && !url && !error && <Box sx={{ display: 'grid', placeItems: 'center', py: 8 }}><CircularProgress /></Box>}
          {url && doc.mediaKind === 'IMAGE' && (
            <Box sx={{ overflow: 'auto', maxHeight: '70vh', textAlign: 'center', bgcolor: '#111', borderRadius: 1 }}>
              <Box component="img" src={url} alt={doc.title} onClick={() => setZoom(!zoom)}
                sx={{ maxWidth: zoom ? 'none' : '100%', maxHeight: zoom ? 'none' : '70vh', cursor: zoom ? 'zoom-out' : 'zoom-in', display: 'inline-block' }} />
            </Box>
          )}
          {url && doc.mediaKind === 'PDF' && (
            <Box component="iframe" src={url} title={doc.title} sx={{ width: '100%', height: '72vh', border: 1, borderColor: 'divider', borderRadius: 1 }} />
          )}
          {url && doc.mediaKind === 'VIDEO' && (
            <Box component="video" src={url} controls sx={{ width: '100%', maxHeight: '70vh', bgcolor: '#000', borderRadius: 1 }} />
          )}
          {canOpen && doc.extractionStatus !== 'NOT_APPLICABLE' && <ExtractedText doc={doc} onChanged={onChanged} />}
          {retiring && (
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1.5}>
              <TextField label={t('documents.removeReason')} value={reason} onChange={(e) => setReason(e.target.value)} autoFocus sx={{ flex: 1 }} />
              <Button color="error" variant="contained" disabled={!reason.trim() || retire.isPending} loading={retire.isPending} onClick={() => retire.mutate()}>
                {t('documents.markError')}
              </Button>
            </Stack>
          )}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        {canRetire && doc.status === 'ACTIVE' && !retiring && (
          <Button color="error" onClick={() => setRetiring(true)} sx={{ mr: 'auto' }}>{t('documents.markError')}</Button>
        )}
        <Button onClick={onClose}>{t('common.close')}</Button>
        {canOpen && <Button variant="contained" onClick={() => download.mutate()} disabled={download.isPending} loading={download.isPending}>{t('documents.download')}</Button>}
      </DialogActions>
    </Dialog>
  );
}


/** Machine-extracted text, styled as automated (unreviewed) content distinct from clinician-entered data. */
function ExtractedText({ doc, onChanged }: { doc: MedicalDocument; onChanged: () => void }) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const canRetry = useCan('DOCUMENT_UPLOAD');
  const [copied, setCopied] = useState(false);
  const q = useQuery({
    queryKey: ['extraction', doc.id], queryFn: () => documentsApi.extraction(doc.id),
    enabled: doc.extractionStatus === 'COMPLETED',
  });
  const retry = useMutation({
    mutationFn: () => documentsApi.retryExtraction(doc.id),
    onSuccess: () => { onChanged(); void qc.invalidateQueries({ queryKey: ['extraction', doc.id] }); },
  });
  const x = q.data;
  return (
    <Box sx={{ borderLeft: 3, borderColor: tokens.color.aiAccent, pl: 2 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, flexWrap: 'wrap', mb: 1 }}>
        <Typography sx={{ fontWeight: 600, flex: 1 }}>{t('documents.extractedText')}</Typography>
        <Chip size="small" variant="outlined" label={t(`documents.extraction.${retry.isSuccess ? 'PENDING' : doc.extractionStatus}`)} />
        {x && (
          <Button size="small" onClick={() => { void navigator.clipboard?.writeText(x.text); setCopied(true); }}>
            {copied ? t('mfa.copied') : t('documents.copyText')}
          </Button>
        )}
        {canRetry && (doc.extractionStatus === 'FAILED' || doc.extractionStatus === 'UNAVAILABLE') && !retry.isSuccess && (
          <Button size="small" onClick={() => retry.mutate()} disabled={retry.isPending} loading={retry.isPending}>{t('common.retry')}</Button>
        )}
      </Box>
      <ErrorAlert error={q.error ?? retry.error} />
      {doc.extractionStatus === 'UNAVAILABLE' && <Typography variant="body2" color="text.secondary">{t('documents.ocrUnavailable')}</Typography>}
      {doc.extractionStatus === 'FAILED' && <Typography variant="body2" color="text.secondary">{t('documents.extractionFailed')}</Typography>}
      {doc.extractionStatus === 'PENDING' && <Typography variant="body2" color="text.secondary">{t('documents.extractionPending')}</Typography>}
      {x && (
        <>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            {t(`documents.method.${x.method}`)}{x.truncated && ` · ${t('documents.truncated', { n: x.pagesProcessed, total: x.pageCount })}`} · {t('documents.machineNotice')}
          </Typography>
          <Box component="pre" dir="auto" sx={{ m: 0, p: 1.5, maxHeight: 280, overflow: 'auto', whiteSpace: 'pre-wrap', fontFamily: 'inherit',
            fontSize: '0.9rem', bgcolor: 'action.hover', borderRadius: 1 }}>
            {x.text || t('documents.noTextFound')}
          </Box>
        </>
      )}
    </Box>
  );
}
