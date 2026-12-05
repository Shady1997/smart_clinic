import { useRef, useState } from 'react';
import { Autocomplete, Avatar, Box, Button, Chip, Stack, TextField, Typography } from '@mui/material';
import PhotoCameraOutlined from '@mui/icons-material/PhotoCameraOutlined';
import DeleteOutline from '@mui/icons-material/DeleteOutlined';
import { useTranslation } from 'react-i18next';
import { MAX_PHOTO_BYTES, PHOTO_TYPES } from './profilesApi';

/** A list typed as chips: type an item and press Enter. Suggestions are optional. */
export function ListField({ label, value, onChange, helperText, suggestions = [], max = 30 }: {
  label: string; value: string[]; onChange: (v: string[]) => void; helperText?: string; suggestions?: string[]; max?: number;
}) {
  const { t } = useTranslation();
  return (
    <Autocomplete
      multiple freeSolo autoSelect
      options={suggestions}
      value={value}
      onChange={(_, v) => onChange(v.map((x) => x.trim()).filter(Boolean).filter((x, i, a) => a.indexOf(x) === i).slice(0, max))}
      renderValue={(selected, getItemProps) => selected.map((x, index) => {
        const { key, ...rest } = getItemProps({ index });
        return <Chip key={key} size="small" label={x} {...rest} />;
      })}
      renderInput={(params) => <TextField {...params} label={label} helperText={helperText ?? t('profiles.listHint')} />}
    />
  );
}

/** Optional photo: shows the current one, lets the user choose another (JPG/PNG/WebP, up to 2 MB) or remove it. */
export function PhotoPicker({ label, url, round, busy, onPick, onRemove, fallback }: {
  label: string; url?: string; round?: boolean; busy?: boolean; fallback?: string;
  onPick: (file: File) => void; onRemove: () => void;
}) {
  const { t } = useTranslation();
  const input = useRef<HTMLInputElement>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const choose = (f: File | undefined) => {
    if (!f) return;
    if (!PHOTO_TYPES.split(',').includes(f.type)) { setProblem(t('profiles.photoType')); return; }
    if (f.size > MAX_PHOTO_BYTES) { setProblem(t('profiles.photoSize')); return; }
    setProblem(null);
    onPick(f);
  };
  return (
    <Box sx={{ display: 'flex', gap: 2, alignItems: 'center' }}>
      <Avatar src={url} variant={round ? 'circular' : 'rounded'} sx={{ width: 88, height: 88, bgcolor: 'action.hover', color: 'text.secondary', fontSize: 32 }}>
        {fallback ?? <PhotoCameraOutlined />}
      </Avatar>
      <Stack spacing={0.75}>
        <Typography variant="subtitle2">{label} <Typography component="span" variant="body2" color="text.secondary">({t('common.optional')})</Typography></Typography>
        <Stack direction="row" spacing={1}>
          <Button size="small" variant="outlined" startIcon={<PhotoCameraOutlined />} disabled={busy} onClick={() => input.current?.click()}>
            {url ? t('profiles.changePhoto') : t('profiles.addPhoto')}
          </Button>
          {url && <Button size="small" color="error" startIcon={<DeleteOutline />} disabled={busy} onClick={onRemove}>{t('profiles.removePhoto')}</Button>}
        </Stack>
        <Typography variant="caption" color={problem ? 'error' : 'text.secondary'}>{problem ?? t('profiles.photoRules')}</Typography>
        <input ref={input} type="file" accept={PHOTO_TYPES} hidden aria-label={label}
          onChange={(e) => { choose(e.target.files?.[0]); e.target.value = ''; }} />
      </Stack>
    </Box>
  );
}

/** Published / not published / unpublished changes. */
export function PublishState({ published, changed }: { published: boolean; changed: boolean }) {
  const { t } = useTranslation();
  if (!published) return <Chip color="default" label={t('profiles.notPublished')} />;
  if (changed) return <Chip color="warning" label={t('profiles.unpublishedChanges')} />;
  return <Chip color="success" label={t('profiles.published')} />;
}
