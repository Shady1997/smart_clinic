/** Active workspace selection. This is only a UI preference — the server re-checks membership on every call. */
const KEY = 'sc.workspace';

export interface WorkspaceSelection { organizationId: string; clinicId?: string }

let current: WorkspaceSelection | null = read();

function read(): WorkspaceSelection | null {
  try {
    const raw = localStorage.getItem(KEY);
    return raw ? (JSON.parse(raw) as WorkspaceSelection) : null;
  } catch {
    return null;
  }
}

export const workspaceStore = {
  get: () => current,
  set(sel: WorkspaceSelection | null) {
    current = sel;
    try {
      if (sel) localStorage.setItem(KEY, JSON.stringify(sel));
      else localStorage.removeItem(KEY);
    } catch {
      /* storage unavailable: keep in memory only */
    }
  },
};
