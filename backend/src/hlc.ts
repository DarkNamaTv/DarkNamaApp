export type Hlc = { wallMs: number; counter: number; deviceId: string };
export function parseHlc(text: string): Hlc | null {
  const m = /^(\d{13})-(\d{4})-(.+)$/.exec(text);
  if (!m) return null;
  return { wallMs: Number(m[1]), counter: Number(m[2]), deviceId: m[3] };
}
export function cmpHlc(a: Hlc, b: Hlc): number {
  if (a.wallMs !== b.wallMs) return a.wallMs < b.wallMs ? -1 : 1;
  if (a.counter !== b.counter) return a.counter < b.counter ? -1 : 1;
  return a.deviceId < b.deviceId ? -1 : a.deviceId > b.deviceId ? 1 : 0;
}
