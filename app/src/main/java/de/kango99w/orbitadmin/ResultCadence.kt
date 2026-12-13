package de.kango99w.orbitadmin

/** UI-thread monotonic time. Resume at most one overdue read, never a backlog. */
internal class ResultCadence(private var last:Long) {
    fun remaining(now:Long,period:Long):Long =
        (period-(now-last).coerceAtLeast(0L)).coerceAtLeast(0L)

    fun sent(now:Long) { last=now }
}

internal fun samePersonalBinding(expected:String?,current:String?) =
    !expected.isNullOrBlank() && current==expected
