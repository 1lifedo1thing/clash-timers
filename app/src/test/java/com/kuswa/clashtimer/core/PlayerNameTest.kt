package com.kuswa.clashtimer.core

import com.kuswa.clashtimer.core.SampleExports.names
import com.kuswa.clashtimer.core.SampleExports.times
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 1.2: the header name is per account; automatic = online name, else the tag. */
class PlayerNameTest {

    private val textA = SampleExports.text("export_5.json")      // #TEST005
    private val textB = SampleExports.text("alt_export_1.json")  // #TEST006
    private val ab = AccountSync.apply(AccountSync.apply(Accounts(), textA).first, textB).first

    private fun title(a: Accounts, tag: String?): String {
        val st = tag?.let(a.byTag::get) ?: AppState()
        return WidgetModelBuilder.build(st, AppSettings(), names, times, st.export?.timestamp ?: 0, playerName = a.displayName(tag)).title
    }

    @Test fun newAccountsAreNamedByTagUntilRenamed() {
        assertEquals("#TEST005 TH19", title(ab, "#TEST005"))
        assertEquals("Chief", title(Accounts(), null)) // no data yet
        val renamed = ab.rename("#TEST005", "  Kuswa  ")
        assertEquals("Kuswa TH19", title(renamed, "#TEST005"))
        assertEquals("#TEST006 TH16", title(renamed, "#TEST006"))
        // Blank = automatic again.
        assertNull(renamed.rename("#TEST005", "  ").byTag.getValue("#TEST005").playerName)
    }

    @Test fun onlineNameBeatsTagButNotOwnName() {
        val online = ab.update("#TEST006") { it.copy(apiName = "AltChief") }
        assertEquals("AltChief", online.displayName("#TEST006"))
        assertEquals("Mine", online.rename("#TEST006", "Mine").displayName("#TEST006"))
    }

    @Test fun legacyGlobalNameMovesToEveryExistingAccount() {
        val migrated = ab.rename("#TEST006", "Alt").withLegacyName("Kuswa")
        assertEquals("Kuswa", migrated.displayName("#TEST005"))
        assertEquals("Alt", migrated.displayName("#TEST006")) // own name kept
        assertEquals(ab, ab.withLegacyName("   ")) // old "Chief" (asked, left empty) changes nothing
        assertEquals(ab, ab.withLegacyName(null))
    }

    @Test fun nameSurvivesResync() {
        val named = ab.rename("#TEST005", "Kuswa").update("#TEST005") { it.copy(apiName = "K") }
        val t = SampleExports.export5.timestamp
        val again = AccountSync.apply(named, textA.replace("\"timestamp\":$t", "\"timestamp\":${t + 60}")).first
        assertEquals("Kuswa", again.byTag.getValue("#TEST005").playerName)
        assertEquals("K", again.byTag.getValue("#TEST005").apiName)
    }

    @Test fun exportNameIsUsedForANewAccount() {
        val withName = textB.replaceFirst("{", "{\"name\":\"Exported\",")
        val a = AccountSync.apply(Accounts(), withName).first
        assertEquals("Exported", a.displayName("#TEST006"))
    }

    @Test fun longNamesAreCut() {
        assertEquals(AppSettings.MAX_PLAYER_NAME, AppSettings.cleanName("A".repeat(40)).length)
    }
}
