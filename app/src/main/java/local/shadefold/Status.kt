package local.shadefold

internal sealed interface Status {
    data object Checking : Status
    data object Disabled : Status
    data object Unresponsive : Status
    data class Active(val rows: Int, val candidates: Int, val verified: Int) : Status

    companion object {
        // The final counter is cumulative. Only the first three describe this opening.
        fun reply(stats: IntArray?): Active? {
            if (stats == null || stats.size != 4) return null
            return Active(stats[0], stats[1], stats[2])
        }
    }
}
