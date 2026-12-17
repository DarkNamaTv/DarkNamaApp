import { test } from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { readFileSync } from "node:fs";

test("sync nonce migration is additive and preserves existing device rows", () => {
  const db = new DatabaseSync(":memory:");
  try {
    db.exec(readFileSync(new URL("../migrations/0001_init.sql", import.meta.url), "utf8"));
    db.exec("INSERT INTO users (id, created_at) VALUES ('user-1', 1)");
    db.exec("INSERT INTO devices (user_id, id, created_at, last_op_seq) VALUES ('user-1', 'device-1', 1, 7)");

    db.exec(readFileSync(new URL("../migrations/0002_sync_request_nonce.sql", import.meta.url), "utf8"));

    const device = db.prepare("SELECT user_id, id, last_op_seq, sync_nonce FROM devices WHERE id='device-1'").get() as {
      user_id: string; id: string; last_op_seq: number; sync_nonce: string | null;
    };
    const columns = db.prepare("PRAGMA table_info(devices)").all() as { name: string }[];
    assert.equal(device.user_id, "user-1");
    assert.equal(device.id, "device-1");
    assert.equal(device.last_op_seq, 7);
    assert.equal(device.sync_nonce, null);
    assert.equal(columns.some((column) => column.name === "sync_nonce"), true);
  } finally {
    db.close();
  }
});
