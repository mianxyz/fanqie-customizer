package io.github.mianxyz.fanqiecustomizer

/** Shared entry identities with distinct opt-in settings for phone and tablet. */
object TabletRules {
    @JvmField
    val LABELS: Array<String> = arrayOf(
        "视频创作", "兴趣偏好", "我的笔记", "看过的人", "番茄指南", "我的钱包", "活动中心", "我的公益", "我的催更"
    )

    @JvmField
    val KEYS: Array<String> = arrayOf(
        "pad_video_creation", "pad_interest", "pad_notes", "pad_seen_people",
        "pad_guide", "pad_wallet", "pad_activity", "pad_public_welfare", "pad_urge_update"
    )

    @JvmStatic
    fun layoutKey(tablet: Boolean, title: String?, type: String?): String? {
        val padKey = identity(title, type)
        if (tablet || padKey == null) return padKey
        return if (padKey == "pad_urge_update") "mine_urge_update" else "phone_${padKey.substring(4)}"
    }

    @JvmStatic
    fun layout(smallestWidthDp: Int): Boolean = smallestWidthDp >= 600

    @JvmStatic
    fun key(tablet: Boolean, title: String?, type: String?): String? =
        if (tablet) identity(title, type) else null

    private fun identity(title: String?, type: String?): String? {
        when (type) {
            "VideoCreation", "VIDEO_CREATOR" -> return KEYS[0]
            "ReadPreferences", "READING_PREFERENCE" -> return KEYS[1]
            "Bookmark", "NOTE_CENTER" -> return KEYS[2]
            "PeopleHasSeen", "MY_FOLLOW" -> return KEYS[3]
            "Guide", "USER_GUIDE" -> return KEYS[4]
            "DouyinWallet", "DOUYIN_WALLET" -> return KEYS[5]
            "ActivityCenter", "ACTIVITY_CENTER" -> return KEYS[6]
            "PublicWelfare", "CSR_ENTRANCE" -> return KEYS[7]
            "MyUrge", "MY_URGE_UPDATE" -> return KEYS[8]
        }
        if (title != null) {
            val text = title.replace('\u00a0', ' ').trim()
            for (i in LABELS.indices) if (LABELS[i] == text) return KEYS[i]
        }
        return null
    }
}
