import { Box, Chip, InputAdornment, MenuItem, Stack, TextField, ToggleButton, ToggleButtonGroup, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';
import type { SpecialtyTemplate, TemplateField } from '@/types/api';
import { lt } from './templatesApi';

interface Props {
  template: SpecialtyTemplate;
  values: Record<string, unknown>;
  editing: boolean;
  onChange?: (values: Record<string, unknown>) => void;
  /** "key: message" strings from the server. */
  errors?: string[];
  /** Hint under required fields (defaults to the visit-finalizing wording). */
  requiredHint?: string;
}

/** Renders a template version's sections. Read mode hides empty fields. */
export function SpecialtyFields({ template, values, editing, onChange, errors = [], requiredHint }: Props) {
  const { t, i18n } = useTranslation();
  const lang = i18n.language;
  const set = (key: string, v: unknown) => {
    const next = { ...values };
    if (v === undefined || v === '' || (Array.isArray(v) && v.length === 0)) delete next[key];
    else next[key] = v;
    onChange?.(next);
  };
  const errorFor = (key: string) => errors.find((e) => e.startsWith(`${key}:`))?.slice(key.length + 1).trim();
  const anyValue = Object.keys(values).length > 0;
  if (!editing && !anyValue) return <Typography color="text.secondary">{t('templates.nothingRecorded')}</Typography>;

  return (
    <Stack spacing={2.5}>
      {template.sections.map((s) => {
        const fields = editing ? s.fields : s.fields.filter((f) => values[f.key] !== undefined);
        if (!fields.length) return null;
        return (
          <Box key={s.key}>
            <Typography sx={{ fontWeight: 600, mb: 1.25 }}>{lt(s.title, lang)}</Typography>
            {editing ? (
              <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
                {fields.map((f) => <EditField key={f.key} f={f} value={values[f.key]} lang={lang} error={errorFor(f.key)} requiredHint={requiredHint} onChange={(v) => set(f.key, v)} />)}
              </Box>
            ) : (
              <Box component="dl" sx={{ m: 0, display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'minmax(160px, 30%) 1fr' }, columnGap: 2, rowGap: 0.75 }}>
                {fields.map((f) => (
                  <Box key={f.key} sx={{ display: 'contents' }}>
                    <Typography component="dt" color="text.secondary">{lt(f.label, lang)}</Typography>
                    <Typography component="dd" sx={{ m: 0 }}>{display(f, values[f.key], lang, t)}</Typography>
                  </Box>
                ))}
              </Box>
            )}
          </Box>
        );
      })}
    </Stack>
  );
}

function display(f: TemplateField, v: unknown, lang: string, t: (k: string) => string): React.ReactNode {
  const opt = (x: string) => lt(f.options.find((o) => o.value === x)?.label, lang) || x;
  switch (f.type) {
    case 'SELECT': return opt(String(v));
    case 'MULTISELECT': return (v as string[]).map(opt).join('، ');
    case 'BOOLEAN': return v ? t('common.yes') : t('common.no');
    case 'NUMBER': case 'SCALE': return <bdi dir="ltr">{String(v)}{f.unit ? ` ${f.unit}` : ''}</bdi>;
    default: return <span style={{ whiteSpace: 'pre-wrap' }}>{String(v)}</span>;
  }
}

function EditField({ f, value, lang, error, onChange, requiredHint }: {
  f: TemplateField; value: unknown; lang: string; error?: string; onChange: (v: unknown) => void; requiredHint?: string;
}) {
  const { t } = useTranslation();
  const label = lt(f.label, lang) + (f.required ? ' *' : '');
  const help = error ?? (f.help ? lt(f.help, lang) : f.required ? (requiredHint ?? t('templates.requiredToFinalize')) : undefined);
  const wide = f.type === 'TEXTAREA' || f.type === 'MULTISELECT' || (f.type === 'SCALE' && (f.max ?? 0) - (f.min ?? 0) > 6);
  const sx = wide ? { gridColumn: { md: 'span 2' } } : undefined;
  switch (f.type) {
    case 'TEXT': case 'TEXTAREA':
      return <TextField slotProps={{ htmlInput: { dir: 'auto' } }} sx={sx} label={label} value={(value as string) ?? ''} onChange={(e) => onChange(e.target.value)} error={!!error} helperText={help}
        multiline={f.type === 'TEXTAREA'} minRows={f.type === 'TEXTAREA' ? 2 : undefined} />;
    case 'NUMBER':
      return <TextField slotProps={{ htmlInput: { min: f.min, max: f.max, step: f.step ?? 'any', dir: 'ltr' }, input: f.unit ? { endAdornment: <InputAdornment position="end">{f.unit}</InputAdornment> } : undefined }} sx={sx} type="number" label={label} value={value ?? ''} error={!!error} helperText={help}
        onChange={(e) => onChange(e.target.value === '' ? undefined : Number(e.target.value))}
       
        />;
    case 'DATE':
      return <TextField slotProps={{ inputLabel: { shrink: true } }} sx={sx} type="date" label={label} value={(value as string) ?? ''} error={!!error} helperText={help}
        onChange={(e) => onChange(e.target.value || undefined)} />;
    case 'SELECT':
      return (
        <TextField sx={sx} select label={label} value={(value as string) ?? ''} error={!!error} helperText={help} onChange={(e) => onChange(e.target.value || undefined)}>
          <MenuItem value=""><em>{t('templates.notSet')}</em></MenuItem>
          {f.options.map((o) => <MenuItem key={o.value} value={o.value}>{lt(o.label, lang)}</MenuItem>)}
        </TextField>
      );
    default: {
      // BOOLEAN, SCALE, MULTISELECT: inline controls with a caption
      const picked = (value as string[]) ?? [];
      return (
        <Box sx={sx}>
          <Typography variant="body2" color={error ? 'error' : 'text.secondary'} sx={{ mb: 0.75 }}>{label}</Typography>
          {f.type === 'BOOLEAN' && (
            <ToggleButtonGroup exclusive size="small" value={value === undefined ? null : value ? 'yes' : 'no'}
              onChange={(_, v) => onChange(v === null ? undefined : v === 'yes')}>
              <ToggleButton value="yes">{t('common.yes')}</ToggleButton>
              <ToggleButton value="no">{t('common.no')}</ToggleButton>
            </ToggleButtonGroup>
          )}
          {f.type === 'SCALE' && (
            <ToggleButtonGroup exclusive size="small" value={value ?? null} onChange={(_, v) => onChange(v === null ? undefined : v)}
              sx={{ flexWrap: 'wrap' }} dir="ltr">
              {Array.from({ length: (f.max ?? 10) - (f.min ?? 0) + 1 }, (_, i) => (f.min ?? 0) + i).map((n) => (
                <ToggleButton key={n} value={n} sx={{ minWidth: 40 }}>{n}</ToggleButton>
              ))}
            </ToggleButtonGroup>
          )}
          {f.type === 'MULTISELECT' && (
            <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1 }}>
              {f.options.map((o) => {
                const on = picked.includes(o.value);
                return <Chip key={o.value} label={lt(o.label, lang)} color={on ? 'primary' : 'default'} variant={on ? 'filled' : 'outlined'}
                  onClick={() => onChange(on ? picked.filter((x) => x !== o.value) : [...picked, o.value])} aria-pressed={on} />;
              })}
            </Box>
          )}
          {help && <Typography variant="caption" color={error ? 'error' : 'text.secondary'} sx={{ display: 'block', mt: 0.5 }}>{help}</Typography>}
        </Box>
      );
    }
  }
}
