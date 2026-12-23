package io.github.first_uninteresting_username.ahoy.logic

enum class ScreenAction { ALLOW, SILENCE, DECLINE }

data class ScreeningRules(
    val unknown: ScreenAction = ScreenAction.ALLOW,
    val hidden: ScreenAction = ScreenAction.ALLOW,
) {
    val active get() = unknown != ScreenAction.ALLOW || hidden != ScreenAction.ALLOW

    /**
     * What to do with an incoming call. [isContact] is null when contacts can't be read; the call then
     * rings, because silencing everyone is worse than letting one stranger through. The same goes for
     * [recentEmergency]: emergency services may call back from any number.
     */
    fun decide(number: String?, isContact: Boolean?, recentEmergency: Boolean): ScreenAction = when {
        recentEmergency -> ScreenAction.ALLOW
        number.isNullOrEmpty() -> hidden
        isContact == false -> unknown
        else -> ScreenAction.ALLOW
    }
}
