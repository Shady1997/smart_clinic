/**
 * Design tokens. One family (IBM Plex Sans Arabic) covers Arabic and Latin so
 * mixed-language clinical text keeps a single rhythm.
 *
 * aiAccent is reserved for AI-generated content only, so doctors can always tell
 * machine suggestions from confirmed clinical data (blueprint 8.3).
 */
export const tokens = {
  // Palette of the Smart Clinic brand artwork: clear medical blue on soft sky-blue surfaces, navy text.
  color: {
    surface: '#EEF5FF',
    paper: '#FFFFFF',
    ink: '#0E2550',
    inkMuted: '#4A5D7E',
    line: '#D5E3F5',
    primary: '#1769E0',
    primaryDeep: '#0D4BB0',
    primaryLight: '#4FB2FF',
    accent: '#22A9F0',
    contextBand: '#0D3F94',
    contextBandEnd: '#1769E0',
    contextInk: '#EAF3FF',
    aiAccent: '#5B4A9E',
    danger: '#B42318',
    warning: '#A15C07',
    success: '#1D7A46',
  },
  dark: {
    surface: '#0A1528',
    paper: '#101F38',
    ink: '#E4EEFC',
    inkMuted: '#9DB2D3',
    line: '#22385C',
    // Mid blue: white button text stays readable (contrast ≥ 4.5) and links stay visible on the dark surface.
    primary: '#3D8FF2',
    primaryDeep: '#1F6FD6',
    contextBand: '#0A2350',
    contextBandEnd: '#123F8A',
    contextInk: '#DCEAFF',
  },
  font: "'IBM Plex Sans Arabic', 'Segoe UI', Tahoma, system-ui, sans-serif",
  radius: { control: 8, panel: 14 },
};
