package io.github.mianxyz.fanqiecustomizer;

import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Method;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.os.Bundle;

/** 屏蔽番茄内的卡片引导和直接发送给桌面的添加请求，不修改系统权限。 */
final class WidgetPromptHooks {
    /** 反汇编确证的桌面卡片路由动作。 */
    private static final String ACTION = "com.dragon.read.router.action.UgAppWidgetAction";

    private final XposedModule module;
    private final FeatureHooks.Host host;
    private final ClassLoader loader;

    WidgetPromptHooks(XposedModule module, FeatureHooks.Host host, ClassLoader loader) {
        this.module = module;
        this.host = host;
        this.loader = loader;
    }

    private boolean enabled() {
        return host.on("enabled") && host.on("hide_widget_prompt");
    }

    // 只处理当前番茄包自己的卡片，其他提供方以及快捷方式照常工作。
    static boolean suppressPin(boolean enabled, String caller, String provider) {
        return enabled && Rules.isTargetPackage(caller) && caller.equals(provider);
    }

    private int installPinRequest(String hostPackage) {
        try {
            Method pin = AppWidgetManager.class.getDeclaredMethod("requestPinAppWidget",
                    ComponentName.class, Bundle.class, PendingIntent.class);
            if (pin.getReturnType() != boolean.class) return 0;
            module.hook(pin).intercept(chain -> {
                Object target = chain.getArg(0);
                if (!(target instanceof ComponentName provider)
                        || !suppressPin(enabled(), hostPackage, provider.getPackageName())) {
                    return chain.proceed();
                }
                // 仅表示请求已处理。绝不触发添加成功回调，也不向桌面发请求。
                host.log("Widget pin prompt suppressed");
                return Boolean.TRUE;
            });
            return 1;
        } catch (Throwable error) {
            host.log("Widget pin hook unavailable: " + PrivacyRules.errorType(error));
            return 0;
        }
    }

    void install(String hostPackage) {
        if (!Rules.isTargetPackage(hostPackage) || !enabled()) return;
        int hits = installPinRequest(hostPackage);
        try {
            Class<?> cls = HostSymbols.type(ACTION,loader);
            for (Method m : cls.getDeclaredMethods()) {
                // 只挂执行入口 c(Context, c)：<init>/<clinit> 跳过。
                if (m.getReturnType() != void.class || !HostSymbols.matches(m,"c")) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length != 2) continue;
                if (!"android.content.Context".equals(params[0].getName())) continue;
                module.hook(m).intercept(chain -> {
                    if (!enabled()) return chain.proceed();
                    host.log("Widget prompt blocked");
                    return null;
                });
                hits++;
            }
        } catch (Throwable error) {
            host.log("Widget prompt route unavailable: " + PrivacyRules.errorType(error));
        }
        try {
            Class<?> widget=HostSymbols.type("ve3.s0",loader);
            for(Method m:widget.getDeclaredMethods()){
                boolean request=m.getReturnType()==boolean.class&&m.getParameterCount()==9&&HostSymbols.matches(m,"G");
                boolean route=m.getReturnType()==void.class&&m.getParameterCount()==5&&HostSymbols.matches(m,"j");
                if(!request&&!route)continue;
                module.hook(m).intercept(chain -> {
                    if (!enabled()) return chain.proceed();
                    host.log("Widget guide suppressed");
                    return request ? Boolean.FALSE : null;
                });
                hits++;
            }
        } catch (Throwable error) {
            host.log("Widget guide unavailable: " + PrivacyRules.errorType(error));
        }
        host.log("Widget prompt hooks: " + hits);
    }
}
