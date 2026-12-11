import { Fragment } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Alert, Box, Button, Typography } from '@mui/material';
import { useTranslation } from 'react-i18next';
import { LanguageToggle } from '@/components/LanguageToggle';
import { ThemeModeToggle } from '@/theme/ThemeMode';
import privacyEn from '@/legal/privacy.en.md?raw';
import privacyAr from '@/legal/privacy.ar.md?raw';
import termsEn from '@/legal/terms.en.md?raw';
import termsAr from '@/legal/terms.ar.md?raw';

const TEXTS = { privacy: { en: privacyEn, ar: privacyAr }, terms: { en: termsEn, ar: termsAr } };

/** Minimal markdown: "# ", "## ", "- " lists, "> " notices, **bold**, paragraphs. Trusted static text only. */
function render(md: string) {
  const blocks = md.trim().split(/\n\s*\n/);
  const inline = (s: string) => s.split(/(\*\*[^*]+\*\*)/g).map((p, i) => (p.startsWith('**') ? <b key={i}>{p.slice(2, -2)}</b> : <Fragment key={i}>{p}</Fragment>));
  return blocks.map((b, i) => {
    if (b.startsWith('> ')) return <Alert key={i} severity="warning" sx={{ my: 2 }}>{inline(b.slice(2))}</Alert>;
    if (b.startsWith('# ')) return <Typography key={i} variant="h2" component="h1" sx={{ mt: 2, mb: 2 }}>{b.slice(2)}</Typography>;
    if (b.startsWith('## ')) {
      const [head, ...rest] = b.split('\n');
      return (
        <Box key={i} sx={{ mt: 3 }}>
          <Typography variant="h4" component="h2" sx={{ mb: 1 }}>{head.slice(3)}</Typography>
          {rest.length > 0 && render(rest.join('\n'))}
        </Box>
      );
    }
    // A block can mix a paragraph and a list: group consecutive "- " lines into lists, other lines into paragraphs.
    const groups: { list: boolean; lines: string[] }[] = [];
    for (const l of b.split('\n')) {
      const list = l.startsWith('- ');
      const last = groups[groups.length - 1];
      if (last && last.list === list) last.lines.push(list ? l.slice(2) : l);
      else groups.push({ list, lines: [list ? l.slice(2) : l] });
    }
    return (
      <Fragment key={i}>
        {groups.map((g, j) => g.list
          ? <Box key={j} component="ul" sx={{ my: 1, pl: 3 }}>{g.lines.map((l, k) => <li key={k}><Typography component="span">{inline(l)}</Typography></li>)}</Box>
          : <Typography key={j} sx={{ my: 1, lineHeight: 1.8 }}>{inline(g.lines.join(' '))}</Typography>)}
      </Fragment>
    );
  });
}

export function LegalPage({ doc }: { doc: 'privacy' | 'terms' }) {
  const { t, i18n } = useTranslation();
  const text = TEXTS[doc][i18n.language === 'ar' ? 'ar' : 'en'];
  return (
    <Box sx={{ maxWidth: 820, mx: 'auto', px: 2, py: 4 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 1 }}>
        <Button component={RouterLink} to="/">{t('privacy.home')}</Button>
        <Box sx={{ flex: 1 }} />
        <Button component={RouterLink} to={doc === 'privacy' ? '/terms' : '/privacy'}>{doc === 'privacy' ? t('privacy.termsLink') : t('privacy.policyLink')}</Button>
        <ThemeModeToggle color="primary" />
          <LanguageToggle color="primary" />
      </Box>
      {render(text)}
    </Box>
  );
}
