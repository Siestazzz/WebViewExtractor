package org.example;
import java.util.*;
import static org.example.ServiceConstructorArrayProbe.clazz;

final class HierarchyReachabilityFixture {
 static void run(){
  var index=new CapabilityIndex();
  // Platform bridge, APK shadowing, interface diamonds, cycles and isolated bases.
  index.platformParents.put("sdk.Middle",List.of("base.Root"));
  index.platformParents.put("shadow.Type",List.of("base.Root"));
  index.platformParents.put("sdk.CycleA",List.of("sdk.CycleB"));
  index.platformParents.put("sdk.CycleB",List.of("sdk.CycleA","base.Root"));
  add(index,"app.Child","sdk.Middle",List.of());
  add(index,"shadow.Type","other.Root",List.of());
  add(index,"app.ShadowChild","shadow.Type",List.of());
  add(index,"app.CycleChild","sdk.CycleA",List.of());
  add(index,"app.Left","base.Root",List.of());
  add(index,"app.Right","base.Root",List.of());
  add(index,"app.Diamond","java.lang.Object",List.of("app.Left","app.Right"));
  check(index,Set.of("base.Root"));check(index,Set.of("shadow.Type"));check(index,Set.of());
  check(index,Set.of("absent.Base","app.Diamond"));
  var random=new Random(71523);
  // Reproducible arbitrary directed graphs, including invalid cycles: queries must terminate.
  for(int i=0;i<120;i++)add(index,"random.C"+i,"random.C"+random.nextInt(120),List.of("random.C"+random.nextInt(120),"random.C"+random.nextInt(120)));
  index.subtypeCache.clear();
  for(int i=0;i<40;i++)check(index,Set.of("random.C"+random.nextInt(120),"base.Root"));
  if(!HierarchyReachability.descendants(index.classes,index.platformParents,Set.of("base.Root")).contains("app.Child"))throw new AssertionError("Lost platform bridge");
  if(HierarchyReachability.descendants(index.classes,index.platformParents,Set.of("base.Root")).contains("app.ShadowChild"))throw new AssertionError("Platform shadow edge leaked");
  System.out.println("HierarchyReachabilityFixture PASS: differential subtype union, platform bridge, shadowing, diamonds, cycles, absent/self/empty bases");
 }
 static void add(CapabilityIndex index,String type,String parent,List<String> interfaces){
  index.classes.put(type,clazz(desc(type),desc(parent),interfaces.stream().map(HierarchyReachabilityFixture::desc).toList(),List.of()));
 }
 static String desc(String type){return "L"+type.replace('.','/')+";";}
 static void check(CapabilityIndex index,Set<String> bases){
  Set<String> expected=new HashSet<>();
  for(String type:index.classes.keySet())for(String base:bases)if(index.subtype(type,base)){expected.add(type);break;}
  Set<String> actual=HierarchyReachability.descendants(index.classes,index.platformParents,bases);
  if(!actual.equals(expected))throw new AssertionError("Subtype union differs: "+bases+" expected="+expected+" actual="+actual);
 }
}
