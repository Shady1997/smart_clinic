import { createTheme, type PaletteMode } from '@mui/material/styles';
import { tokens } from './tokens';

export function buildTheme(direction: 'rtl' | 'ltr', mode: PaletteMode) {
  const c = mode === 'dark' ? { ...tokens.color, ...tokens.dark } : tokens.color;
  return createTheme({
    direction,
    palette: {
      mode,
      primary: { main: c.primary, dark: c.primaryDeep, light: tokens.color.primaryLight, contrastText: '#FFFFFF' },
      secondary: { main: tokens.color.accent, contrastText: '#FFFFFF' },
      info: { main: tokens.color.accent },
      error: { main: tokens.color.danger },
      warning: { main: tokens.color.warning },
      success: { main: tokens.color.success },
      background: { default: c.surface, paper: c.paper },
      text: { primary: c.ink, secondary: c.inkMuted },
      divider: c.line,
    },
    shape: { borderRadius: tokens.radius.control },
    shadows: createTheme().shadows.map((sh, i) => (i === 1 ? '0 2px 10px rgba(23, 105, 224, 0.08)' : sh)) as ReturnType<typeof createTheme>['shadows'],
    typography: {
      fontFamily: tokens.font,
      // Modular scale (1.2) — Arabic needs slightly more line height than Latin.
      h1: { fontSize: '2.074rem', fontWeight: 600, lineHeight: 1.3 },
      h2: { fontSize: '1.728rem', fontWeight: 600, lineHeight: 1.35 },
      h3: { fontSize: '1.44rem', fontWeight: 600, lineHeight: 1.4 },
      h4: { fontSize: '1.2rem', fontWeight: 600, lineHeight: 1.45 },
      body1: { fontSize: '1rem', lineHeight: 1.7 },
      body2: { fontSize: '0.875rem', lineHeight: 1.65 },
      button: { textTransform: 'none', fontWeight: 600 },
    },
    components: {
      MuiButton: {
        defaultProps: { disableElevation: true },
        styleOverrides: { root: { borderRadius: 10 } },
        variants: mode === 'light' ? [{
          props: { variant: 'contained', color: 'primary' },
          style: { backgroundImage: `linear-gradient(135deg, ${tokens.color.primaryLight} -40%, ${c.primary} 60%)` },
        }] : [],
      },
      MuiChip: { styleOverrides: { root: { borderRadius: 8 } } },
      MuiPaper: {
        defaultProps: { elevation: 0 },
        styleOverrides: { root: { backgroundImage: 'none' } },
      },
      MuiCard: {
        styleOverrides: { root: { border: `1px solid ${c.line}`, borderRadius: tokens.radius.panel, boxShadow: mode === 'light' ? '0 2px 12px rgba(23, 105, 224, 0.06)' : 'none' } },
      },
      MuiTextField: { defaultProps: { fullWidth: true, size: 'small' } },
      MuiTableCell: { styleOverrides: { head: { fontWeight: 600, color: c.inkMuted } } },
      MuiCssBaseline: {
        styleOverrides: {
          ':focus-visible': { outline: `2px solid ${c.primary}`, outlineOffset: 2 },
          '@media (prefers-reduced-motion: reduce)': {
            '*': { transitionDuration: '0.01ms !important', animationDuration: '0.01ms !important' },
          },
        },
      },
    },
  });
}
