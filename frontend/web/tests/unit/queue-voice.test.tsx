import { describe, expect, it, vi, beforeEach } from 'vitest';
import i18n from 'i18next';
import { announce, announcementText, unlockSound } from '@/modules/reception/announce';

describe('waiting-room announcements', () => {
  beforeEach(async () => {
    if (!i18n.isInitialized) await import('@/localization/i18n');
  });

  it('speaks the number and room, the doctor, or just the number', async () => {
    await i18n.changeLanguage('en');
    const t = i18n.t.bind(i18n);
    expect(announcementText(t, { number: 7, room: 'Room 2', estimatedMinutes: 0 })).toBe('Number 7, please go to Room 2');
    expect(announcementText(t, { number: 7, doctorName: 'Dr. Mona', estimatedMinutes: 0 })).toBe('Number 7, please go to Dr. Mona');
    expect(announcementText(t, { number: 7, estimatedMinutes: 0 })).toBe('Number 7, please');
    await i18n.changeLanguage('ar');
    expect(announcementText(i18n.t.bind(i18n), { number: 12, room: 'غرفة 3', estimatedMinutes: 0 })).toBe('الرقم 12، تفضل إلى غرفة 3');
  });

  it('uses speech synthesis in the screen language, twice', async () => {
    const spoken: { text: string; lang: string }[] = [];
    class Utterance { text: string; lang = ''; voice: unknown; rate = 1; volume = 1; onend?: () => void; onerror?: () => void; constructor(t: string) { this.text = t; } }
    vi.stubGlobal('SpeechSynthesisUtterance', Utterance);
    vi.stubGlobal('speechSynthesis', {
      getVoices: () => [],
      speak: (u: Utterance) => { spoken.push({ text: u.text, lang: u.lang }); setTimeout(() => u.onend?.(), 0); },
    });
    unlockSound();
    await announce('الرقم 5', 'ar');
    const real = spoken.filter((s) => s.text.trim());
    expect(real).toHaveLength(2);
    expect(real[0].lang).toBe('ar-EG');
    vi.unstubAllGlobals();
  });
});
