package oz.n2kdran

/**
 * Pertes qui rendent les alarmes AIS muettes, et leur acquittement :
 * - FLOW : plus de données N2K, ou réception hachée ;
 * - POSITION : le flux continue mais la position du bateau n'est plus fraîche (GPS en
 *   panne) : ni CPA ni TCPA, donc aucune alarme de collision possible.
 * Mêmes seuils pour les deux (LossWatch). La perte du flux passe avant : la position manque
 * alors forcément. Rien n'est surveillé avant la première réception.
 * Horloge : elapsedRealtime. Réception, surveillance et appuis viennent de threads différents.
 */
class LossAlarm {
    enum class Kind { NONE, FLOW, POSITION }

    private val flow = LossWatch()
    private val pos = LossWatch()
    private var posOk = false                        // au tour précédent
    private var posFrom = 0L                         // position ignorée jusque-là : elle peut venir de l'ancienne source
    private var flowLostT = 0L                       // dernier tour où le flux était perdu, 0 = jamais
    private var flowAcked = false
    private var posAcked = false

    /** Perte à signaler (bandeau et son), NONE si aucune, acquittée ou couverte par une détresse. */
    @get:Synchronized var kind = Kind.NONE; private set

    /** Ligne N2K reçue. */
    fun line(now: Long) = flow.line(now)

    /**
     * Autre source, surveillée dès ses premières données. La dernière position de l'ancienne
     * reste fraîche dans le cœur pendant `staleMs` : prise pour la première de la nouvelle,
     * elle ferait sonner une source sans GPS.
     */
    @Synchronized fun reset(now: Long, staleMs: Long) {
        flow.reset(); pos.reset()
        posFrom = now + staleMs
        posOk = false; flowLostT = 0L; flowAcked = false; posAcked = false; kind = Kind.NONE
    }

    /** À chaque tour de l'échantillonneur. `muted` : une alarme de détresse sonne, elle passe avant. */
    @Synchronized fun update(now: Long, positionFresh: Boolean, muted: Boolean): Kind {
        val positionOk = positionFresh && now > posFrom
        // Un tour en retard (processeur endormi, onglet caché) n'est pas une perte de position :
        // le silence part du premier tour où elle manque.
        if (posOk) pos.keep(now) else if (positionOk) pos.line(now)
        posOk = positionOk

        val flowLost = flow.check(now)
        if (flowLost) flowLostT = now else flowAcked = false
        val posLost = pos.check(now)
        if (!posLost) posAcked = false
        kind = when {
            muted -> Kind.NONE
            flowLost -> if (flowAcked) Kind.NONE else Kind.FLOW
            // Au retour du flux, laisser à la position le temps de revenir aussi.
            posLost && !posAcked && (flowLostT == 0L || now - flowLostT >= FLOW_BACK_MS) -> Kind.POSITION
            else -> Kind.NONE
        }
        return kind
    }

    /** Coupe l'alerte en cours jusqu'au retour d'une réception continue ; faux s'il n'y en a pas. */
    @Synchronized fun tap(): Boolean {
        when (kind) {
            Kind.NONE -> return false
            Kind.FLOW -> flowAcked = true
            Kind.POSITION -> posAcked = true
        }
        kind = Kind.NONE
        return true
    }

    @Synchronized fun silence() { kind = Kind.NONE }

    /** Silence en cours et trous cumulés sur la dernière minute (ms), pour la perte signalée. */
    @Synchronized fun silenceMs(now: Long) = (if (kind == Kind.POSITION) pos else flow).silenceMs(now)
    @Synchronized fun holesMs(now: Long) = (if (kind == Kind.POSITION) pos else flow).holesMs(now)

    companion object { const val FLOW_BACK_MS = 5_000L }
}
