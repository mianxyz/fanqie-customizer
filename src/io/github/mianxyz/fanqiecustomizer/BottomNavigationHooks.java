package io.github.mianxyz.fanqiecustomizer;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;

/** Apply visibility before first drawing, without removing native buttons or changing their indices. */
final class BottomNavigationHooks {
    private static final String MAIN="com.dragon.read.pages.main.MainFragmentActivity";
    private final XposedModule module;
    private final FeatureHooks.Host host;
    private final ClassLoader loader;
    private final Set<String> hiddenKeys=new HashSet<>();
    private final Set<View> watched=Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<View,Boolean>()));
    private final Map<View,Integer> originals=Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<View,CachedBar> barCaches=Collections.synchronizedMap(new WeakHashMap<>());
    private static final class CachedBar {
        Object listRef;int size;
        List<Object> rawButtons=new ArrayList<>();
        List<View> views=new ArrayList<>();
        List<String> types=new ArrayList<>();
        List<android.widget.TextView> labels=new ArrayList<>();
        boolean[] hidden=new boolean[0];
        boolean lastDark;
        long lastDarkCheckMs=-1L;
        int lastSelectedMask=-1,lastVisMask=-1;
        String lastIconLog="";
    }
    private Method buttons,buttonView,buttonType;
    private final boolean legacyIcons;
    private final boolean iconsOnly;
    private final int iconSizeDp;
    BottomNavigationHooks(XposedModule module,FeatureHooks.Host host,ClassLoader loader){
        this.module=module;this.host=host;this.loader=loader;
        this.legacyIcons=host.on(LegacyTabIcons.KEY);
        this.iconsOnly=this.legacyIcons&&host.on(LegacyTabIcons.ICONS_ONLY_KEY);
        this.iconSizeDp=host instanceof NativeUiHooks.Host nh?Rules.clampInt(LegacyTabIcons.ICON_SIZE_KEY,nh.intValue(LegacyTabIcons.ICON_SIZE_KEY)):LegacyTabIcons.DEFAULT_ICON_SIZE_DP;
        for(String key:Rules.TAB_KEYS)if(host.on(key))hiddenKeys.add(key);
    }
    void install(){
        if(!host.on("enabled")||(hiddenKeys.isEmpty()&&!legacyIcons))return;
        try{
            Class<?> bar=HostSymbols.type(BottomNavigationRules.BAR,loader),button=HostSymbols.type("dk7.g",loader);
            buttons=bar.getDeclaredMethod(HostSymbols.methodName(bar,"getTabButtonList"));
            buttonView=button.getMethod(HostSymbols.publicMethodName(button,"getView"));buttonType=button.getMethod(HostSymbols.publicMethodName(button,"a"));
            if(buttons.getReturnType()!=List.class||buttonView.getReturnType()!=View.class||!buttonType.getReturnType().isEnum())throw new NoSuchMethodException();
            if(iconsOnly)LegacyTabIcons.installEarlyBadgeHooks(module,loader,button,true);
            Constructor<?> constructor=bar.getDeclaredConstructor(Context.class,AttributeSet.class,int.class);
            module.hook(constructor).intercept(chain->{
                Object result=chain.proceed();attach(chain.getThisObject());return result;
            });
            after(bar.getDeclaredMethod(HostSymbols.methodName(bar,"Q1"),button));
            after(bar.getDeclaredMethod(HostSymbols.methodName(bar,"R1"),button,boolean.class,boolean.class));
            host.log("Bottom navigation early binding hooks registered");
        }catch(Throwable error){failure("installation",error);}
        // The app also draws a separate five-icon Lottie row beside the native bar.
        // Select its existing static-icon branch while individual entries are hidden.
        try{
            Class<?> main=HostSymbols.type(MAIN,loader);Method animated=main.getDeclaredMethod(HostSymbols.methodName(main,"r2"));
            if(animated.getReturnType()!=boolean.class||!java.lang.reflect.Modifier.isStatic(animated.getModifiers()))throw new NoSuchMethodException();
            module.hook(animated).intercept(chain->{
                if(legacyIcons||!BottomNavigationRules.animation(host.on("enabled"),hiddenKeys,true))return false;
                return chain.proceed();
            });
            for(Method method:main.getDeclaredMethods())if(HostSymbols.matches(method,"c2"))module.deoptimize(method);
            host.log("Bottom navigation startup icon hook registered");
        }catch(Throwable error){failure("animation",error);}
    }
    private void after(Method method){
        if(method.getReturnType()!=void.class)throw new IllegalArgumentException("Unexpected navigation method");
        module.hook(method).intercept(chain->{if(iconsOnly)LegacyTabIcons.suppressBadge(module,chain.getArg(0),null,true);Object result=chain.proceed();attach(chain.getThisObject());return result;});
    }
    private void attach(Object receiver){
        try{
            if(!(receiver instanceof View))return;View bar=(View)receiver;
            if(!HostSymbols.name(BottomNavigationRules.BAR).equals(bar.getClass().getName()))return;
            if(watched.add(bar)){
                DrawGuard guard=new DrawGuard(bar);bar.addOnAttachStateChangeListener(guard);
                if(bar.isAttachedToWindow())guard.onViewAttachedToWindow(bar);
            }
            apply(bar);
        }catch(Throwable error){failure("binding",error);}
    }
    /** The old delayed traversal and the early hooks intentionally share this exact implementation. */
    boolean apply(View bar){
        if(!HostSymbols.name(BottomNavigationRules.BAR).equals(bar.getClass().getName()))return false;
        try{
            if(buttons==null){
                buttons=bar.getClass().getMethod(HostSymbols.publicMethodName(bar.getClass(),"getTabButtonList"));
                Class<?> button=HostSymbols.type("dk7.g",loader);buttonView=button.getMethod(HostSymbols.publicMethodName(button,"getView"));buttonType=button.getMethod(HostSymbols.publicMethodName(button,"a"));
            }
            Object list=buttons.invoke(bar);if(!(list instanceof List<?>))return false;
            List<?> rawList=(List<?>)list;
            CachedBar cache=barCaches.get(bar);
            int size=rawList.size();
            boolean rebuild=cache==null||cache.listRef!=rawList||cache.size!=size;
            if(!rebuild){
                for(int i=0;i<size;i++){
                    if(cache.rawButtons.get(i)!=rawList.get(i)){rebuild=true;break;}
                }
            }
            if(rebuild){
                cache=new CachedBar();
                cache.listRef=rawList;
                cache.size=size;
                // Read only: Main uses this same backing list and child order for native click indices.
                for(Object button:rawList){
                    if(button==null)continue;Object rawView=buttonView.invoke(button);if(!(rawView instanceof View))continue;
                    Object type=buttonType.invoke(button);View v=(View)rawView;
                    cache.rawButtons.add(button);
                    cache.views.add(v);
                    cache.types.add(type instanceof Enum<?>?((Enum<?>)type).name():null);
                    cache.labels.add(findText(v,4));
                }
                cache.hidden=BottomNavigationRules.hidden(host.on("enabled"),cache.types,hiddenKeys);
                barCaches.put(bar,cache);
            }
            List<View> views=cache.views;
            List<String> types=cache.types;
            boolean[] hidden=cache.hidden;
            int visMask=0,selMask=0,extraVis=0;
            for(int i=0;i<views.size()&&i<30;i++){
                View v=views.get(i);
                if(v.getVisibility()==View.VISIBLE){
                    visMask|=1<<i;
                    if(iconsOnly&&!hidden[i]&&LegacyTabIcons.hasVisibleLabel(v))extraVis|=1<<i;
                }
                android.widget.TextView tv=cache.labels.get(i);
                if(v.isSelected()||(tv!=null&&tv.isSelected()))selMask|=1<<i;
            }
            long now=android.os.SystemClock.uptimeMillis();
            boolean dark;
            if(!rebuild&&extraVis==0&&cache.lastSelectedMask==selMask&&cache.lastVisMask==visMask&&cache.lastDarkCheckMs>=0L&&now-cache.lastDarkCheckMs<250L){
                dark=cache.lastDark;
            }else{
                dark=isBarDark(bar,cache.labels);
                cache.lastDarkCheckMs=now;
            }
            if(!rebuild&&extraVis==0&&cache.lastDark==dark&&cache.lastSelectedMask==selMask&&cache.lastVisMask==visMask){
                return false;
            }
            boolean changed=false;
            int iconCount=0;
            for(int i=0;i<views.size();i++){
                View view=views.get(i);
                if(hidden[i]){
                    if(view.getVisibility()!=View.GONE){originals.put(view,view.getVisibility());view.setVisibility(View.GONE);changed=true;}
                }else{
                    Integer original=originals.remove(view);
                    if(original!=null&&view.getVisibility()==View.GONE){view.setVisibility(original);changed=true;}
                    if(legacyIcons){
                        Object button=cache.rawButtons.get(i);
                        if(iconsOnly)LegacyTabIcons.suppressBadge(module,button,view,true);
                        android.widget.TextView tv=cache.labels.get(i);
                        boolean checked=view.isSelected()||(tv!=null&&tv.isSelected());
                        if(LegacyTabIcons.applyToButton(button,view,types.get(i),checked,dark,iconsOnly,iconSizeDp))iconCount++;
                    }
                }
            }
            if(legacyIcons)LegacyTabIcons.ensureBarHeight(bar,LegacyTabIcons.minBarHeightDp(iconsOnly,iconSizeDp));
            cache.lastDark=dark;cache.lastSelectedMask=selMask;cache.lastVisMask=visMask;
            if(iconCount>0){
                String msg="Legacy tab icons applied: count="+iconCount+" dark="+dark+" iconsOnly="+iconsOnly+" size="+iconSizeDp+"dp";
                if(!msg.equals(cache.lastIconLog)){cache.lastIconLog=msg;host.log(msg);}
            }
            if(changed)host.log("Bottom navigation visibility applied before draw");
            return changed;
        }catch(Throwable error){failure("visibility",error);return false;}
    }
    private boolean isBarDark(View bar,List<android.widget.TextView> labels){
        Boolean hostNight=HostTheme.hostNightOrNull(bar.getContext());
        if(Boolean.TRUE.equals(hostNight))return true;
        for(android.widget.TextView tv:labels){
            if(tv!=null&&tv.isSelected()){
                int c=tv.getCurrentTextColor();
                double lum=(0.2126*android.graphics.Color.red(c)+0.7152*android.graphics.Color.green(c)+0.0722*android.graphics.Color.blue(c))/255.0;
                return lum>0.65;
            }
        }
        return hostNight!=null?false:(bar.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
    private android.widget.TextView findText(View v,int depth){
        if(v==null||depth<0)return null;
        if(v instanceof android.widget.TextView tv)return tv;
        if(v instanceof android.view.ViewGroup g){for(int i=0;i<g.getChildCount();i++){android.widget.TextView hit=findText(g.getChildAt(i),depth-1);if(hit!=null)return hit;}}
        return null;
    }
    private void failure(String phase,Throwable error){host.log("Bottom navigation "+phase+" failed: "+PrivacyRules.errorType(error));}
    private final class DrawGuard implements View.OnAttachStateChangeListener,ViewTreeObserver.OnPreDrawListener {
        private final View bar;private ViewTreeObserver observer;
        DrawGuard(View bar){this.bar=bar;}
        @Override public void onViewAttachedToWindow(View attached){
            apply(bar);observer=bar.getViewTreeObserver();if(observer.isAlive())observer.addOnPreDrawListener(this);
        }
        @Override public void onViewDetachedFromWindow(View detached){
            if(observer!=null&&observer.isAlive())observer.removeOnPreDrawListener(this);observer=null;
        }
        @Override public boolean onPreDraw(){return !apply(bar);}
    }
}
