package fr.jmd.alertline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class RuleTest {

    private fun rule(
        match: String = "pétanque",
        scope: String = Rule.SCOPE_PARTOUT,
        days: Int = 0b0000001,          // lundi seulement
        start: Int = 7 * 60,
        end: Int = 15 * 60,
        enabled: Boolean = true
    ) = Rule(
        id = 1, name = "Test", match = match, threshold = 10, days = days,
        startMin = start, endMin = end, sound = true, visual = true, enabled = enabled, scope = scope
    )

    /** Crée une date précise. Mois 0 = janvier. */
    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Calendar =
        Calendar.getInstance().apply { set(year, month, day, hour, minute, 0); set(Calendar.MILLISECOND, 0) }

    // 2026-12-07 est un lundi ; 2026-12-08 un mardi.
    private val monday = { h: Int, m: Int -> at(2026, 11, 7, h, m) }
    private val tuesday = { h: Int, m: Int -> at(2026, 11, 8, h, m) }

    // ---------- Mot-clé ----------

    @Test fun partout_trouve_dans_le_titre_ou_le_texte() {
        val r = rule(scope = Rule.SCOPE_PARTOUT)
        assertTrue(r.matchesNotif("Pétanque club", "rien"))
        assertTrue(r.matchesNotif("Marie", "on joue à la pétanque demain"))
    }

    @Test fun ignore_accents_et_casse() {
        assertTrue(rule(match = "PÉTANQUE").matchesNotif("petanque", ""))
        assertTrue(rule(match = "petanque").matchesNotif("Pétanque", ""))
    }

    @Test fun mot_absent_ne_declenche_pas() {
        assertFalse(rule().matchesNotif("Lazada", "Promo sur les chaussures"))
    }

    @Test fun mot_vide_ne_declenche_jamais() {
        assertFalse(rule(match = "  ").matchesNotif("n'importe quoi", "texte"))
    }

    @Test fun titre_ne_cherche_que_dans_le_titre() {
        val r = rule(scope = Rule.SCOPE_TITRE)
        assertTrue(r.matchesNotif("Pétanque club", ""))
        assertFalse(r.matchesNotif("Lazada", "pétanque en promo"))
    }

    @Test fun exact_demande_un_titre_identique() {
        val r = rule(match = "Philippe", scope = Rule.SCOPE_EXACT)
        assertTrue(r.matchesNotif("Philippe", "salut"))
        assertFalse(r.matchesNotif("Philippe Martin", "salut"))
    }

    @Test fun mention_demande_un_arobase() {
        val r = rule(match = "jm", scope = Rule.SCOPE_MENTION)
        assertTrue(r.matchesNotif("Groupe", "@jm tu viens ?"))
        assertFalse(r.matchesNotif("Groupe", "jm tu viens ?"))
    }

    // ---------- Plage horaire ----------

    @Test fun actif_le_lundi_pendant_la_plage() {
        assertTrue(rule().isActiveAt(monday(10, 0)))
    }

    @Test fun debut_inclus_fin_exclue() {
        assertTrue(rule().isActiveAt(monday(7, 0)))
        assertFalse(rule().isActiveAt(monday(15, 0)))
        assertFalse(rule().isActiveAt(monday(6, 59)))
    }

    @Test fun inactif_un_autre_jour() {
        assertFalse(rule().isActiveAt(tuesday(10, 0)))
    }

    @Test fun inactif_si_desactivee() {
        assertFalse(rule(enabled = false).isActiveAt(monday(10, 0)))
    }

    @Test fun plusieurs_jours_avec_le_bon_bit() {
        val lundiMercredi = 0b0000101
        assertTrue(rule(days = lundiMercredi).isActiveAt(monday(10, 0)))
        assertFalse(rule(days = lundiMercredi).isActiveAt(tuesday(10, 0)))
    }

    @Test fun libelle_des_jours() {
        assertEquals("Lun Mer", rule(days = 0b0000101).daysLabel())
        assertEquals("06:00 - 15:00", rule(start = 6 * 60).timeLabel())
    }

    // ---------- Seuil ----------

    @Test fun seuil_atteint_declenche() {
        val r = rule()   // seuil 10
        assertFalse(r.reachesThreshold(9))
        assertTrue(r.reachesThreshold(10))   // exactement au seuil : déclenche
        assertTrue(r.reachesThreshold(11))
    }

    // ---------- Décision de l'écouteur ----------

    private fun ruleApp(app: String = "", muted: List<String> = emptyList()) = Rule(
        id = 2, name = "Mail", match = "dargerejm", threshold = 1, days = 0b1111111,
        startMin = 0, endMin = 24 * 60, sound = true, visual = true, enabled = true,
        app = app, mutedApps = muted, scope = Rule.SCOPE_PARTOUT
    )

    private val gmail = "com.google.android.gm"
    private val whatsapp = "com.whatsapp"

    @Test fun bonne_appli_compte() {
        assertTrue(ruleApp(app = gmail).wouldCount(gmail, "Moi", "dargerejm@gmail.com", monday(10, 0)))
    }

    @Test fun mauvaise_appli_ne_compte_pas() {
        assertFalse(ruleApp(app = gmail).wouldCount(whatsapp, "Moi", "dargerejm@gmail.com", monday(10, 0)))
    }

    @Test fun toutes_les_applis_compte_partout() {
        assertTrue(ruleApp(app = "").wouldCount(whatsapp, "Moi", "dargerejm@gmail.com", monday(10, 0)))
    }

    @Test fun appli_ignoree_ne_compte_pas() {
        assertFalse(ruleApp(app = "", muted = listOf(whatsapp)).wouldCount(whatsapp, "Moi", "dargerejm", monday(10, 0)))
    }

    @Test fun hors_plage_ne_compte_pas() {
        val r = Rule(2, "Mail", "dargerejm", 1, 0b1111111, 7 * 60, 15 * 60, true, true, true, app = gmail)
        assertFalse(r.wouldCount(gmail, "Moi", "dargerejm", monday(20, 0)))
    }
}
