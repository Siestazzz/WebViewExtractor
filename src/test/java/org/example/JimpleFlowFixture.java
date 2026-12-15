package org.example;

import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import org.jf.dexlib2.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.instruction.*;
import static org.example.CapabilitySelfTest.*;
import static org.example.DexFlow.*;

/** Standalone because Soot's scene is process-global. */
public final class JimpleFlowFixture {
    public static void main(String[] args) throws Exception {
        var path = Files.createTempFile("jimple-flow-", ".dex");
        try {
            check(DexFlow.number(DexFlow.V.literal(null,"1"))==null,"untyped literal");
            var caller = method(A,"copy",List.of("Ljava/lang/String;"),9,2,List.of(
                str(0,"a"),invoke(Opcode.INVOKE_STATIC,H,"save",List.of("Ljava/lang/String;"),"V",0),
                invoke(Opcode.INVOKE_STATIC,H,"save",List.of("Ljava/lang/String;"),"V",1),end()),false);
            var save = method(H,"save",List.of("Ljava/lang/String;"),9,1,List.of(end()),false);
            var branch = method(A,"branch",List.of("I"),9,1,List.of(
                new ImmutableInstruction21t(Opcode.IF_EQZ,0,5),
                invoke(Opcode.INVOKE_STATIC,H,"tick",List.of(),"V"),end()),false);
            var tick = method(H,"tick",List.of(),9,0,List.of(end()),false);
            var loop=method(A,"loop",List.of("I"),9,1,List.of(
                new ImmutableInstruction21t(Opcode.IF_EQZ,0,6),
                invoke(Opcode.INVOKE_STATIC,H,"tick",List.of(),"V"),
                new ImmutableInstruction10t(Opcode.GOTO,-5),end()),false);
            var select=method(A,"select",List.of("I"),9,1,List.of(
                new ImmutableInstruction31t(Opcode.PACKED_SWITCH,0,8),end(),
                invoke(Opcode.INVOKE_STATIC,H,"tick",List.of(),"V"),end(),
                new ImmutablePackedSwitchPayload(List.of(new ImmutableSwitchElement(7,4)))),false);
            var catching=new ImmutableMethod(A,"caught",List.of(),"V",9,Set.of(),Set.of(),
                new ImmutableMethodImplementation(1,List.of(
                    invoke(Opcode.INVOKE_STATIC,H,"tick",List.of(),"V"),end(),
                    new ImmutableInstruction11x(Opcode.MOVE_EXCEPTION,0),
                    invoke(Opcode.INVOKE_STATIC,H,"tick",List.of(),"V"),end()),
                    List.of(new ImmutableTryBlock(0,3,List.of(new ImmutableExceptionHandler("Ljava/lang/Exception;",4)))),List.of()));
            var echo=ServiceConstructorArrayProbe.method(H,"echo",List.of(W),W,1,2,
                List.of(new ImmutableInstruction11x(Opcode.RETURN_OBJECT,1)),false);
            var field=new ImmutableField(H,"value",W,1,null,Set.of(),Set.of());
            var store=method(H,"store",List.of(W),1,2,List.of(
                new ImmutableInstruction22c(Opcode.IPUT_OBJECT,1,0,field),end()),false);
            var load=ServiceConstructorArrayProbe.method(H,"load",List.of(),W,1,2,
                List.of(new ImmutableInstruction22c(Opcode.IGET_OBJECT,0,1,field),
                    new ImmutableInstruction11x(Opcode.RETURN_OBJECT,0)),false);
            var classes = List.of(clazz(A,"Ljava/lang/Object;",caller,branch,loop,select,catching),
                new ImmutableClassDef(H,1,"Ljava/lang/Object;",List.of(),null,Set.of(),List.of(field),
                    List.of(save,tick,echo,store,load)),clazz("Ltest/Child;",H));
            DexFileFactory.writeDexFile(path.toString(),new ImmutableDexFile(Opcodes.getDefault(),classes));
            long deadline = System.nanoTime()+60_000_000_000L;
            var idx = new CapabilityIndex();
            idx.read(path,deadline);
            var flow = new DexFlow(idx,deadline);
            var backend=idx.jimple;
            var result = flow.summary(caller);
            check(result.calls().size()==2 && result.calls().get(0).offset()==2 && result.calls().get(1).offset()==5,"DEX sites");
            check(result.calls().get(1).args().getFirst().kind().equals("param"),"parameter binding");
            var coldStats = backend.stats();
            check(flow.summary(caller)==result,"summary cache");
            check(flow.decoded == 1 && coldStats.equals(backend.stats()),"cache hit reran solver");
            check(flow.summary(branch).branched(),"branch retained");
            check(backend.stats().get("accepted")>=2,"Jimple results "+backend.stats());
            check(new DexFlow(idx,deadline).summary(caller).equals(result),"reload after release");
            var expired = new DexFlow(idx,System.nanoTime()-1);
            check(expired.summary(branch).truncated(),"expired budget accepted a complete summary");
            var snapshots = new java.util.LinkedHashMap<String,Summary>();
            var guarded = new java.util.LinkedHashMap<String,java.util.Map<Integer,Summary>>();
            for(var complex:List.of(branch,loop,select,catching)){
                var base=flow.summary(complex);
                String key=idx.methodId(complex);
                snapshots.put(key,base);
                check(base.branched()&&!base.truncated(),"base drift "+complex);
                if(complex==catching){
                    check(base.calls().size()==2,"catch edge discarded");
                    continue;
                }
                for(int n:List.of(0,7)){
                    java.util.function.UnaryOperator<V> guard=v->v.kind().equals("param")?V.literal("number",Integer.toString(n)):v;
                    var refined=flow.summary(complex,guard);
                    guarded.computeIfAbsent(key,k->new java.util.LinkedHashMap<>()).put(n,refined);
                    check(refined==flow.summary(complex,guard)&&!refined.truncated(),"guard drift "+complex+" / "+n);
                    check(refined.calls().isEmpty()==(n==0),"infeasible edge "+complex+" / "+n);
                }
            }
            check(backend.stats().get("refined")==6 && backend.stats().get("incompleteContexts")==0,"no Jimple context refinement "+backend.stats());
            var engine=new CapabilityEngine(idx,new ApkInventory(),deadline,flow);
            var receiver=V.of("object","test.Child","same-id");
            check(engine.virtualTarget(receiver.type(),echo)==idx.resolve(CapabilityIndex.key(echo)),"inherited target");
            for(String id:List.of("hostA","hostB")){
                var host=engine.new Host(id);
                var view=V.of("view","android.webkit.WebView",id);
                var job=new CapabilityEngine.Job(caller,List.of(view),List.of(id),false);
                var returned=engine.eval(expr("return",view.type(),CapabilityIndex.key(echo),List.of(receiver,view)),
                    job,host,0,new java.util.HashSet<>());
                check(returned.equals(view),"return flow crossed hosts");
                var storing=new CapabilityEngine.Job(store,List.of(receiver,returned),List.of(id),false);
                var write=flow.summary(store).writes().getFirst();
                check(write.field().equals(CapabilityIndex.field(field))&&flow.summary(load).returns().getFirst().id().equals(write.field()),
                    "field summaries differ");
                engine.applyWrite(host,write.field(),engine.eval(write.receiver(),storing,host,0,new java.util.HashSet<>()),
                    engine.eval(write.value(),storing,host,0,new java.util.HashSet<>()));
                var loaded=engine.eval(expr("return",view.type(),CapabilityIndex.key(load),List.of(receiver)),
                    job,host,0,new java.util.HashSet<>());
                check(view.equals(loaded),"getter returned a different host's view");
                check(view.equals(host.heap.get(CapabilityEngine.heapKey(H+"->value:"+W,receiver))),"field crossover");
                var other=V.of("view",view.type(),id+"2");
                engine.applyWrite(host,H+"->value:"+W,receiver,other);
                check(union(view,other).equals(host.heap.get(CapabilityEngine.heapKey(H+"->value:"+W,receiver))),"heap join drift");
            }
            check(backend.stats().get("returnFlows")==4&&backend.stats().get("virtualTargets")>=1,"Soot call path not used");
            // Concurrent misses must publish exactly one result per guard.
            int prior=flow.refined;
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(8)){
                var tasks=new java.util.ArrayList<java.util.concurrent.Callable<Summary>>();
                for(int i=0;i<64;i++){
                    int selector=i%4+1;
                    tasks.add(()->flow.summary(loop,v->v.kind().equals("param")
                        ?V.literal("number",Integer.toString(selector)):v));
                }
                var results=pool.invokeAll(tasks);
                for(int i=0;i<results.size();i++){
                    var summary=results.get(i).get();
                    check(summary==results.get(i%4).get()&&summary.calls().size()==1,"parallel context mismatch");
                }
            }
            check(flow.refined==prior+4,"duplicate concurrent specialization");
            V legacy=null,soot=null;
            for(int i=0;i<13;i++){
                var candidate=V.of("object","test.Child","object-"+i);
                legacy=union(legacy,candidate);
                soot=JimpleCalls.join(soot,candidate);
                check(legacy.equals(soot),"symbolic union order or widening changed");
            }
            check(soot.equals(UNKNOWN),"alternatives exceeded the widening limit");
            check(backend.stats().get("errors")==0,"unexpected conversion failure");
            check(backend.stats().get("reusedPlans")>=6,"context plans were not reused");
            var missing=method(A,"missing",List.of(),9,1,List.of(end()),false);
            check(flow.summary(missing).truncated()&&backend.stats().get("unresolved")==1,
                "missing Jimple declaration silently analyzed from DEX");
            // Rebuild the entire scene so neither the graph nor the summary cache is shared.
            // Reverse both orders to expose accidental dependence on earlier guard values.
            var freshIndex=new CapabilityIndex();
            freshIndex.read(path,deadline);
            var fresh=new DexFlow(freshIndex,deadline);
            for(String key:snapshots.reversed().keySet()){
                var method=freshIndex.methods.get(key);
                check(snapshots.get(key).equals(fresh.summary(method)),"fresh scene base drift "+key);
                if(!guarded.containsKey(key))continue;
                for(int n:List.of(7,0)){
                    var rebuilt=fresh.summary(method,v->v.kind().equals("param")
                        ?V.literal("number",Integer.toString(n)):v);
                    check(guarded.get(key).get(n).equals(rebuilt),"fresh scene guard drift "+key+" / "+n);
                }
            }
            check(fresh.refined==6,"fresh scene skipped a guard");
            duplicateDexNames();
            ParallelActivityFixture.run();
            System.out.println("JimpleFlowFixture PASS "+backend.stats());
        } finally {
            Files.deleteIfExists(path);
        }
    }
    private static void duplicateDexNames() throws Exception {
        var apk=Files.createTempFile("duplicate-dex-", ".apk");
        var dex=Files.createTempFile("part-", ".dex");
        try {
            var methods=new java.util.ArrayList<ImmutableMethod>();
            try(var zip=new java.util.zip.ZipOutputStream(Files.newOutputStream(apk))){
                for(String name:List.of("classes.dex","assets/lib/classes.dex","nested1_classes.dex")){
                    String owner="Ltest/Part"+methods.size()+";";
                    var m=method(owner,"run",List.of(),9,0,List.of(end()),false);
                    methods.add(m);
                    DexFileFactory.writeDexFile(dex.toString(),new ImmutableDexFile(Opcodes.getDefault(),
                        List.of(clazz(owner,"Ljava/lang/Object;",m))));
                    zip.putNextEntry(new java.util.zip.ZipEntry(name));
                    Files.copy(dex,zip);
                    zip.closeEntry();
                }
            }
            JimpleFlow.startScene(apk);
            for(var m:methods){
                var target=JimpleFlow.resolve(m);
                check(target!=null&&!target.retrieveActiveBody().getUnits().isEmpty(),"lost "+m);
            }
        }finally{
            Files.deleteIfExists(dex);
            Files.deleteIfExists(apk);
        }
    }
}
