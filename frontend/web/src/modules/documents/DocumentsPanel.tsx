import { useEffect, useRef, useState } from 'react';
import { Box, Button, Card, CardActionArea, Chip, Stack, Typography } from '@mui/material';
import PictureAsPdfOutlined from '@mui/icons-material/PictureAsPdfOutlined';
import MovieOutlined from '@mui/icons-material/MovieOutlined';
import BlurOnOutlined from '@mui/icons-material/BlurOnOutlined';
import ImageOutlined from '@mui/icons-material/ImageOutlined';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { formatDate } from '@/components/format';
import { Can, useCan } from '@/permissions/Can';
import type { DocumentType, MedicalDocument } from '@/types/api';
import { documentsApi } from './documentsApi';
import { DocumentViewerDialog } from './DocumentViewerDialog';
import { UploadDocumentDialog } from './UploadDocumentDialog';
import { useRememberedToggle } from '@/services/useRememberedToggle';

export const documentsKey = (clinicId?: string, patientId?: string, includeRemoved = false) =>
  ['documents', clinicId, patientId, includeRemoved];

/** Shared list of a patient's documents, used by the shared hook in panels and order cards. */
export function usePatientDocuments(patientId: string, clinicId?: string, includeRemoved = false) {
  const canView = useCan('DOCUMENT_VIEW');
  return useQuery({
    queryKey: documentsKey(clinicId, patientId, includeRemoved),
    queryFn: () => documentsApi.list(patientId, includeRemoved),
    enabled: canView && !!clinicId,
    // Keep refreshing while text extraction is running in the background.
    refetchInterval: (query) => (query.state.data?.some((d) => d.extractionStatus === 'PENDING') ? 4000 : false),
  });
}

interface Props {
  patientId: string; clinicId?: string; visitId?: string; orderId?: string;
  defaultType?: DocumentType; compact?: boolean;
}

export function DocumentsPanel({ patientId, clinicId, visitId, orderId, defaultType, compact }: Props) {
  const { t } = useTranslation();
  const qc = useQueryClient();
  const [showRemoved, setShowRemoved] = useRememberedToggle('documents.showRemoved');
  const q = usePatientDocuments(patientId, clinicId, showRemoved);
  const [uploading, setUploading] = useState(false);
  const [viewing, setViewing] = useState<MedicalDocument | null>(null);

  const docs = (q.data ?? []).filter((d) => (!visitId || d.visitId === visitId) && (!orderId || d.orderId === orderId));
  const refresh = () => qc.invalidateQueries({ queryKey: ['documents', clinicId, patientId] });

  return (
    <Stack spacing={2}>
      <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
        <Can perform="DOCUMENT_UPLOAD">
          <Button variant={compact ? 'outlined' : 'contained'} onClick={() => setUploading(true)}>{t('documents.upload')}</Button>
        </Can>
        {!compact && (
          <Button onClick={() => setShowRemoved(!showRemoved)}>{showRemoved ? t('documents.hideRemoved') : t('documents.showRemoved')}</Button>
        )}
      </Box>
      <ErrorAlert error={q.error} onRetry={() => q.refetch()} />
      {q.isSuccess && docs.length === 0 && <Typography color="text.secondary">{t('documents.none')}</Typography>}
      <Box sx={{ display: 'grid', gap: 1.5, gridTemplateColumns: compact ? 'repeat(auto-fill, minmax(160px, 1fr))' : 'repeat(auto-fill, minmax(190px, 1fr))' }}>
        {docs.map((d) => <DocumentTile key={d.id} doc={d} onOpen={() => setViewing(d)} />)}
      </Box>
      {uploading && (
        <UploadDocumentDialog patientId={patientId} visitId={visitId} orderId={orderId} defaultType={defaultType}
          onClose={() => setUploading(false)} onUploaded={() => { setUploading(false); void refresh(); }} />
      )}
      {viewing && <DocumentViewerDialog doc={(q.data ?? []).find((d) => d.id === viewing.id) ?? viewing} onClose={() => setViewing(null)} onChanged={() => void refresh()} />}
    </Stack>
  );
}

const ICON = { PDF: <PictureAsPdfOutlined />, VIDEO: <MovieOutlined />, DICOM: <BlurOnOutlined />, IMAGE: <ImageOutlined /> };

/** Image tiles load a thumbnail only when scrolled into view; other kinds show an icon. */
export function DocumentTile({ doc, onOpen }: { doc: MedicalDocument; onOpen: () => void }) {
  const { t, i18n } = useTranslation();
  const canOpen = useCan('DOCUMENT_DOWNLOAD');
  const ref = useRef<HTMLDivElement>(null);
  const [thumb, setThumb] = useState<string | null>(null);
  const wantsThumb = canOpen && doc.mediaKind === 'IMAGE' && doc.contentType !== 'image/heic' && doc.sizeBytes < 8 * 1024 * 1024;

  useEffect(() => {
    if (!wantsThumb || !ref.current) return;
    let url: string | null = null;
    let cancelled = false;
    const obs = new IntersectionObserver((entries) => {
      if (entries.some((e) => e.isIntersecting)) {
        obs.disconnect();
        documentsApi.objectUrl(doc.id).then((u) => { url = u; if (!cancelled) setThumb(u); else URL.revokeObjectURL(u); }).catch(() => undefined);
      }
    });
    obs.observe(ref.current);
    return () => { cancelled = true; obs.disconnect(); if (url) URL.revokeObjectURL(url); };
  }, [doc.id, wantsThumb]);

  return (
    <Card ref={ref} sx={{ opacity: doc.status === 'ACTIVE' ? 1 : 0.55 }}>
      <CardActionArea onClick={onOpen} sx={{ height: '100%' }}>
        <Box sx={{ height: 110, display: 'grid', placeItems: 'center', bgcolor: 'action.hover', color: 'text.secondary', overflow: 'hidden' }}>
          {thumb ? <Box component="img" src={thumb} alt="" sx={{ width: '100%', height: '100%', objectFit: 'cover' }} />
            : <Box sx={{ '& svg': { fontSize: 40 } }}>{ICON[doc.mediaKind]}</Box>}
        </Box>
        <Box sx={{ p: 1.25 }}>
          <Typography variant="body2" sx={{ fontWeight: 600 }} noWrap title={doc.title}>{doc.title}</Typography>
          <Typography variant="body2" color="text.secondary" noWrap>{t(`documents.type.${doc.documentType}`)}</Typography>
          <Typography variant="body2" color="text.secondary">{formatDate(doc.takenOn ?? doc.createdAt, i18n.language)}</Typography>
          {doc.status !== 'ACTIVE' && <Chip size="small" label={t('documents.removed')} sx={{ mt: 0.5 }} />}
          {doc.status === 'ACTIVE' && doc.extractionStatus === 'PENDING' && <Chip size="small" variant="outlined" label={t('documents.extraction.PENDING')} sx={{ mt: 0.5 }} />}
          {doc.status === 'ACTIVE' && doc.extractionStatus === 'COMPLETED' && <Chip size="small" variant="outlined" label={t('documents.textReady')} sx={{ mt: 0.5 }} />}
        </Box>
      </CardActionArea>
    </Card>
  );
}
