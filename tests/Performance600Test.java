package io.github.mianxyz.fanqiecustomizer;
import java.nio.file.*;
public final class Performance600Test {
 static String source(String n)throws Exception{return Files.readString(Path.of("src/io/github/mianxyz/fanqiecustomizer",n));}
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
 String m=source("ModuleHook.kt"),n=source("NativeUiHooks.java"),g=source("GlobalGlassSurfaces.java"),b=source("BookTools.java");
 int start=m.indexOf("private fun installAll");String entry=m.substring(start,m.indexOf("private fun installQuietly",start));
 String q=String.valueOf((char)34);
 check(entry.indexOf("if (!on("+q+"enabled"+q+"))")<entry.indexOf("installRest(app, ctx)"),"disabled exits before business registration");
 check(n.contains("if(host.on("+q+"hide_search_bar"+q+"))new DramaSearchVisibility"),"search-off has no search base hooks");
 check(!g.contains("View.class.getDeclaredMethod("+q+"draw"+q),"no global View.draw interception");
 String tick=g.substring(g.indexOf("private final Runnable tick="),g.indexOf("private void update(Activity"));
 check(!tick.contains("update(a)")&&!tick.contains("descendants("),"timer never discovers full tree");
 check(g.contains("s.dirty&&!ScrollWorkGate.busy(v)"),"only visible dirty idle surfaces refresh");
 check(b.contains("module.hook(m)")&&b.contains("unfolded.add(header)")&&b.contains("long readyAt=SystemClock.uptimeMillis();header.post(()->{"),"event-triggered immediate one-shot unfold");
 check(n.contains("hook("+q+"sd4.h"+q+","+q+"b"+q)&&n.contains("args[0]=filterCard(args[0],0)"),"list conversion filters copied card");
 for (String[] v : new String[][]{{"74332","ye4.h"},{"74532","wf4.h"},{"74732","ih4.h"},{"74932","ai4.h"},{"75117","cj4.h"}}) {
  HostSymbols.resetForTest();
  long code = Long.parseLong(v[0]);
  HostSymbolData.registerCurrent(Rules.TARGET, code);
  HostSymbols.initialize(Rules.TARGET, code, null, null);
  check(v[1].equals(HostSymbols.name("sd4.h")), "domestic converter " + code);
 }
 HostSymbols.resetForTest();
 System.out.println("Performance600Test passed (current-source structural checks; device checks separate)");
 }
}
