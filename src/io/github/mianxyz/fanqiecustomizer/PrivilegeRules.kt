package io.github.mianxyz.fanqiecustomizer

/** Pure decision rules for auto-read, listen/TTS, and ad-free privilege hooks. */
object PrivilegeRules {
    const val AUTO_PAGE_PRIVILEGE_ID = "6836977122288866051"

    // 10 years in seconds; stays well below Long.MAX_VALUE even when multiplied by 1000.
    const val FOREVER_SECONDS = 365L * 24L * 3600L * 10L

    @JvmField
    val AUTO_READ_METHODS: Set<String> = setOf("hasAutoPagePrivilege")

    @JvmField
    val LISTEN_METHODS: Set<String> = setOf(
        "hasTtsConsumptionPrivilege",
        "hasTtsPrivilege",
        "hasTtsNaturePrivilege",
        "hasTtsNewUserPrivilege"
    )

    @JvmField
    val NO_AD_METHODS: Set<String> = setOf(
        "hasNoAdPrivilege",
        "hasNoAdFollAllScene",
        "hasNoAdForShortSeries",
        "hasNoAdReadConsumptionPrivilege",
        "isForeverNoAd"
    )

    enum class BoolDecision {
        PASS,
        RETURN_TRUE
    }

    @JvmStatic
    fun isManagedZeroArgMethod(name: String?): Boolean =
        name != null && (
            AUTO_READ_METHODS.contains(name) ||
                LISTEN_METHODS.contains(name) ||
                NO_AD_METHODS.contains(name)
            )

    @JvmStatic
    fun decideZeroArg(
        name: String?,
        enabled: Boolean,
        unlimitedAutoRead: Boolean,
        unlimitedListen: Boolean,
        hideReaderAds: Boolean
    ): BoolDecision {
        if (!enabled || name == null) return BoolDecision.PASS
        if (AUTO_READ_METHODS.contains(name)) {
            return if (unlimitedAutoRead) BoolDecision.RETURN_TRUE else BoolDecision.PASS
        }
        if (LISTEN_METHODS.contains(name)) {
            return if (unlimitedListen) BoolDecision.RETURN_TRUE else BoolDecision.PASS
        }
        if (NO_AD_METHODS.contains(name)) {
            return if (unlimitedAutoRead || unlimitedListen || hideReaderAds) {
                BoolDecision.RETURN_TRUE
            } else {
                BoolDecision.PASS
            }
        }
        return BoolDecision.PASS
    }

    @JvmStatic
    fun shouldForceNoAd(
        enabled: Boolean,
        unlimitedAutoRead: Boolean,
        unlimitedListen: Boolean,
        hideReaderAds: Boolean
    ): Boolean = enabled && (unlimitedAutoRead || unlimitedListen || hideReaderAds)

    @JvmStatic
    fun shouldSpoofPrivilegeId(
        id: String?,
        enabled: Boolean,
        unlimitedAutoRead: Boolean
    ): Boolean = enabled && unlimitedAutoRead && id == AUTO_PAGE_PRIVILEGE_ID

    @JvmStatic
    fun shouldDisableAutoReadAds(
        enabled: Boolean,
        unlimitedAutoRead: Boolean
    ): Boolean = enabled && unlimitedAutoRead

    @JvmStatic
    fun expireTimeSeconds(nowMillis: Long): Long =
        (nowMillis / 1000L).coerceAtLeast(0L) + FOREVER_SECONDS
}
