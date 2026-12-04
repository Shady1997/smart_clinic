/**
 * Saves downloaded bytes as a file in a way that works on phones too.
 * - Phones (Android/iOS): opens the share sheet ("Save to Files", Drive, WhatsApp…) when the browser supports sharing files.
 * - Everywhere else (or if sharing isn't allowed): a download link with a generic binary type, so mobile browsers save the
 *   file instead of trying to display it (which showed a black page for JSON on mobile Chrome/Safari).
 */
export async function saveFile(data: Blob, fileName: string): Promise<void> {
  const mime = data.type && data.type !== 'application/octet-stream' ? data.type : guessType(fileName);
  if (isTouchDevice() && typeof navigator.canShare === 'function' && typeof File === 'function') {
    try {
      const file = new File([data], fileName, { type: mime });
      if (navigator.canShare({ files: [file] })) {
        await navigator.share({ files: [file], title: fileName });
        return;
      }
    } catch (e) {
      if (e instanceof DOMException && e.name === 'AbortError') return; // user closed the share sheet
      // NotAllowedError / unsupported type → fall back to a normal download below
    }
  }
  const url = URL.createObjectURL(new Blob([data], { type: 'application/octet-stream' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  a.rel = 'noopener';
  a.style.display = 'none';
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60_000); // mobile browsers may start reading the blob late
}

function isTouchDevice(): boolean {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia('(pointer: coarse)').matches;
}

function guessType(name: string): string {
  const ext = name.split('.').pop()?.toLowerCase();
  return ({ json: 'application/json', pdf: 'application/pdf', png: 'image/png', jpg: 'image/jpeg', jpeg: 'image/jpeg' } as Record<string, string>)[ext ?? ''] ?? 'application/octet-stream';
}
