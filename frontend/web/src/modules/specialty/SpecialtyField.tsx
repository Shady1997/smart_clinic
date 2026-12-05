import { Autocomplete, Chip, TextField } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { SPECIALTIES } from './specialties';

interface SingleProps {
  label: string;
  value: string;
  onChange: (code: string) => void;
  /** Text for "no specialty" (e.g. "All specialties"); when given, the field can be cleared. */
  emptyLabel?: string;
  helperText?: string;
  required?: boolean;
}

/** Searchable specialty picker (type in Arabic or English). */
export function SpecialtyField({ label, value, onChange, emptyLabel, helperText, required }: SingleProps) {
  const { t } = useTranslation();
  return (
    <Autocomplete
      options={[...SPECIALTIES] as string[]}
      value={value || null}
      onChange={(_, v) => onChange(v ?? '')}
      getOptionLabel={(code) => t(`specialties.${code}`, { defaultValue: code })}
      disableClearable={!emptyLabel}
      autoHighlight
      renderInput={(params) => (
        <TextField {...params} label={label} required={required} helperText={helperText}
          placeholder={emptyLabel ?? t('specialtyPicker.placeholder')} />
      )}
    />
  );
}

interface MultiProps { label: string; value: string[]; onChange: (codes: string[]) => void; helperText?: string; max?: number }

export function SpecialtyMultiField({ label, value, onChange, helperText, max = 10 }: MultiProps) {
  const { t } = useTranslation();
  return (
    <Autocomplete
      multiple
      options={[...SPECIALTIES] as string[]}
      value={value}
      onChange={(_, v) => onChange(v.slice(0, max))}
      getOptionLabel={(code) => t(`specialties.${code}`, { defaultValue: code })}
      renderValue={(selected, getItemProps) => selected.map((code, index) => {
        const { key, ...rest } = getItemProps({ index });
        return <Chip key={key} size="small" label={t(`specialties.${code}`, { defaultValue: code })} {...rest} />;
      })}
      renderInput={(params) => <TextField {...params} label={label} helperText={helperText} placeholder={t('specialtyPicker.placeholder')} />}
    />
  );
}
