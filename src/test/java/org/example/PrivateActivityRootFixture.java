package org.example;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.*;
import org.jf.dexlib2.immutable.*;
import static org.example.CapabilitySelfTest.*;

/** Private Activity helpers execute only through actual reached calls. */
final class PrivateActivityRootFixture {
 static void run()throws Exception {
  var called=method(A,"called",List.of(),2,4,List.of(make(0,W),make(1,B),str(2,"called"),invoke(Opcode.INVOKE_VIRTUAL,W,"addJavascriptInterface",List.of("Ljava/lang/Object;","Ljava/lang/String;"),"V",0,1,2),end()),false);
  var unused=method(A,"unused",List.of(),2,4,List.of(make(0,W),make(1,B),str(2,"unused"),invoke(Opcode.INVOKE_VIRTUAL,W,"addJavascriptInterface",List.of("Ljava/lang/Object;","Ljava/lang/String;"),"V",0,1,2),end()),false);
  var entry=method(A,"onCreate",List.of(),1,1,List.of(invoke(Opcode.INVOKE_DIRECT,A,"called",List.of(),"V",0),end()),false);
  Path path=Files.createTempFile("private-activity-entry-",".dex");
  try{
   DexFileFactory.writeDexFile(path.toString(),new ImmutableDexFile(Opcodes.getDefault(),List.of(clazz(A,"Landroid/app/Activity;",entry,called,unused),clazz(B,"Ljava/lang/Object;",method(B,"hello",List.of(),1,1,List.of(end()),true)))));
   long deadline=System.nanoTime()+20_000_000_000L;var index=new CapabilityIndex();index.read(path,deadline);var engine=new CapabilityEngine(index,new ApkInventory(),deadline);engine.analyzeActivity("test.AppActivity");
   @SuppressWarnings("unchecked")var facts=(List<Map<String,Object>>)engine.activities.get(0).get("facts");
   var bridges=facts.stream().filter(f->"bridge".equals(f.get("kind"))).toList();
   check(bridges.size()==1&&"called".equals(bridges.get(0).get("registration_name")),"Private helper was independently rooted or actual private call was lost: "+bridges);
  }finally{Files.deleteIfExists(path);}
 }
}
