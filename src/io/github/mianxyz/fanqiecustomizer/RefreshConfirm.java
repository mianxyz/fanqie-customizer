package io.github.mianxyz.fanqiecustomizer;
import android.app.*;
import android.content.*;
import android.view.*;
import java.lang.reflect.Method;
import java.util.*;
import io.github.libxposed.api.XposedModule;
/** Gesture-only confirmation. Programmatic refresh calls always pass through. */
final class RefreshConfirm {
    private static final String HOST="com.dragon.read.widget.refresh.SuperSwipeRefreshLayout";
    private static final String MAIN="com.dragon.read.pages.main.MainFragmentActivity";
    private static final String TAB_TYPE="com.dragon.read.rpc.model.BottomTabBarItemType";
    private final XposedModule module;private final FeatureHooks.Host host;private final ClassLoader loader;
    private final Set<Object> dialogs=Collections.newSetFromMap(new WeakHashMap<Object,Boolean>());
    private final ThreadLocal<Boolean> replayingTabClick=new ThreadLocal<>();
    RefreshConfirm(XposedModule module,FeatureHooks.Host host,ClassLoader loader){this.module=module;this.host=host;this.loader=loader;}
    static boolean isBookStoreRepeatClick(boolean enabled,boolean confirmOn,String targetName,String prevName){
        return enabled&&confirmOn&&"BookStore".equals(targetName)&&targetName.equals(prevName);
    }
    void install(){int hits=0;try{Class<?> cls=Class.forName(HOST,false,loader);
        Method finish=cls.getDeclaredMethod("d"); finish.setAccessible(true);
        Method reset=cls.getDeclaredMethod("b",String.class);reset.setAccessible(true);
        for(Method method:cls.getDeclaredMethods()){
            Class<?>[] p=method.getParameterTypes();if(!method.getName().equals("i")||p.length!=4||p[0]!=boolean.class||p[1]!=String.class||p[2]!=int.class)continue;
            method.setAccessible(true);
            module.hook(method).intercept(chain->{
                Object self=chain.getThisObject();
                if(!host.on("enabled")||!host.on("refresh_confirm")||!Boolean.TRUE.equals(chain.getArgs().get(0))||!fromGesture()||!(self instanceof View)||!isBookmall((View)self))return chain.proceed();
                View view=(View)self;Activity activity=activity(view.getContext());
                if(activity==null||activity.isFinishing()||activity.isDestroyed())return chain.proceed();
                Object[] args=chain.getArgs().toArray();
                long resetAt=android.os.SystemClock.uptimeMillis();
                // b(String) is the host's existing finishSpinner below-threshold return path.
                try{reset.invoke(self,(Object)null);}catch(Throwable error){host.log("Refresh dialog reset FAILED: "+error.getClass().getSimpleName());return chain.proceed();}
                if(dialogs.add(activity))view.post(()->{
                    if(activity.isFinishing()||activity.isDestroyed()){dialogs.remove(activity);return;}
                    try{
                        Dialog dialog=createDialog(activity,()->{host.log("Refresh dialog: cancelled");},()->view.postDelayed(()->{if(!view.isAttachedToWindow()||activity.isFinishing())return;try{method.invoke(self,args);host.log("Refresh dialog: confirmed");}catch(Throwable error){host.log("Refresh dialog replay FAILED: "+error.getClass().getSimpleName());}},Math.max(0,450-(android.os.SystemClock.uptimeMillis()-resetAt))));
                        dialog.setOnDismissListener(d->dialogs.remove(activity));dialog.show();
                        dialog.getWindow().setLayout(Math.min(dp(activity,296),activity.getResources().getDisplayMetrics().widthPixels-dp(activity,48)),ViewGroup.LayoutParams.WRAP_CONTENT);
                        host.log("Refresh dialog: shown");
                    }catch(Throwable error){dialogs.remove(activity);host.log("Refresh dialog FAILED: "+error.getClass().getSimpleName());}
                });
                return null;
            });hits++;
        }
    }catch(Throwable error){host.log("Refresh dialog hooks FAILED: "+error.getClass().getSimpleName());}
    int tabHits=installTabClickHook();
    host.log("Refresh dialog hooks: "+hits+" gesture=d->i reset=b(String) tab="+tabHits);}
    private int installTabClickHook(){
        int hits=0;
        try{
            Class<?> main=Class.forName(MAIN,false,loader);
            Class<?> tabType=Class.forName(TAB_TYPE,false,loader);
            Method target=null;
            for(Method method:main.getDeclaredMethods()){
                Class<?>[] p=method.getParameterTypes();
                if(p.length==3&&p[0]==tabType&&p[1]==tabType&&p[2]==View.class&&method.getReturnType()==void.class){
                    if(target!=null){host.log("Refresh tab hook skipped: ambiguous signature");return 0;}
                    target=method;
                }
            }
            if(target==null){host.log("Refresh tab hook skipped: method not found");return 0;}
            final Method dispatch=target;
            dispatch.setAccessible(true);
            module.hook(dispatch).intercept(chain->{
                if(Boolean.TRUE.equals(replayingTabClick.get()))return chain.proceed();
                Object self=chain.getThisObject();
                Object first=chain.getArgs().get(0),second=chain.getArgs().get(1);
                String t=first instanceof Enum<?>?((Enum<?>)first).name():null;
                String p=second instanceof Enum<?>?((Enum<?>)second).name():null;
                if(!isBookStoreRepeatClick(host.on("enabled"),host.on("refresh_confirm"),t,p)||!(self instanceof Activity))return chain.proceed();
                Activity activity=(Activity)self;
                if(activity.isFinishing()||activity.isDestroyed())return chain.proceed();
                Object[] args=chain.getArgs().toArray();
                if(!dialogs.add(activity))return null;
                try{
                    Dialog dialog=createDialog(activity,()->host.log("Refresh dialog (tab): cancelled"),()->{
                        if(activity.isFinishing()||activity.isDestroyed())return;
                        replayingTabClick.set(Boolean.TRUE);
                        try{dispatch.invoke(activity,args);host.log("Refresh dialog (tab): confirmed");}
                        catch(Throwable error){host.log("Refresh dialog (tab) replay FAILED: "+error.getClass().getSimpleName());}
                        finally{replayingTabClick.remove();}
                    });
                    dialog.setOnDismissListener(d->dialogs.remove(activity));
                    dialog.show();
                    Window window=dialog.getWindow();
                    if(window!=null)window.setLayout(Math.min(dp(activity,296),activity.getResources().getDisplayMetrics().widthPixels-dp(activity,48)),ViewGroup.LayoutParams.WRAP_CONTENT);
                    host.log("Refresh dialog (tab): shown");
                    return null;
                }catch(Throwable error){
                    dialogs.remove(activity);
                    host.log("Refresh dialog (tab) FAILED: "+error.getClass().getSimpleName());
                    return chain.proceed();
                }
            });
            hits=1;
        }catch(Throwable error){host.log("Refresh tab hook FAILED: "+error.getClass().getSimpleName());}
        return hits;
    }
    private int dp(Context c,int v){return Math.round(v*c.getResources().getDisplayMetrics().density);}
    private float dpf(Context c,float v){return v*c.getResources().getDisplayMetrics().density;}
    private android.graphics.drawable.GradientDrawable shape(int color,int stroke,Context c,float radiusDp){
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dpf(c,radiusDp));
        if(stroke!=0)g.setStroke(Math.max(1,Math.round(dpf(c,0.75f))),stroke);
        return g;
    }
    private android.graphics.drawable.GradientDrawable pillGradient(int top,int bottom,int stroke,Context c,float radiusDp){
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});
        g.setCornerRadius(dpf(c,radiusDp));
        if(stroke!=0)g.setStroke(Math.max(1,Math.round(dpf(c,0.75f))),stroke);
        return g;
    }
    private View refreshGlyph(Context c,boolean night){
        final float density=c.getResources().getDisplayMetrics().density;
        final int fg=night?0xFFF4F6FA:0xFF1B1F27;
        android.graphics.drawable.GradientDrawable badge=new android.graphics.drawable.GradientDrawable();
        badge.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        badge.setColor(night?0x1FFFFFFF:0x121A1D24);
        badge.setStroke(Math.max(1,Math.round(0.75f*density)),night?0x38FFFFFF:0x1E000000);
        View glyph=new View(c){
            private final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF arc=new android.graphics.RectF();
            private final android.graphics.Path head=new android.graphics.Path();
            @Override protected void onDraw(android.graphics.Canvas canvas){
                float cx=getWidth()*0.5f,cy=getHeight()*0.5f,r=9.5f*density;
                p.setColor(fg);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1.5f,2.0f*density));
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
                arc.set(cx-r,cy-r,cx+r,cy+r);
                float endDeg=-45f;
                canvas.drawArc(arc,endDeg,-290f,false,p);
                // Symmetrical rounded chevron pointing clockwise at the arc head (-45°).
                double rad=Math.toRadians(endDeg);
                float tipX=cx+(float)(Math.cos(rad)*r),tipY=cy+(float)(Math.sin(rad)*r);
                double back=rad-Math.PI*0.5;
                double spread=Math.toRadians(36.0);
                float arm=4.6f*density;
                head.reset();
                head.moveTo(tipX+(float)(Math.cos(back+spread)*arm),tipY+(float)(Math.sin(back+spread)*arm));
                head.lineTo(tipX,tipY);
                head.lineTo(tipX+(float)(Math.cos(back-spread)*arm),tipY+(float)(Math.sin(back-spread)*arm));
                canvas.drawPath(head,p);
            }
        };
        glyph.setBackground(badge);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return glyph;
    }
    private Dialog createDialog(Activity a,Runnable cancel,Runnable confirm){
        boolean night=HostTheme.isNight(a);
        Dialog d=new Dialog(a);d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        android.widget.LinearLayout card=new android.widget.LinearLayout(a);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(a,24),dp(a,26),dp(a,24),dp(a,22));
        card.setBackground(shape(night?0xE81C1E24:0xEEFFFFFF,night?0x30FFFFFF:0x1F000000,a,28f));
        card.setElevation(dpf(a,8f));

        View icon=refreshGlyph(a,night);
        android.widget.LinearLayout.LayoutParams iconLp=new android.widget.LinearLayout.LayoutParams(dp(a,48),dp(a,48));
        iconLp.bottomMargin=dp(a,16);
        card.addView(icon,iconLp);

        android.widget.TextView title=new android.widget.TextView(a);
        title.setText("确认刷新书城？");
        title.setTextSize(17.5f);
        title.setLetterSpacing(0.01f);
        title.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);
        title.setGravity(android.view.Gravity.CENTER);
        title.setTextColor(night?0xFFF6F7FA:0xFF181B22);
        card.addView(title);

        android.widget.TextView sub=new android.widget.TextView(a);
        sub.setText("将重新加载当前推荐流内容");
        sub.setTextSize(13f);
        sub.setGravity(android.view.Gravity.CENTER);
        sub.setLineSpacing(dpf(a,2f),1f);
        sub.setTextColor(night?0xB8FFFFFF:0xA3181B22);
        sub.setPadding(0,dp(a,8),0,dp(a,24));
        card.addView(sub);

        android.widget.LinearLayout row=new android.widget.LinearLayout(a);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        card.addView(row,new android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));

        String[] names={"取消","确认刷新"};
        for(int j=0;j<2;j++){
            final int index=j;
            boolean primary=j==1;
            android.widget.TextView button=new android.widget.TextView(a);
            button.setText(names[j]);
            button.setTextSize(14f);
            button.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);
            button.setGravity(android.view.Gravity.CENTER);
            button.setTextColor(primary?(night?0xFF17191F:0xFFFFFFFF):(night?0xEBEEF1F6:0xFF343944));
            android.graphics.drawable.Drawable base=primary
                    ?pillGradient(night?0xF2F7F8FC:0xF0262A34,night?0xDCEEF1F6:0xE2181B22,night?0x66FFFFFF:0x24FFFFFF,a,22f)
                    :shape(night?0x18FFFFFF:0x121A1D24,night?0x2EFFFFFF:0x1C000000,a,22f);
            int rippleColor=primary?(night?0x1F000000:0x28FFFFFF):(night?0x26FFFFFF:0x14000000);
            button.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(rippleColor),base,shape(0xFFFFFFFF,0,a,22f)));
            android.widget.LinearLayout.LayoutParams lp=new android.widget.LinearLayout.LayoutParams(0,dp(a,44),1);
            if(j==0)lp.rightMargin=dp(a,10);
            row.addView(button,lp);
            button.setOnClickListener(v->{d.dismiss();if(index==0)cancel.run();else confirm.run();});
        }

        d.setContentView(card);
        Window w=d.getWindow();
        if(w!=null){
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp=w.getAttributes();
            lp.dimAmount=night?0.26f:0.20f;
            w.setAttributes(lp);
        }
        GlobalGlassSurfaces.decorateDialog(a,card);
        return d;
    }
    private boolean fromGesture(){for(StackTraceElement e:Thread.currentThread().getStackTrace())if(HOST.equals(e.getClassName())&&"d".equals(e.getMethodName()))return true;return false;}
    private boolean isBookmall(View v){for(View p=v;p!=null;p=p.getParent() instanceof View?(View)p.getParent():null)if(p.getClass().getName().equals("com.dragon.read.component.biz.impl.bookmall.widge.BookMallCoordinatorLayout"))return true;return false;}
    private Activity activity(Context c){for(int i=0;c!=null&&i<12;i++){if(c instanceof Activity)return (Activity)c;if(!(c instanceof ContextWrapper))break;Context next=((ContextWrapper)c).getBaseContext();if(next==c)break;c=next;}return null;}
}
