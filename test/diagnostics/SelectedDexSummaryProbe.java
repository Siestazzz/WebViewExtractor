package org.example;
import java.nio.file.*;import java.util.*;import org.jf.dexlib2.*;import org.jf.dexlib2.iface.*;import com.google.gson.*;
/** Selected method summaries from packaged DEX, no global capability traversal. */
public class SelectedDexSummaryProbe{
 static int count(Method method){int n=0;for(var instruction:method.getImplementation().getInstructions())n++;return n;}
 public static void main(String[]args)throws Exception{long start=System.nanoTime();var idx=new CapabilityIndex();var container=DexFileFactory.loadDexContainer(Path.of(args[0]).toFile(),Opcodes.getDefault());Set<String> selected=new HashSet<>(Arrays.asList(args).subList(2,args.length));List<Map<String,Object>> data=new ArrayList<>();
 for(String entry:container.getDexEntryNames()){for(ClassDef type:container.getEntry(entry).getDexFile().getClasses())if(selected.contains(CapabilityIndex.cls(type.getType()))){String name=CapabilityIndex.cls(type.getType());idx.classes.put(name,type);List<Method> methods=new ArrayList<>();for(var m:type.getMethods()){methods.add(m);idx.methods.put(CapabilityIndex.key(m),m);idx.byShape.computeIfAbsent(CapabilityIndex.shape(m),k->new ArrayList<>()).add(m);}idx.byClass.put(name,methods);}}
 var flow=new DexFlow(idx,System.nanoTime()+15_000_000_000L);for(String type:selected)for(Method method:idx.byClass.getOrDefault(type,List.of()))if(method.getImplementation()!=null){var sum=flow.summary(method);data.add(Map.of("method",CapabilityIndex.key(method),"access",method.getAccessFlags(),"summary",sum,"instruction_count",count(method)));}
 Map<String,Object> out=new LinkedHashMap<>();out.put("seconds",(System.nanoTime()-start)/1e9);out.put("class_names",idx.classes.keySet());out.put("methods",data);Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(out));}
}
