package oz.n2kdran

/**
 * Surveillance de la réception N2K : coupure franche ou réception hachée.
 * Un trou est un silence de plus de HOLE_MS entre deux lignes. Alerte quand les trous
 * cumulent LOSS_MS sur la dernière WINDOW_MS (donc après LOSS_MS de coupure franche) ;
 * fin après STEADY_MS de réception sans trou. Écran éteint, le Wi-Fi d'une tablette peut ne
 * laisser passer que quelques lignes à chaque reconnexion : elles ne valent pas un retour.
 * Horloge : elapsedRealtime. Lignes et surveillance viennent de threads différents.
 */
class LossWatch {
    private val holes = ArrayDeque<LongArray>()      // [début, fin], du plus ancien au plus récent
    private var last = 0L                            // dernière ligne ; 0 = aucune, rien à surveiller
    private var flowT = 0L                           // début de la réception sans trou en cours
    private var lost = false

    /** Ligne reçue. */
    @Synchronized fun line(now: Long) {
        if (last == 0L) flowT = now
        else if (now - last > HOLE_MS) { holes.addLast(longArrayOf(last, now)); flowT = now }
        last = now
    }

    /** Réception toujours en cours, quel que soit le temps écoulé depuis le dernier appel : pas de trou. */
    @Synchronized fun keep(now: Long) { if (last != 0L) last = now }

    @Synchronized fun reset() { holes.clear(); last = 0L; lost = false }

    /** Durée depuis la dernière ligne (ms). */
    @Synchronized fun silenceMs(now: Long): Long = if (last == 0L) 0L else maxOf(0L, now - last)

    /** Trous cumulés (ms) sur la dernière WINDOW_MS, trou en cours compris. */
    @Synchronized fun holesMs(now: Long): Long {
        val from = now - WINDOW_MS
        while (holes.isNotEmpty() && holes.first()[1] <= from) holes.removeFirst()
        val open = silenceMs(now)
        return holes.sumOf { it[1] - maxOf(it[0], from) } + if (open > HOLE_MS) minOf(open, WINDOW_MS) else 0L
    }

    /** Vrai tant que la réception est perdue ou hachée. */
    @Synchronized fun check(now: Long): Boolean {
        if (lost && silenceMs(now) <= HOLE_MS && now - flowT >= STEADY_MS) { lost = false; holes.clear() }
        if (holesMs(now) >= LOSS_MS) lost = true
        return lost
    }

    companion object {
        const val HOLE_MS = 2_000L
        const val WINDOW_MS = 60_000L
        const val LOSS_MS = 30_000L
        const val STEADY_MS = 10_000L
    }
}
