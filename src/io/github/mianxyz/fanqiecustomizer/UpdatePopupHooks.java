package io.github.mianxyz.fanqiecustomizer;

import java.lang.reflect.Method;
import io.github.libxposed.api.XposedModule;

/** Handle selected automatic prompts before the host allocates a popup ticket. */
final class UpdatePopupHooks {
    private static final String MANAGER="com.dragon.read.component.biz.impl.update.UpdateManager";
    private static final String PROPERTIES="com.dragon.read.pop.IProperties";
    private static final String LISTENER="com.dragon.read.pop.IPopProxy$IListener";
    private static final String RUNNABLE="com.dragon.read.pop.IPopProxy$IRunnable";
    private static final String TICKET="com.dragon.read.pop.IPopProxy$IPopTicket";
    private final XposedModule module;
    private final FeatureHooks.Host host;
    private final ClassLoader loader;
    private Method propertyId;
    UpdatePopupHooks(XposedModule module,FeatureHooks.Host host,ClassLoader loader){this.module=module;this.host=host;this.loader=loader;}

    void install() {
        boolean update = host.on("hide_update_popup");
        boolean push = host.on(UpdatePopupRules.PUSH);
        if (!update && !push && !host.on(UpdatePopupRules.COUPON)) return;
        if (push) installPushGuide();
        if (update) {
            // Play builds do not ship the in-app updater. The shared queue still applies.
            try {
                Class.forName(MANAGER, false, loader);
                installUpdater();
            } catch (ClassNotFoundException ignored) {
                // No native update dialog in this edition.
            }
        }
        installPopupQueue();
    }

    // Only the novel push guide queries this adapter. Never change Android permission APIs.
    private void installPushGuide() {
        try {
            Class<?> adapter = Class.forName("com.dragon.read.push.novelpush.a0", false, loader);
            Class<?> contract = Class.forName("com.bytedance.ug.sdk.kmp.novel.push.api.IPushSettingsHost", false, loader);
            if (!contract.isAssignableFrom(adapter)) return;
            Method check = adapter.getDeclaredMethod("isPermissionGranted",
                    Class.forName("kotlin.coroutines.Continuation", false, loader));
            if (check.getReturnType() != Object.class || java.lang.reflect.Modifier.isStatic(check.getModifiers())) return;
            module.hook(check).intercept(chain -> {
                if (!host.on(UpdatePopupRules.PUSH)) return chain.proceed();
                host.log("Notification guide treated as enabled");
                return Boolean.TRUE;
            });
            host.log("Notification guide adapter registered");
        } catch (Throwable error) {
            host.log("Notification guide adapter unavailable: " + PrivacyRules.errorType(error));
        }
    }

    private void installUpdater() {
        // h is automatic presentation; the manual UpdateManager$b.a(int) dialog is separate.
        hook(MANAGER,"h","com.dragon.read.widget.dialog.DialogBase",new String[]{},args->{
            if(!host.on("hide_update_popup"))return Decision.pass();
            host.log("Automatic upgrade presentation suppressed");return Decision.stop(null);
        });
        // Reject eligibility too, so first-launch protection does not wait for this window.
        hook(MANAGER,"f","boolean",new String[]{PROPERTIES},args->{
            if(!blocked(args[0]))return Decision.pass();
            host.log("Automatic upgrade eligibility suppressed");return Decision.stop(false);
        });
        deoptimize(MANAGER,"a");
        deoptimize(MANAGER+"$a","b");
        deoptimize(MANAGER+"$c","a");
        deoptimize(MANAGER+"$c$a","subscribe");
        deoptimize(MANAGER+"$c$a$a","c");
    }
    private void installPopupQueue() {
        try {
            Method getter = HostSymbols.type(PROPERTIES, loader).getMethod("getID");
            if (getter.getReturnType() == String.class && !java.lang.reflect.Modifier.isStatic(getter.getModifiers()))
                propertyId = getter;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Older hosts still support enum matching.
        }
        for(String action:new String[]{RUNNABLE,"th0.b"})for(boolean origin:new boolean[]{false,true}) {
            String[] types=origin?new String[]{"android.app.Activity",PROPERTIES,action,LISTENER,"java.lang.String"}
                :new String[]{"android.app.Activity",PROPERTIES,action,LISTENER};
            hook("com.dragon.read.pop.PopProxy","popup",RUNNABLE.equals(action)?"void":TICKET,types,this::popup);
        }
        // Newer hosts can enter the final six-argument overload directly.
        try {
            Method terminal = HostSymbols.type("com.dragon.read.pop.PopProxy", loader).getDeclaredMethod(
                    "popup", android.app.Activity.class, HostSymbols.type(PROPERTIES, loader),
                    HostSymbols.type(RUNNABLE, loader), HostSymbols.type(LISTENER, loader), String.class, boolean.class);
            if (terminal.getReturnType() == void.class && !java.lang.reflect.Modifier.isStatic(terminal.getModifiers()))
                intercept(terminal, this::popup);
        } catch (Throwable error) {
            host.log("Optional popup overload unavailable: " + PrivacyRules.errorType(error));
        }
        hook("com.dragon.read.pop.PopProxy","enqueue","void",
            new String[]{"android.app.Activity",PROPERTIES,RUNNABLE,LISTENER,"java.lang.String"},this::popup);
    }
    private boolean blocked(Object properties) {
        if(!(properties instanceof Enum<?>))return false;
        Enum<?> pop=(Enum<?>)properties;
        return UpdatePopupRules.block(host.on("hide_update_popup"),HostSymbols.canonical(pop.getDeclaringClass().getName()),pop.name());
    }
    private Decision popup(Object[] args)throws Throwable {
        String key;
        if (args[1] instanceof Enum<?> pop) {
            key = UpdatePopupRules.setting(HostSymbols.canonical(pop.getDeclaringClass().getName()), pop.name());
        } else if (propertyId != null && propertyId.getDeclaringClass().isInstance(args[1])) {
            key = UpdatePopupRules.queueSetting((String) propertyId.invoke(args[1]));
        } else return Decision.pass();
        if (key == null || !host.on(key)) return Decision.pass();
        // The native popup rejection branch calls intercept; no ticket has been created yet.
        if(args[3]!=null)try{HostSymbols.type(LISTENER,loader).getMethod("intercept").invoke(args[3]);}
            catch(Throwable error){host.log("Popup rejection listener failed: "+PrivacyRules.errorType(error));}
        host.log("Popup suppressed: "+key);
        return Decision.stop(null);
    }
    private interface Before {Decision apply(Object[] args)throws Throwable;}
    private static final class Decision {
        final boolean stop;final Object result;
        private Decision(boolean stop,Object result){this.stop=stop;this.result=result;}
        static Decision pass(){return new Decision(false,null);}
        static Decision stop(Object result){return new Decision(true,result);}
    }
    private void intercept(Method method, Before before) {
        module.hook(method).intercept(chain -> {
            Object[] values = chain.getArgs().toArray();
            try {
                Decision decision = before.apply(values);
                if (decision.stop) return decision.result;
            } catch (Throwable error) {
                host.log("Prompt adaptation failed: " + method.getName() + " " + PrivacyRules.errorType(error));
            }
            return chain.proceed(values);
        });
    }
    private void hook(String className,String name,String returns,String[] types,Before before) {
        int installed=0;
        try {
            Class<?> type=HostSymbols.type(className,loader);
            for(Method method:type.getDeclaredMethods()) {
                if(!HostSymbols.matches(method,name)||!HostSymbols.name(returns).equals(method.getReturnType().getName())||method.getParameterCount()!=types.length)continue;
                boolean match=true;Class<?>[] args=method.getParameterTypes();
                for(int i=0;i<types.length;i++)match&=HostSymbols.name(types[i]).equals(args[i].getName());
                if(!match)continue;
                intercept(method, before);installed++;
            }
        }catch(Throwable error){host.log("Prompt hook unavailable: "+className+"."+name+" "+PrivacyRules.errorType(error));}
        host.log("Prompt hooks registered: "+className+"."+name+" = "+installed);
    }
    private void deoptimize(String className,String name) {
        try{for(Method method:HostSymbols.type(className,loader).getDeclaredMethods())if(HostSymbols.matches(method,name))module.deoptimize(method);}
        catch(Throwable error){host.log("Automatic upgrade caller adaptation unavailable: "+className+" "+PrivacyRules.errorType(error));}
    }
}
