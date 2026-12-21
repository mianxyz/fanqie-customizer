package io.github.mianxyz.fanqiecustomizer;

public final class PostCardGlassTest {
    private static void check(boolean result, String label) {
        if (!result) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        String constraint="androidx.constraintlayout.widget.ConstraintLayout";
        String cover="com.facebook.drawee.view.SimpleDraweeView";
        String title="com.dragon.read.base.basescale.ScaleTextView";
        String tags="com.dragon.read.widget.tag.CommonTagLayout";
        check(PostCardGlass.activityShape(constraint,constraint,cover,title,tags,true,true),"activity feed item");
        check(!PostCardGlass.activityShape(constraint,constraint,cover,title,tags,true,false),"standalone detail");
        check(!PostCardGlass.activityShape(constraint,constraint,cover,title,null,true,true),"missing tags");
        check(!PostCardGlass.activityShape(constraint,constraint,cover,title,tags,false,true),"missing footer");
        check(!PostCardGlass.activityShape("android.widget.FrameLayout",constraint,cover,title,tags,true,true),"other layout");
        check(PostCardGlass.fits(632,1095,875,632,875),"captured activity caption 632x220");
        String comic="com.bytedance.article.common.impression.ImpressionConstraintLayout";
        check(PostCardGlass.bookShape(constraint,comic,title,tags,true),"large comic cover");
        check(!PostCardGlass.bookShape(constraint,comic,title,tags,false),"search header");
        check(!PostCardGlass.bookShape(constraint,comic,title,null,true),"no caption tags");
        check(!PostCardGlass.bookShape(constraint,constraint,title,tags,true),"other container");
        check(PostCardGlass.fits(631,1138,883,631,883),"captured comic 631x255");
        check(PostCardGlass.fits(632, 1117, 883, 632, 883), "reported portrait post");
        check(PostCardGlass.fits(749, 1368, 1049, 749, 1049), "landscape post");
        check(!PostCardGlass.fits(632, 1117, 883, 32, 32), "avatar");
        check(!PostCardGlass.fits(632, 1117, 883, 632, 263), "badge");
        check(!PostCardGlass.fits(632, 883, 883, 632, 883), "no caption");
        check(!PostCardGlass.fits(749, 1368, 1049, 632, 883), "stale portrait page");
        check(!PostCardGlass.fits(0, 0, 0, 0, 0), "unmeasured");
        check(PostCardGlass.centered(0, 749, 749), "center");
        check(!PostCardGlass.centered(-749, 749, 749), "previous image");
        check(!PostCardGlass.centered(749, 749, 749), "next image");
        check(!PostCardGlass.centered(-316, 632, 632) && PostCardGlass.centered(316, 632, 632), "one page at midpoint");
        check(!PostCardGlass.centered(Float.NaN, 632, 632), "invalid position");
        check(PostCardGlass.feedHostAllowed(false, true, false, false, true), "single accepts RecyclerView");
        check(PostCardGlass.feedHostAllowed(false, false, true, true, true), "single accepts Compose AndroidViewHolder");
        check(!PostCardGlass.feedHostAllowed(false, false, true, false, true), "single rejects orphan AndroidViewHolder");
        check(!PostCardGlass.feedHostAllowed(false, false, false, true, true), "single rejects arbitrary View in Compose");
        check(PostCardGlass.feedHostAllowed(true, false, false, false, false), "post accepts ChildRecyclerView");
        check(PostCardGlass.feedHostAllowed(false, false, true, true, false), "post accepts Compose AndroidViewHolder");
        check(!PostCardGlass.feedHostAllowed(false, true, false, false, false), "post rejects non-feed RecyclerView");
        check(!PostCardGlass.feedHostAllowed(false, false, true, false, false), "post rejects orphan AndroidViewHolder");
        check(PostCardGlass.stackedCoverFits(632, 1125, 883, 464, 656), "stacked front SimpleBookCover accepted");
        check(!PostCardGlass.stackedCoverFits(632, 1125, 883, 210, 210), "stacked corner badge rejected");
        check(!PostCardGlass.stackedCoverFits(632, 883, 883, 464, 656), "stacked card without caption rejected");
        check(!PostCardGlass.stackedCoverFits(0, 1125, 883, 464, 656), "unmeasured stacked card rejected");
        check(PostCardGlass.canReuseCache(true, true, true, false, false, false, true, true, true, true), "settled cache reused");
        check(!PostCardGlass.canReuseCache(true, true, false, false, false, false, true, true, true, true), "fresco content key change invalidates cache");
        check(!PostCardGlass.canReuseCache(true, true, true, false, true, false, true, true, true, true), "fading fresco drawable never locked in cache");
        check(!PostCardGlass.canReuseCache(true, true, true, false, false, true, true, true, true, true), "empty drawable bounds never locked in cache");
        check(!PostCardGlass.canReuseCache(true, true, true, false, false, false, false, true, true, true), "backdrop color change invalidates cache");
        check(!PostCardGlass.canReuseCache(true, true, true, false, false, false, true, true, true, false), "discarded display list invalidates cache");
        check(PostCardGlass.posterChildFits(632, 885, 632, 885, "androidx.compose.ui.platform.ComposeView", false), "full-size Compose poster accepted");
        check(PostCardGlass.posterChildFits(632, 885, 632, 885, "android.widget.ImageView", true), "full-size fallback poster image accepted");
        check(!PostCardGlass.posterChildFits(632, 885, 80, 80, "android.widget.ImageView", true), "small badge inside poster rejected");
        check(!PostCardGlass.posterChildFits(632, 885, 632, 885, "android.widget.TextView", false), "plain text overlay rejected");
        String author="com.dragon.read.feed.bookmall.widget.NameWithQualityLayout";
        check(PostCardGlass.videoShape("android.widget.FrameLayout", comic, cover, title, author, true), "video post card accepted");
        check(!PostCardGlass.videoShape("android.widget.FrameLayout", comic, cover, title, author, false), "standalone video card rejected");
        check(!PostCardGlass.videoShape("android.widget.FrameLayout", comic, cover, title, null, true), "video card without author rejected");
        check(!PostCardGlass.videoShape(constraint, comic, cover, title, author, true), "non-frame video header rejected");
        System.out.println("PostCardGlassTest passed");
    }
}
