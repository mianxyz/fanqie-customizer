package io.github.mianxyz.fanqiecustomizer;

import android.view.View;
import dalvik.system.PathClassLoader;
import java.lang.reflect.*;
import java.util.*;

/** Device check with the APK's actual menu types. No activity or account required. */
public final class MineApiCheck {
    private static final class Flags implements NativeUiHooks.Host {
        final Set<String> selected = new HashSet<>();
        boolean tablet;
        public boolean on(String key) { return selected.contains(key); }
        public boolean tabletLayout() { return tablet; }
        public void forceHide(View v,String why) {}
        public void mineRoot(View v) {}
        public void log(String s) {}
        public void dataChanged() {}
    }

    private static Method resolve(String owner, String name, int count) throws Exception {
        List<Method> hits = new ArrayList<>();
        for (Method m : HostSymbols.type(owner).getDeclaredMethods())
            if (m.getParameterCount()==count && HostSymbols.matches(m,name)) hits.add(m);
        if (hits.size()!=1) throw new AssertionError(owner+" "+hits);
        return hits.get(0);
    }

    public static void main(String[] args) throws Throwable {
        long code=Long.parseLong(args[1]);
        ClassLoader loader=new PathClassLoader(args[2],ClassLoader.getSystemClassLoader().getParent());
        HostSymbolData.registerCurrent(args[0],code);
        HostSymbols.initialize(args[0],code,loader,null);
        Class<?> model=HostSymbols.type("sw3.d");
        Class<?> type=HostSymbols.type("com.dragon.read.component.biz.api.model.CardType");
        Method dispatch=resolve("sd4.c","g",1);
        Method convert=resolve("sd4.h","b",4);
        if (dispatch.getParameterTypes()[0]!=model || convert.getParameterTypes()[0]!=model ||
                convert.getReturnType()!=List.class || !Modifier.isStatic(convert.getModifiers()))
            throw new AssertionError(convert);
        Class<?> preview=Class.forName("com.dragon.read.component.biz.impl.mine.highfreq.TrebleDetailInfoLayout",false,loader);
        if (!android.view.ViewGroup.class.isAssignableFrom(preview) || preview.getDeclaredConstructors().length==0)
            throw new AssertionError(preview);
        Constructor<?> ctor=model.getDeclaredConstructor(type,List.class);
        ctor.setAccessible(true);
        Map<String,Object> kinds=new HashMap<>();
        for (Object value:type.getEnumConstants()) kinds.put(((Enum<?>)value).name(),value);
        String[] names={"VIDEO_BOOKING","MINE_LIKE","BOOK_DOWNLOAD","FEEDBACK_AND_HELP","MY_URGE_UPDATE"};
        int size=kinds.containsKey(names[4])?5:4;
        if ((size==5)!=(code>=74332)) throw new AssertionError("urge type");
        List<Object> items=new ArrayList<>();
        for (int i=0;i<size;i++) items.add(ctor.newInstance(Objects.requireNonNull(kinds.get(names[i])),null));
        Object coin=ctor.newInstance(Objects.requireNonNull(kinds.get("BOOK_COIN")),null);
        items.add(coin);
        Object parent=ctor.newInstance(Objects.requireNonNull(kinds.get("COMMON")),items);
        Field children=model.getField(HostSymbols.fieldName(model,"b"));
        Flags flags=new Flags();
        NativeUiHooks hooks=new NativeUiHooks(null,flags,loader);
        int tests=0;
        String[] keys={"mine_reservation","mine_like","mine_download","mine_help","mine_urge_update","pad_urge_update"};
        for (boolean tablet:new boolean[]{false,true}) {
            flags.tablet=tablet;
            for (int mask=0;mask<64;mask++) {
                flags.selected.clear();
                for (int i=0;i<keys.length;i++) if ((mask & (1<<i))!=0) flags.selected.add(keys[i]);
                List<Object> expected=new ArrayList<>();
                for (int i=0;i<size;i++) if ((mask & (1<<(i==4 && tablet?5:i)))==0) expected.add(items.get(i));
                expected.add(coin);
                Object copy=hooks.filterCard(parent,0);
                if (!expected.equals(children.get(copy)) || children.get(parent)!=items || items.size()!=size+1 ||
                        hooks.filterCard(copy,0)!=copy) throw new AssertionError("mask="+mask+" tablet="+tablet);
                tests++;
            }
        }
        String[] extraTypes={"VIDEO_CREATOR","READING_PREFERENCE","NOTE_CENTER","MY_FOLLOW","USER_GUIDE","DOUYIN_WALLET","ACTIVITY_CENTER","CSR_ENTRANCE"};
        String[] extraKeys={"video_creation","interest","notes","seen_people","guide","wallet","activity","public_welfare"};
        for (int i=0;i<extraTypes.length;i++) {
            Object option=ctor.newInstance(Objects.requireNonNull(kinds.get(extraTypes[i])),null);
            Object source=ctor.newInstance(kinds.get("COMMON"),List.of(option,coin));
            for (boolean tablet:new boolean[]{true,false}) for (boolean padKey:new boolean[]{true,false}) {
                flags.tablet=tablet;
                flags.selected.clear();
                flags.selected.add((padKey?"pad_":"phone_")+extraKeys[i]);
                Object copy=hooks.filterCard(source,0);
                if (!children.get(copy).equals(tablet==padKey?List.of(coin):List.of(option,coin)))
                    throw new AssertionError(extraTypes[i]);
                tests++;
            }
        }
        System.out.println("dispatch="+dispatch.getName()+" convert="+convert.getName()+" urge="+(size==5)+" verified="+tests);
    }
}
