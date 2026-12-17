import type { TFunction } from 'i18next';
import type { PublicEntry } from './receptionApi';

/**
 * Waiting-room announcements: a short chime, then the number spoken in the screen's language.
 * Browsers only allow sound after someone has clicked or tapped the page once, so screens call unlockSound()
 * from a click first.
 */
let audio: AudioContext | null = null;

export function speechAvailable(): boolean {
  return typeof window !== 'undefined' && 'speechSynthesis' in window;
}

/** Call from a click/tap. Returns true when sound can play. */
export function unlockSound(): boolean {
  try {
    const Ctx = window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (Ctx) {
      audio = audio ?? new Ctx();
      void audio.resume();
    }
    if (speechAvailable()) {
      // An empty utterance inside the click "unlocks" speech in Chrome, Edge and Safari.
      const u = new SpeechSynthesisUtterance(' ');
      u.volume = 0;
      window.speechSynthesis.speak(u);
    }
    return true;
  } catch {
    return false;
  }
}

function chime(): Promise<void> {
  return new Promise((resolve) => {
    if (!audio || audio.state !== 'running') { resolve(); return; }
    const now = audio.currentTime;
    [880, 660].forEach((freq, i) => {
      const o = audio!.createOscillator();
      const g = audio!.createGain();
      o.frequency.value = freq;
      g.gain.setValueAtTime(0.0001, now + i * 0.35);
      g.gain.exponentialRampToValueAtTime(0.4, now + i * 0.35 + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, now + i * 0.35 + 0.33);
      o.connect(g).connect(audio!.destination);
      o.start(now + i * 0.35);
      o.stop(now + i * 0.35 + 0.35);
    });
    setTimeout(resolve, 800);
  });
}

/** The best installed voice for the language (e.g. an Arabic voice for "ar"), if any. */
export function voiceFor(lang: string): SpeechSynthesisVoice | undefined {
  if (!speechAvailable()) return undefined;
  const voices = window.speechSynthesis.getVoices();
  const base = lang.slice(0, 2).toLowerCase();
  return voices.find((v) => v.lang.toLowerCase() === (base === 'ar' ? 'ar-eg' : 'en-gb'))
    ?? voices.find((v) => v.lang.toLowerCase().startsWith(base));
}

/** Queued: announcements made close together are spoken one after the other, not cut off. */
let queue: Promise<void> = Promise.resolve();

export function announce(text: string, lang: string, times = 2): Promise<void> {
  queue = queue.then(async () => {
    await chime();
    if (!speechAvailable()) return;
    for (let i = 0; i < times; i++) {
      await new Promise<void>((resolve) => {
        const u = new SpeechSynthesisUtterance(text);
        u.lang = lang.startsWith('ar') ? 'ar-EG' : 'en-GB';
        const v = voiceFor(lang);
        if (v) u.voice = v;
        u.rate = 0.9;
        u.onend = () => resolve();
        u.onerror = () => resolve();
        window.speechSynthesis.speak(u);
        setTimeout(resolve, 12_000); // never get stuck if the browser drops the end event
      });
    }
  });
  return queue;
}

/** What is spoken for one call: the number (and room or doctor) in the screen's language. */
export function announcementText(t: TFunction, e: PublicEntry): string {
  if (e.room) return t('tv.announceRoom', { number: e.number, room: e.room });
  if (e.doctorName) return t('tv.announceDoctor', { number: e.number, doctor: e.doctorName });
  return t('tv.announceNumber', { number: e.number });
}
