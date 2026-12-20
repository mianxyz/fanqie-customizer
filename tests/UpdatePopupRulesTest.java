package io.github.mianxyz.fanqiecustomizer;

/** Update suppression must not hide security, permissions or similarly named UI. */
public final class UpdatePopupRulesTest {
    public static void main(String[] args) {
        for(String name:new String[]{"gray_upgrade_dialog","official_upgrade_dialog","force_upgrade_dialog"}) {
            check(UpdatePopupRules.block(true,UpdatePopupRules.POP,name),"recognized automatic upgrade refused");
            check(!UpdatePopupRules.block(false,UpdatePopupRules.POP,name),"disabled setting preserves upgrade");
            check(!UpdatePopupRules.block(true,"other.application.Pop",name),"same name in unrelated enum preserved");
            check(!UpdatePopupRules.block(true,null,name),"unknown properties preserved");
        }
        for(String name:new String[]{null,"privacy_dialog","system_premission_dialog","login_guide_dialog","security_warning",
            "ILLEGAL_ACCESS","reader_menu","unknown_lynx_popup_dialog","force_upgrade_dialog_other","manual_check_update","book_chapter_update"})
            check(!UpdatePopupRules.block(true,UpdatePopupRules.POP,name),"ordinary UI and unknown update types preserved");
        String pop = UpdatePopupRules.POP;
        check("hide_push_prompt".equals(UpdatePopupRules.setting(pop, "push_guide_bottom_pop")), "only push guide");
        check("hide_update_popup".equals(UpdatePopupRules.setting(pop, "official_upgrade_dialog")), "update independent");
        for (String name : new String[]{"bookmall_ecom_popup", "bookmall_ecom_coupon_urge",
                "bookmall_ecom_qcpx_coupon", "bookmall_promotion_ecom_popup",
                "bookmall_ecom_auth_guidance", "expend_ec_coupon_bottom_banner",
                "ecommerce_coupon_dialog", "ecommerce_coupon_dialog_unblock", "ec_qcpx_coupon_push_popup"}) {
            check("hide_coupon_popup".equals(UpdatePopupRules.setting(pop, name)), "coupon only");
            check(UpdatePopupRules.setting("other.Pop", name) == null, "other enum");
            check(!UpdatePopupRules.block(true, pop, name), "old setting must not block coupons");
        }
        for (String name : new String[]{null, "login_guide_dialog", "privacy_dialog", "im_inner_push_top_banner",
                "tt_ecom_marketing_popup", "bookmall_caijing_popup", "bookmall_douyin_auth_guide",
                "bookmall_sign_in_popup", "ecommerce_coupon_dialog_extra",
                "security_warning", "inner_push", "system_permission_dialog"})
            check(UpdatePopupRules.setting(pop, name) == null, "unrelated UI preserved");
        for (String id : new String[]{"enable_notification_remind_dialog","enable_notification_remind_dialog_v2","push_guide_bottom_pop"}) {
            check("hide_push_prompt".equals(UpdatePopupRules.setting(pop,id)), "notification enum");
            check("hide_push_prompt".equals(UpdatePopupRules.queueSetting(id)), "notification property");
            check(UpdatePopupRules.setting("other.application.Pop",id)==null,"wrong notification enum");
        }
        for (String id : new String[]{"ug_ecommerce_coupon","ug_ecommerce_coupon_unblock","bookmall_ecom_coupon_urge",
                "bookmall_ecom_auth_guidance","expend_ec_coupon_bottom_banner"})
            check("hide_coupon_popup".equals(UpdatePopupRules.queueSetting(id)),"coupon property");
        for (String id : new String[]{null,"","ug_ecommerce_coupon_extra","gray_upgrade_dialog","im_inner_push_top_banner",
                "inner_push","enable_notification_remind_dialog_v3","privacy_dialog","system_permission_dialog","bookmall_caijing_popup"})
            check(UpdatePopupRules.queueSetting(id)==null,"preserve unrelated properties");
        check(CouponPopupHooks.findReceiverDispatchMethod(FakeCouponReceiver.class) != null, "receiver e matched");
        check("e".equals(CouponPopupHooks.findReceiverDispatchMethod(FakeCouponReceiver.class).getName()), "prefers e");
        check(CouponPopupHooks.findReceiverDispatchMethod(FakeRenamedReceiver.class) != null, "unique renamed matched");
        check(CouponPopupHooks.findReceiverDispatchMethod(FakeAmbiguousReceiver.class) == null, "ambiguous rejected");
        System.out.println("UpdatePopupRulesTest passed");
    }
    private static final class FakeCouponReceiver {
        public void c(String a, String b) {}
        public void e(String a, String b, Object cb) {}
        public void d(String a, String b, Object cb, Object ctx) {}
    }
    private static final class FakeRenamedReceiver {
        public void x(String a, String b, Object cb) {}
        public static void y(String a, String b, Object cb) {}
    }
    private static final class FakeAmbiguousReceiver {
        public void a(String x, String y, Object cb) {}
        public void b(String x, String y, Object cb) {}
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
