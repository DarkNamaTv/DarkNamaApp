package com.magickamy.liquid.core.sync

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MergeVectorsTest {
    private fun rec(o: JSONObject?): SyncRecord? {
        if (o == null || o.isNull("hlc")) return null
        val payload = if (o.isNull("payload")) null else o.getString("payload")
        return SyncRecord(Hlc.parse(o.getString("hlc"))!!, o.getBoolean("deleted"), payload)
    }

    private fun cases(): JSONArray {
        val text = javaClass.classLoader!!.getResourceAsStream("sync-merge-vectors.json")!!
            .bufferedReader().readText()
        return JSONObject(text).getJSONArray("cases")
    }

    @Test
    fun vectorsProduceExpectedRecords() {
        val all = cases()
        assertEquals(true, all.length() > 20)
        for (i in 0 until all.length()) {
            val c = all.getJSONObject(i)
            val policy = ConflictPolicy.valueOf(c.getString("policy"))
            val got = Merge.merge(policy, rec(c.optJSONObject("local")), rec(c.getJSONObject("incoming"))!!)
            assertEquals(c.getString("name"), rec(c.getJSONObject("expected")), got)
        }
    }

    @Test
    fun mergeIsCommutativeAndIdempotent() {
        val all = cases()
        for (i in 0 until all.length()) {
            val c = all.getJSONObject(i)
            val policy = ConflictPolicy.valueOf(c.getString("policy"))
            val a = rec(c.getJSONObject("local"))!!
            val b = rec(c.getJSONObject("incoming"))!!
            val ab = Merge.merge(policy, a, b)
            val ba = Merge.merge(policy, b, a)
            assertEquals(c.getString("name") + " commutative", ab, ba)
            assertEquals(c.getString("name") + " idempotent", ab, Merge.merge(policy, ab, b))
        }
    }

    @Test
    fun registryCoversProposalKinds() {
        assertEquals(ConflictPolicy.PROGRESS, KindRegistry.policyFor("video", "progress"))
        assertEquals(ConflictPolicy.ADD_WINS, KindRegistry.policyFor("podcast", "subscription"))
        assertEquals(ConflictPolicy.APPEND_ONLY, KindRegistry.policyFor("podcast", "listen_event"))
        assertNull(KindRegistry.policyFor("video", "nope"))
        assertNotNull(KindRegistry.policyFor("prefs", "setting"))
    }
}
