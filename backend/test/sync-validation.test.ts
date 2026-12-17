import { test } from "node:test";
import assert from "node:assert/strict";
import { validateSyncOps } from "../src/sync.ts";

const op = (op_seq: number, patch: Record<string, unknown> = {}) => ({
  op_seq,
  module: "video",
  kind: "favorite",
  entity_id: "movie:42",
  hlc: "1750000000000-0000-device-a",
  deleted: false,
  payload_version: 1,
  payload: "{\"id\":42}",
  ...patch,
});

test("sync validation stops after rejection so later operations cannot acknowledge the rejected sequence", () => {
  const result = validateSyncOps([
    op(11),
    op(12, { hlc: "9999999999999-0000-device-a" }),
    op(13),
  ], 10, 1_750_000_000_000, "device-a");

  assert.deepEqual(result.ops.map((item) => item.op_seq), [11]);
  assert.deepEqual(result.applied, [11]);
  assert.deepEqual(result.rejected, [{ op_seq: 12, reason: "clock_skew" }]);
  assert.equal(result.lastSequence, 11);
});

test("sync validation rejects duplicate operation sequences and malformed payloads", () => {
  const duplicate = validateSyncOps([op(4), op(4, { payload: "{\"id\":99}" })], 3, 1_750_000_000_000, "device-a");
  assert.deepEqual(duplicate.ops.map((item) => item.op_seq), [4]);
  assert.deepEqual(duplicate.applied, [4]);
  assert.deepEqual(duplicate.rejected, [{ op_seq: 4, reason: "duplicate_op" }]);

  const invalid = validateSyncOps([op(5, { payload: { unsafe: true } })], 4, 1_750_000_000_000, "device-a");
  assert.deepEqual(invalid.ops, []);
  assert.deepEqual(invalid.rejected, [{ op_seq: 5, reason: "bad_op" }]);
  assert.equal(invalid.lastSequence, 4);
});

test("out-of-order delivery cannot skip a missing operation sequence", () => {
  const result = validateSyncOps([op(8)], 6, 1_750_000_000_000, "device-a");
  assert.deepEqual(result.ops, []);
  assert.deepEqual(result.applied, []);
  assert.deepEqual(result.rejected, [{ op_seq: 8, reason: "sequence_gap" }]);
  assert.equal(result.lastSequence, 6);

  const reorderedBatch = validateSyncOps([op(8), op(7)], 6, 1_750_000_000_000, "device-a");
  assert.deepEqual(reorderedBatch.ops.map((item) => item.op_seq), [7, 8]);
  assert.deepEqual(reorderedBatch.rejected, []);
  assert.equal(reorderedBatch.lastSequence, 8);
});

test("sync validation binds HLC identity to the authenticated device", () => {
  const result = validateSyncOps([op(1, { hlc: "1750000000000-0000-device-b" })], 0, 1_750_000_000_000, "device-a");
  assert.deepEqual(result.rejected, [{ op_seq: 1, reason: "device_mismatch" }]);
  assert.deepEqual(result.ops, []);
});
