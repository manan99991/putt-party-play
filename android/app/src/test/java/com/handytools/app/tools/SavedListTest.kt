package com.handytools.app.tools

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** One entry that can't be read never empties a saved list, and no save ever loses it. */
class SavedListTest {
    @get:Rule val dir = TemporaryFolder()
    private fun one(o: JSONObject) = o.getString("id") to o.getInt("n")
    private fun list(vararg p: Pair<String, Int>) = JSONArray().apply { p.forEach { put(JSONObject().put("id", it.first).put("n", it.second)) } }

    @Test fun aBadEntryHidesNothingAndIsCarriedAlong() {
        val f = File(dir.root, "a.json").apply { writeText("""[{"id":"x","n":1},{"id":"odd","n":"many"},7,{"id":"y","n":2}]""") }
        assertEquals(listOf("x" to 1, "y" to 2), SavedList.read(f, this::one))
        // The list is changed and saved three times: x goes, z comes. The two that can't be read are still in the file.
        repeat(3) { assertTrue(SavedList.write(f, list("z" to 3, "y" to 2), this::one)) }
        assertEquals(listOf("z" to 3, "y" to 2), SavedList.read(f, this::one))
        val raw = JSONArray(f.readText()); assertEquals(4, raw.length()); assertEquals("many", raw.getJSONObject(2).getString("n")); assertEquals(7, raw.getInt(3))
        assertEquals("nothing half written is left", listOf("a.json"), dir.root.list()!!.filterNot { it.endsWith(".prev1") || it.endsWith(".prev2") })
        assertTrue("the copy before the last change is kept (diary-recover)", java.io.File(dir.root, "a.json.prev1").exists())
    }
    @Test fun aFileThatCantBeReadAtAllIsPutAside() {
        val f = File(dir.root, "b.json").apply { writeText("""[{"id":"x","n":1},{"id":"y",""") }        // the phone died halfway through a save, in an older version
        assertEquals(emptyList<Pair<String, Int>>(), SavedList.read(f, this::one))
        assertTrue(SavedList.write(f, list("z" to 3), this::one)); assertEquals(listOf("z" to 3), SavedList.read(f, this::one))
        val kept = dir.root.listFiles()!!.single { ".unread-" in it.name }; assertTrue(kept.readText().contains("\"x\""))
        for (i in 1..9) { f.writeText("broken $i"); Thread.sleep(2); SavedList.write(f, list(), this::one) }
        assertEquals("the newest five", 5, dir.root.listFiles()!!.count { ".unread-" in it.name })
    }
    @Test fun aNewOrEmptyListIsFine() {
        val f = File(File(dir.root, "new"), "c.json"); assertEquals(emptyList<Pair<String, Int>>(), SavedList.read(f, this::one))
        assertTrue(SavedList.write(f, list("a" to 1), this::one)); assertTrue(SavedList.write(f, list(), this::one)); assertEquals("[]", f.readText())
        assertEquals(1, SavedList.keeping(null, list("a" to 1), this::one).length()); assertEquals(1, SavedList.keeping("nonsense", list("a" to 1), this::one).length())
    }
    @Test fun aKeyStoreThatIsBusyIsNotAWrongKey() {
        assertTrue(Keys.onlyForNow(java.security.KeyStoreException("Keystore busy"))); assertTrue(Keys.onlyForNow(java.security.ProviderException("Failed to talk to the key store")))
        assertTrue(Keys.onlyForNow(javax.crypto.IllegalBlockSizeException().apply { initCause(java.security.KeyStoreException("System error")) }))
        assertFalse("made on another phone", Keys.onlyForNow(javax.crypto.AEADBadTagException()))
        assertFalse(Keys.onlyForNow(javax.crypto.IllegalBlockSizeException().apply { initCause(java.security.KeyStoreException("Signature/MAC verification failed")) }))
        assertFalse("a damaged file", Keys.onlyForNow(IllegalArgumentException("12 > 3")))
    }
}
