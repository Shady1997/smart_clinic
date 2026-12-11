import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { IconButton, ListItemIcon, ListItemText, Menu, MenuItem, Tooltip, useMediaQuery } from '@mui/material';
import LightModeOutlined from '@mui/icons-material/LightModeOutlined';
import DarkModeOutlined from '@mui/icons-material/DarkModeOutlined';
import SettingsBrightnessOutlined from '@mui/icons-material/SettingsBrightnessOutlined';
import Check from '@mui/icons-material/Check';
import { useTranslation } from 'react-i18next';

export type ThemePreference = 'system' | 'light' | 'dark';
const KEY = 'sc.themeMode';

interface Value { preference: ThemePreference; mode: 'light' | 'dark'; setPreference: (p: ThemePreference) => void }
const Ctx = createContext<Value>({ preference: 'system', mode: 'light', setPreference: () => undefined });

function stored(): ThemePreference {
  try {
    const v = localStorage.getItem(KEY);
    return v === 'light' || v === 'dark' ? v : 'system';
  } catch {
    return 'system';
  }
}

/** Light, dark, or follow the device ("system", the default). The choice is remembered on this device. */
export function ThemeModeProvider({ children }: { children: ReactNode }) {
  const systemDark = useMediaQuery('(prefers-color-scheme: dark)', { noSsr: true });
  const [preference, setPref] = useState<ThemePreference>(stored);
  const mode = preference === 'system' ? (systemDark ? 'dark' : 'light') : preference;
  useEffect(() => {
    document.documentElement.style.colorScheme = mode;
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content', mode === 'dark' ? '#0A1528' : '#1769E0');
  }, [mode]);
  const value = useMemo<Value>(() => ({
    preference, mode,
    setPreference: (p) => { setPref(p); try { localStorage.setItem(KEY, p); } catch { /* private mode */ } },
  }), [preference, mode]);
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}

export const useThemeMode = () => useContext(Ctx);

const ICONS = { light: <LightModeOutlined fontSize="small" />, dark: <DarkModeOutlined fontSize="small" />, system: <SettingsBrightnessOutlined fontSize="small" /> };

/** Button with a small menu: Light · Dark · Same as device. */
export function ThemeModeToggle({ color = 'inherit' }: { color?: 'inherit' | 'primary' }) {
  const { t } = useTranslation();
  const { preference, mode, setPreference } = useThemeMode();
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);
  return (
    <>
      <Tooltip title={t('theme.label')}>
        <IconButton color={color} size="small" aria-label={t('theme.label')} onClick={(e) => setAnchor(e.currentTarget)}>
          {mode === 'dark' ? ICONS.dark : ICONS.light}
        </IconButton>
      </Tooltip>
      <Menu anchorEl={anchor} open={!!anchor} onClose={() => setAnchor(null)}>
        {(['light', 'dark', 'system'] as const).map((p) => (
          <MenuItem key={p} selected={p === preference} onClick={() => { setPreference(p); setAnchor(null); }}>
            <ListItemIcon>{ICONS[p]}</ListItemIcon>
            <ListItemText primary={t(`theme.${p}`)} />
            {p === preference && <Check fontSize="small" color="primary" sx={{ ms: 1 }} />}
          </MenuItem>
        ))}
      </Menu>
    </>
  );
}
