import { useState } from 'react';
import { useParams } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, FormControlLabel, FormGroup, MenuItem, Radio, RadioGroup, Stack, TextField, Typography,
} from '@mui/material';
import { useMutation, useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { ErrorAlert } from '@/components/ErrorAlert';
import { FullPageSpinner } from '@/components/FullPageSpinner';
import { LanguageToggle } from '@/components/LanguageToggle';
import { fieldLabel, intakeApi, type IntakeField } from './intakeApi';

/** What the patient opens from the link: the clinic's questions on the phone, in Arabic or English. No sign-in. */
export function PublicIntakePage() {
  const { token = '' } = useParams();
  const { t, i18n } = useTranslation();
  const q = useQuery({ queryKey: ['public-intake', token], queryFn: () => intakeApi.open(token), retry: false });
  const [answers, setAnswers] = useState<Record<string, unknown>>({});
  const submit = useMutation({ mutationFn: () => intakeApi.submit(token, answers) });
  if (q.isLoading) return <FullPageSpinner />;
  const set = (k: string, v: unknown) => setAnswers({ ...answers, [k]: v });
  const input = (f: IntakeField) => {
    const v = answers[f.key];
    const label = fieldLabel(f, i18n.language) + (f.required ? ' *' : '');
    switch (f.type) {
      case 'LONG_TEXT': return <TextField label={label} multiline minRows={3} value={(v as string) ?? ''} onChange={(e) => set(f.key, e.target.value)} />;
      case 'NUMBER': return <TextField label={label} value={(v as string) ?? ''} onChange={(e) => set(f.key, e.target.value)} slotProps={{ htmlInput: { inputMode: 'decimal' } }} />;
      case 'DATE': return <TextField label={label} type="date" value={(v as string) ?? ''} onChange={(e) => set(f.key, e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />;
      case 'YES_NO': return (
        <Box><Typography>{label}</Typography>
          <RadioGroup row value={v === undefined ? '' : String(v)} onChange={(e) => set(f.key, e.target.value === 'true')}>
            <FormControlLabel value="true" control={<Radio />} label={t('common.yes')} />
            <FormControlLabel value="false" control={<Radio />} label={t('common.no')} />
          </RadioGroup></Box>);
      case 'CHOICE': return <TextField select label={label} value={(v as string) ?? ''} onChange={(e) => set(f.key, e.target.value)}>{f.options.map((o) => <MenuItem key={o} value={o}>{o}</MenuItem>)}</TextField>;
      case 'MULTI_CHOICE': return (
        <Box><Typography>{label}</Typography>
          <FormGroup>{f.options.map((o) => {
            const list = (v as string[]) ?? [];
            return <FormControlLabel key={o} label={o} control={<Checkbox checked={list.includes(o)} onChange={(e) => set(f.key, e.target.checked ? [...list, o] : list.filter((x) => x !== o))} />} />;
          })}</FormGroup></Box>);
      case 'CONSENT': return <FormControlLabel control={<Checkbox checked={v === true} onChange={(e) => set(f.key, e.target.checked)} />} label={label} />;
      default: return <TextField label={label} value={(v as string) ?? ''} onChange={(e) => set(f.key, e.target.value)} />;
    }
  };
  return (
    <Box sx={{ maxWidth: 640, mx: 'auto', px: 2, py: 4 }}>
      <Box sx={{ display: 'flex', justifyContent: 'flex-end' }}><LanguageToggle color="primary" /></Box>
      {q.error && <ErrorAlert error={q.error} />}
      {q.data && (
        <Card><CardContent>
          <Typography variant="h3" component="h1">{q.data.clinicName}</Typography>
          <Typography color="text.secondary" sx={{ mb: 2 }}>{q.data.formName}</Typography>
          {submit.isSuccess || q.data.submitted ? (
            <Alert severity="success">{t('intake.thanks')}</Alert>
          ) : (
            <Stack spacing={2.5} component="form" onSubmit={(e) => { e.preventDefault(); submit.mutate(); }}>
              {q.data.patientFirstName && <Typography>{t('intake.hello', { name: q.data.patientFirstName })}</Typography>}
              {q.data.fields.map((f) => <Box key={f.key}>{input(f)}</Box>)}
              <ErrorAlert error={submit.error} />
              <Button type="submit" variant="contained" size="large" loading={submit.isPending}>{t('intake.submit')}</Button>
              <Typography variant="body2" color="text.secondary">{t('intake.privacy')}</Typography>
            </Stack>
          )}
        </CardContent></Card>
      )}
    </Box>
  );
}
