import { cmpHlc, parseHlc } from "./hlc.ts";

export type Policy = "PROGRESS" | "FIELD_LWW" | "ADD_WINS" | "POSITION" | "APPEND_ONLY";
export type SyncRecord = { hlc: string; deleted: boolean; payload: string | null };

const REGISTRY: Record<string, Policy> = {
  "video/progress": "PROGRESS", "podcast/episode_progress": "PROGRESS",
  "video/watched": "FIELD_LWW", "video/fav_group": "FIELD_LWW", "podcast/episode_state": "FIELD_LWW",
  "podcast/playlist": "FIELD_LWW", "prefs/setting": "FIELD_LWW", "prefs/device_setting": "FIELD_LWW",
  "account/profile": "FIELD_LWW",
  "video/favorite": "ADD_WINS", "video/fav_group_member": "ADD_WINS", "podcast/subscription": "ADD_WINS",
  "podcast/playlist_item": "POSITION", "podcast/queue_item": "POSITION",
  "podcast/listen_event": "APPEND_ONLY",
};
export const policyFor = (module: string, kind: string): Policy | undefined => REGISTRY[`${module}/${kind}`];

/** Mirror of the Kotlin Merge.merge; both are tested against the same vectors. */
export function merge(policy: Policy, local: SyncRecord | null, incoming: SyncRecord): SyncRecord {
  if (!local) return incoming;
  const l = parseHlc(local.hlc)!, i = parseHlc(incoming.hlc)!;
  const c = cmpHlc(i, l);
  switch (policy) {
    case "PROGRESS": case "FIELD_LWW": case "POSITION":
      return c > 0 ? incoming : local;
    case "ADD_WINS":
      if (incoming.deleted !== local.deleted && i.wallMs === l.wallMs && i.deviceId !== l.deviceId) {
        return !incoming.deleted ? incoming : local;
      }
      return c > 0 ? incoming : local;
    case "APPEND_ONLY":
      return c < 0 ? incoming : local;
  }
}
