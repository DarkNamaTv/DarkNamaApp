import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { merge, type Policy } from "../src/merge.ts";

const vectors = JSON.parse(readFileSync(new URL("../../app/src/test/resources/sync-merge-vectors.json", import.meta.url), "utf8"));

test("shared merge vectors match the Kotlin client", () => {
  assert.ok(vectors.cases.length > 20);
  for (const c of vectors.cases) {
    assert.deepEqual(merge(c.policy as Policy, c.local, c.incoming), c.expected, c.name);
  }
});

test("merge is commutative and idempotent", () => {
  for (const c of vectors.cases) {
    const ab = merge(c.policy, c.local, c.incoming);
    assert.deepEqual(ab, merge(c.policy, c.incoming, c.local), c.name);
    assert.deepEqual(ab, merge(c.policy, ab, c.incoming), c.name);
  }
});
