/**
 * Design tokens. One family (IBM Plex Sans Arabic) covers Arabic and Latin so
 * mixed-language clinical text keeps a single rhythm.
 *
 * aiAccent is reserved for AI-generated content only, so doctors can always tell
 * machine suggestions from confirmed clinical data (blueprint 8.3).
 */
export const tokens = {
  color: {
    surface: '#F2F5F4',
    paper: '#FFFFFF',
    ink: '#14232B',
    inkMuted: '#52636B',
    line: '#D9E1DF',
    primary: '#0B6B66',
    primaryDeep: '#08403F',
    contextBand: '#0D3A40',
    contextInk: '#E6F2F0',
    aiAccent: '#5B4A9E',
    danger: '#B42318',
    warning: '#A15C07',
    success: '#1D7A46',
  },
  dark: {
    surface: '#0E1719',
    paper: '#152225',
    ink: '#E3ECEA',
    inkMuted: '#9DB0B0',
    line: '#27383B',
    primary: '#4FB3AA',
    primaryDeep: '#2E8C84',
    contextBand: '#0A2B30',
    contextInk: '#D4ECE8',
  },
  font: "'IBM Plex Sans Arabic', 'Segoe UI', Tahoma, system-ui, sans-serif",
  radius: { control: 6, panel: 10 },
};
