package io.github.mianxyz.fanqiecustomizer

/** Download controls and reader services are specific to both package and build. */
@JvmRecord
data class BookProfile(
    val shelfFilter: String,
    val menu: String,
    val back: String,
    val downloadView: String,
    val shelfItem: String,
    val requestType: String,
    val requestMethod: String,
    val readerMethod: String
) {
    companion object {
        @JvmStatic
        fun find(key: String?): BookProfile? = when (key) {
            "${Rules.TARGET}#73932" ->
                BookProfile("dud", "g7b", "aai", "lg7.w\$a", "d96.z0", "wm6.d", "j", "g")
            "${Rules.TARGET}#74132" ->
                BookProfile("dub", "g7_", "aag", "oh7.w\$a", "s96.z0", "nn6.d", "d", "h")
            "${Rules.TARGET}#74332" ->
                BookProfile("dxy", "gap", "aah", "zk7.w\$a", "wc6.z0", "qq6.d", "j", "g")
            "${Rules.TARGET}#74532" ->
                BookProfile("dz7", "gce", "aah", "qo7.w\$a", "ng6.z0", "gu6.d", "m", "f")
            "${Rules.TARGET_PLAY}#73932" ->
                BookProfile("full_genre_filter_entrance", "more_button_layout", "back_button", "lb7.w\$a", "g46.z0", "vh6.d", "k", "g")
            "${Rules.TARGET_PLAY}#74133" ->
                BookProfile("full_genre_filter_entrance", "more_button_layout", "back_button", "mc7.w\$a", "t46.z0", "ki6.d", "j", "g")
            "${Rules.TARGET_PLAY}#74332" ->
                BookProfile("full_genre_filter_entrance", "more_button_layout", "back_button", "gf7.w\$a", "h76.z0", "wk6.d", "q", "g")
            "${Rules.TARGET}#74732" ->
                BookProfile("dyw", "gbm", "aam", "ks7.w\$a", "xj6.q0", "kx6.c", "h", "f")
            "${Rules.TARGET}#74932" ->
                BookProfile("dz2", "gbw", "aam", "wt7.w\$a", "kl6.q0", "xy6.c", "h", "f")
            "${Rules.TARGET}#75117" ->
                BookProfile("dz2", "gbw", "aam", "wv7.w\$a", "ym6.q0", "k07.c", "h", "f")
            else -> null
        }
    }
}
