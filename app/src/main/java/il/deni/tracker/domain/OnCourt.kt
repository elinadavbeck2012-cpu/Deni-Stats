package il.deni.tracker.domain

/** One substitution (or ejection) event, source-independent. */
data class SubEvent(
    val order: Long,
    val teamCode: String,
    val inId: String? = null,
    val outId: String? = null,
    val ejectedId: String? = null,
)

/**
 * Derives who is on the floor by replaying substitutions on top of the starting five.
 * Used when the NBA.com `oncourt` flag is not available (ESPN source).
 *
 * Verified against a real finished game (see OnCourtDerivationTest): replaying every
 * substitution of a game never produced an impossible sub (a player leaving who was not on
 * the floor) and always ended with exactly five players per team.
 */
object OnCourt {
    fun derive(starters: Map<String, Set<String>>, events: List<SubEvent>): Set<String> {
        val onFloor = starters.mapValues { it.value.toMutableSet() }.toMutableMap()
        for (e in events.sortedBy { it.order }) {
            val set = onFloor.getOrPut(e.teamCode) { mutableSetOf() }
            e.outId?.let { set.remove(it) }
            e.inId?.let { set.add(it) }
            e.ejectedId?.let { id -> onFloor.values.forEach { it.remove(id) } }
        }
        return onFloor.values.flatten().toSet()
    }
}
