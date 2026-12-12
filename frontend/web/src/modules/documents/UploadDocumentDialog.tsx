import { useRef, useState } from 'react';
import {
  Alert, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, LinearProgress, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import CloudUploadOutlined from '@mui/icons-material/CloudUploadOutlined';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import type { DocumentType, MedicalDocument } from '@/types/api';
import { ACCEPT, MAX_UPLOAD_BYTES, documentsApi, formatBytes } from './documentsApi';

export const DOCUMENT_TYPES: DocumentType[] = ['IMAGING', 'LAB_REPORT', 'CLINICAL_PHOTO', 'REFERRAL', 'DISCHARGE_SUMMARY', 'PRESCRIPTION', 'CONSENT_FORM', 'ID_DOCUMENT', 'OTHER'];

interface Props {
  patientId: string; visitId?: string; orderId?: string; defaultType?: DocumentType; defaultTitle?: string;
  onClose: () => void; onUploaded: (d: MedicalDocument) => void;
}

export function UploadDocumentDialog({ patientId, visitId, orderId, defaultType = 'OTHER', defaultTitle, onClose, onUploaded }: Props) {
  const { t } = useTranslation();
  const input = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [type, setType] = useState<DocumentType>(defaultType);
  const [title, setTitle] = useState(defaultTitle ?? '');
  const [takenOn, setTakenOn] = useState('');
  const [description, setDescription] = useState('');
  const [progress, setProgress] = useState(0);
  const [drag, setDrag] = useState(false);
  const tooBig = !!file && file.size > MAX_UPLOAD_BYTES;

  const pick = (f?: File | null) => {
    if (!f) return;
    setFile(f);
    if (!title) setTitle(f.name.replace(/\.[^.]+$/, ''));
  };

  const m = useMutation({
    mutationFn: () => documentsApi.upload(patientId, {
      file: file!, documentType: type, title, description, takenOn: takenOn || undefined, visitId, orderId,
    }, setProgress),
    onSuccess: onUploaded,
  });

  return (
    <Dialog open onClose={m.isPending ? undefined : onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{t('documents.upload')}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ pt: 1 }}>
          <ErrorAlert error={m.error} />
          <Box
            role="button" tabIndex={0} aria-label={t('documents.chooseFile')}
            onClick={() => input.current?.click()}
            onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') input.current?.click(); }}
            onDragOver={(e) => { e.preventDefault(); setDrag(true); }}
            onDragLeave={() => setDrag(false)}
            onDrop={(e) => { e.preventDefault(); setDrag(false); pick(e.dataTransfer.files?.[0]); }}
            sx={{
              border: 2, borderStyle: 'dashed', borderRadius: 2, p: 3, textAlign: 'center', cursor: 'pointer',
              borderColor: drag ? 'primary.main' : 'divider', bgcolor: drag ? 'action.hover' : 'transparent',
            }}
          >
            <CloudUploadOutlined color="primary" sx={{ fontSize: 40 }} />
            {file ? (
              <Typography sx={{ fontWeight: 500, wordBreak: 'break-all' }} dir="auto">{file.name} · {formatBytes(file.size)}</Typography>
            ) : (
              <Typography>{t('documents.dropHere')}</Typography>
            )}
            <Typography variant="body2" color="text.secondary">{t('documents.allowed')}</Typography>
            <input ref={input} type="file" hidden accept={ACCEPT} onChange={(e) => pick(e.target.files?.[0])} />
          </Box>
          {tooBig && <Alert severity="error">{t('documents.tooBig', { max: formatBytes(MAX_UPLOAD_BYTES) })}</Alert>}
          <TextField select label={t('documents.typeLabel')} value={type} onChange={(e) => setType(e.target.value as DocumentType)}>
            {DOCUMENT_TYPES.map((x) => <MenuItem key={x} value={x}>{t(`documents.type.${x}`)}</MenuItem>)}
          </TextField>
          <TextField label={t('documents.title')} value={title} onChange={(e) => setTitle(e.target.value)} />
          <TextField slotProps={{ inputLabel: { shrink: true } }} type="date" label={t('documents.takenOn')} value={takenOn} onChange={(e) => setTakenOn(e.target.value)} />
          <TextField label={t('documents.description')} value={description} onChange={(e) => setDescription(e.target.value)} multiline minRows={2} />
          {m.isPending && <LinearProgress variant={progress > 0 && progress < 100 ? 'determinate' : 'indeterminate'} value={progress} />}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button onClick={onClose} disabled={m.isPending} loading={m.isPending}>{t('common.cancel')}</Button>
        <Button variant="contained" onClick={() => m.mutate()} disabled={!file || tooBig || m.isPending} loading={m.isPending}>{t('documents.uploadShort')}</Button>
      </DialogActions>
    </Dialog>
  );
}
