package oz.n2kdran

import oz.n2kdran.LossAlarm.Kind.FLOW
import oz.n2kdran.LossAlarm.Kind.NONE
import oz.n2kdran.LossAlarm.Kind.POSITION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mêmes scénarios que web/test_loss.js. Temps simulé, tours de 200 ms. */
class LossAlarmTest {
    private val a = LossAlarm()
    private var now = 1_000_000L

    /** `s` secondes ; rend les alertes successives, sans répétition. */
    private fun run(s: Int, flow: Boolean, pos: Boolean, muted: Boolean = false, step: Long = 200): List<LossAlarm.Kind> {
        val seen = ArrayList<LossAlarm.Kind>()
        val end = now + s * 1000L
        while (now < end) {
            now += step
            if (flow) a.line(now)
            val k = a.update(now, pos, muted)
            if (seen.lastOrNull() != k) seen += k
        }
        return seen
    }

    @Test fun positionPerdueFluxVivant() {
        assertEquals(listOf(NONE), run(60, true, true))
        assertEquals(listOf(NONE), run(29, true, false))
        assertEquals(listOf(NONE, POSITION), run(3, true, false))
        assertEquals(listOf(POSITION, NONE), run(15, true, true))      // rendue après 10 s continues
        assertEquals(listOf(NONE, POSITION), run(35, true, false))     // réarmée
    }

    @Test fun acquittement() {
        run(60, true, true); run(35, true, false)
        assertTrue(a.tap())
        assertFalse(a.tap())
        assertEquals(listOf(NONE), run(600, true, false))
        assertEquals(listOf(NONE), run(15, true, true))
        assertEquals(listOf(NONE, POSITION), run(35, true, false))
    }

    @Test fun fluxPerduPasseAvant() {
        run(60, true, true)
        assertEquals(listOf(NONE, FLOW), run(60, false, false))
        // Tout revient, la position une seconde après : jamais d'alerte de position.
        assertEquals(listOf(FLOW), run(1, true, false))
        assertEquals(listOf(FLOW, NONE), run(60, true, true))
        // Le flux revient sans position : l'alerte de position prend le relais.
        run(60, false, false)
        assertTrue(a.tap())
        assertEquals(listOf(NONE, POSITION), run(20, true, false))
    }

    @Test fun jamaisDePosition() = assertEquals(listOf(NONE), run(600, true, false))

    @Test fun detresseEnCours() {
        run(60, true, true)
        assertEquals(listOf(NONE), run(60, true, false, muted = true))
        assertEquals(listOf(POSITION), run(1, true, false))
    }

    /** Tours espacés d'une minute (onglet caché, processeur endormi), position toujours là. */
    @Test fun toursEspaces() {
        run(60, true, true)
        var t = now
        repeat(10) {
            while (t < now + 60_000) { t += 1000; a.line(t) }
            now += 60_000
            assertEquals(NONE, a.update(now, true, false))
        }
    }

    @Test fun autreSource() {
        run(60, true, true); run(35, true, false)
        a.reset(now, 3000)
        assertEquals(listOf(NONE), run(60, true, false))
    }

    /** La position de l'ancienne source reste fraîche 3 s : la nouvelle, sans GPS, ne sonne pas. */
    @Test fun autreSourceSansGps() {
        run(60, true, true)
        a.reset(now, 3000)
        assertEquals(listOf(NONE), run(3, true, true))
        assertEquals(listOf(NONE), run(600, true, false))
    }

    /** La nouvelle source a un GPS : sa perte est bien signalée. */
    @Test fun autreSourceAvecGps() {
        run(60, true, true)
        a.reset(now, 3000)
        assertEquals(listOf(NONE), run(5, true, true))
        assertEquals(listOf(NONE, POSITION), run(35, true, false))
    }
}
