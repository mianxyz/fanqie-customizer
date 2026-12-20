package io.github.mianxyz.fanqiecustomizer

/** Match only host popup constants or exact queue IDs. Never match visible text or an arbitrary dialog. */
object UpdatePopupRules {
    const val POP: String = "com.dragon.read.pop.PopDefiner\$Pop"
    const val PUSH: String = "hide_push_prompt"
    const val COUPON: String = "hide_coupon_popup"

    @JvmStatic
    fun setting(enumClass: String?, name: String?): String? {
        if (POP != enumClass || name == null) return null
        return when (name) {
            "push_guide_bottom_pop", "enable_notification_remind_dialog",
            "enable_notification_remind_dialog_v2" -> PUSH
            "bookmall_ecom_popup", "bookmall_ecom_coupon_urge",
            "bookmall_ecom_qcpx_coupon", "bookmall_promotion_ecom_popup",
            "bookmall_ecom_auth_guidance", "expend_ec_coupon_bottom_banner",
            "ecommerce_coupon_dialog", "ecommerce_coupon_dialog_unblock",
            "ec_qcpx_coupon_push_popup" -> COUPON
            else -> if (block(true, enumClass, name)) "hide_update_popup" else null
        }
    }

    // PopDefiner also accepts configuration-backed IProperties objects with these exact IDs.
    @JvmStatic
    fun queueSetting(id: String?): String? {
        if (id == null) return null
        if (id == "ug_ecommerce_coupon" || id == "ug_ecommerce_coupon_unblock") return COUPON
        val key = setting(POP, id)
        return if (key == COUPON || key == PUSH) key else null
    }

    @JvmStatic
    fun block(enabled: Boolean, enumClass: String?, name: String?): Boolean {
        if (!enabled || POP != enumClass || name == null) return false
        return when (name) {
            "gray_upgrade_dialog", "official_upgrade_dialog", "force_upgrade_dialog" -> true
            else -> false
        }
    }
}
