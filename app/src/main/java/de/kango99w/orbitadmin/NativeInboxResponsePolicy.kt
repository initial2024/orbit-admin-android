package de.kango99w.orbitadmin

/** A validator never substitutes for a successful authorized response. */
object NativeInboxResponsePolicy {
    enum class Kind { INVALID, FULL, UNCHANGED }
    private val tokenPattern = Regex("^[a-f0-9]{64}$")

    fun classify(status: Int, expectedMailbox: String?, actualMailbox: String?,
        unchangedFlag: Any?, hasMessagesField: Boolean, hasArray: Boolean,
        requestedToken: String?, responseToken: String?): Kind {
        if (status != 200 || expectedMailbox.isNullOrEmpty() ||
            actualMailbox != expectedMailbox) return Kind.INVALID
        if (unchangedFlag == true) {
            return if (!hasMessagesField && !hasArray && requestedToken != null &&
                tokenPattern.matches(requestedToken) && requestedToken == responseToken)
                Kind.UNCHANGED else Kind.INVALID
        }
        if (unchangedFlag != null && unchangedFlag != false) return Kind.INVALID
        return if (hasArray && hasMessagesField) Kind.FULL else Kind.INVALID
    }
}
