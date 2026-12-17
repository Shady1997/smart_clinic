/**
 * Active workspace selection. This is only a UI preference — the server re-checks membership on every call.
 * It is remembered per account, so signing in as someone else in the same browser never sends the previous
 * person's organization or clinic.
 */
const KEY = 'sc.workspace';

export interface WorkspaceSelection { organizationId: string; clinicId?: string }
interface Stored extends WorkspaceSelection { userId?: string }

let stored: Stored | null = read();
let userId: string | null = null;
const listeners = new Set<() => void>();

function read(): Stored | null {
  try {
    const raw = localStorage.getItem(KEY);
    return raw ? (JSON.parse(raw) as Stored) : null;
  } catch {
    return null;
  }
}

function write(s: Stored | null) {
  stored = s;
  try {
    if (s) localStorage.setItem(KEY, JSON.stringify(s));
    else localStorage.removeItem(KEY);
  } catch {
    /* storage unavailable: keep in memory only */
  }
  listeners.forEach((l) => l());
}

export const workspaceStore = {
  get(): WorkspaceSelection | null {
    if (!stored) return null;
    // Saved by a different account (or by an older version that didn't record the account): don't use it.
    if (userId && stored.userId !== userId) return null;
    return { organizationId: stored.organizationId, clinicId: stored.clinicId };
  },
  set(sel: WorkspaceSelection | null) {
    write(sel ? { ...sel, userId: userId ?? undefined } : null);
  },
  /** Called once the signed-in account is known (and with null on sign-out). */
  setUser(id: string | null) {
    if (id === userId) return;
    userId = id;
    if (id && stored && stored.userId !== id) write(null);
    else listeners.forEach((l) => l());
  },
  subscribe(fn: () => void) {
    listeners.add(fn);
    return () => { listeners.delete(fn); };
  },
};
