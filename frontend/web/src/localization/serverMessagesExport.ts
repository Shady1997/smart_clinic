import ar from './ar.json';
import { arServerMessages } from './serverMessages';
import { SERVER_WORDED_CODES } from '@/components/ErrorAlert';

/**
 * The Arabic texts the backend uses for its error messages (backend resource i18n/server-messages-ar.json).
 * Built from the app's own translations so the server and the app always agree.
 */
export function buildServerMessagesAr() {
  const errors = (ar as unknown as { errors: Record<string, string> }).errors;
  const days = (ar as unknown as { schedule: { day: Record<string, string> } }).schedule.day;
  const sorted = <V,>(o: Record<string, V>) => Object.fromEntries(Object.entries(o).sort(([a], [b]) => a.localeCompare(b)));
  return {
    _comment: 'Generated from frontend/web translations — do not edit. Update: cd frontend/web && UPDATE_SERVER_MESSAGES=1 npx vitest run server-messages',
    codes: sorted(errors),
    texts: sorted(arServerMessages),
    values: sorted(days),
    worded: [...SERVER_WORDED_CODES].sort(),
    unexpected: (ar as unknown as { common: { unexpected: string } }).common.unexpected,
  };
}
