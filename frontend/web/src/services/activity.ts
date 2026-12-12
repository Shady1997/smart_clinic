/**
 * App-wide activity: how many saves are running, and errors no screen has shown yet.
 * Feeds the loading bar at the top of the page and the error message at the bottom (GlobalFeedback).
 */
type Listener = () => void;

let saving = 0;
const activityListeners = new Set<Listener>();
export const savingCount = () => saving;
export function subscribeSaving(fn: Listener) { activityListeners.add(fn); return () => { activityListeners.delete(fn); }; }
export function beginSave() { saving += 1; activityListeners.forEach((f) => f()); }
export function endSave() { saving = Math.max(0, saving - 1); activityListeners.forEach((f) => f()); }

/** Errors already on screen in an ErrorAlert; those don't need the global message. */
const shown = new WeakSet<object>();
export function markErrorShown(err: unknown) { if (err && typeof err === 'object') shown.add(err); }

const errorListeners = new Set<(err: unknown) => void>();
export function onUnshownError(fn: (err: unknown) => void) { errorListeners.add(fn); return () => { errorListeners.delete(fn); }; }

/** Report a failed request; if no screen shows it within a moment, the global message does. */
export function reportError(err: unknown) {
  window.setTimeout(() => {
    if (err && typeof err === 'object' && shown.has(err)) return;
    errorListeners.forEach((f) => f(err));
  }, 400);
}
