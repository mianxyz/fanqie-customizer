package io.github.mianxyz.fanqiecustomizer;
public final class BarInteractionRulesTest {
 public static void main(String[] args){
  if(BarInteractionRules.suspend(true,true,1,true,false))throw new AssertionError("normal");
  if(!BarInteractionRules.suspend(true,true,1,true,true))throw new AssertionError("edit child remains visible");
  if(!BarInteractionRules.suspend(false,true,1,true,false)||!BarInteractionRules.suspend(true,false,1,true,false)||!BarInteractionRules.suspend(true,true,.05f,true,false)||!BarInteractionRules.suspend(true,true,1,false,false))throw new AssertionError("host hidden/disabled/transparent/offscreen");
  if(BarInteractionRules.suspend(true,true,.051f,true,false))throw new AssertionError("alpha threshold");
  for (int n=1;n<=5;n++) {
   for (int i=0;i<n;i++) {
    float center=325f+(i+.5f)*1350f/n;
    float pos=BarInteractionRules.dragPosition(center,2000,1350,n);
    if(Math.abs(pos-i)>.001f)throw new AssertionError("centre "+n+"/"+i);
   }
   if(BarInteractionRules.dragPosition(-10,2000,1350,n)!=0 || BarInteractionRules.dragPosition(2500,2000,1350,n)!=n-1)throw new AssertionError("clamp");
  }
  if(BarInteractionRules.dragPosition(775,2000,1350,3)!=.5f)throw new AssertionError("continuous motion");
  if(BarInteractionRules.dragPosition(100,Float.NaN,1350,3)!=0f || BarInteractionRules.dragPosition(100,2000,Float.NaN,3)!=0f || BarInteractionRules.dragPosition(100,2000,Float.POSITIVE_INFINITY,3)!=0f)throw new AssertionError("non-finite drag");
  if(BarInteractionRules.releaseTab(Float.NaN,1,3,0,62)!=1 || BarInteractionRules.releaseTab(1f,1,3,Float.NaN,62)!=1)throw new AssertionError("non-finite release");
  if(BarInteractionRules.releaseTab(.1f,0,3,82,62)!=1 || BarInteractionRules.releaseTab(1.9f,2,3,-82,62)!=1
   ||BarInteractionRules.releaseTab(.05f,0,3,20,62)!=0 || BarInteractionRules.releaseTab(2,0,3,900,62)!=2
   ||BarInteractionRules.releaseTab(2,2,3,99,62)!=2 || BarInteractionRules.releaseTab(0,0,1,-99,62)!=0)throw new AssertionError("swipe target");
  int tint=BarInteractionRules.pillFill(false);
  int greenOnWhite=255-(255-((tint>>>8)&255))*(tint>>>24)/255;
  if(greenOnWhite>238 || (BarInteractionRules.pillStroke(false)>>>24)<48)throw new AssertionError("invisible on white");
  System.out.println("BarInteractionRulesTest passed");
 }
}
