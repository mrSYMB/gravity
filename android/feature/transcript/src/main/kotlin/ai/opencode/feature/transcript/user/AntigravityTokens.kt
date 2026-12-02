package ai.opencode.feature.transcript.user

/**
 * Desktop Antigravity folds a quoted selection into the prompt as an `@[Quote]` mention. The
 * desktop client draws it as a quote; the wire text keeps the token. Strip the token so phone
 * bubbles never show it as literal text.
 */
internal object AntigravityTokens {
    private val quoteMention = Regex("""@\[Quote\]\s*""")

    fun clean(text: String): String = text.replace(quoteMention, "").trimStart()
}
