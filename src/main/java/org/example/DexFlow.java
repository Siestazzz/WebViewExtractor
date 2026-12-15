package org.example;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.reference.*;
import org.jf.dexlib2.iface.value.*;
import org.jf.dexlib2.iface.instruction.*;

/** Shared symbolic values and caches for Jimple summaries keyed by DEX method ID. */
final class DexFlow {
    record V(String kind,String type,String id,String literal,List<V> args) {
        static V of(String k,String t,String id){return new V(k,t,id,null,List.of());}
        static V literal(String t,String value){return new V("literal",t,value,value,List.of());}
    }
    record Call(String method,int offset,List<V> args,boolean isStatic,boolean isSuper,boolean isDirect) {}
    record Write(String field,V receiver,V value) {}
    record Summary(List<Call> calls,List<Write> writes,List<V> returns,boolean branched,boolean truncated) {}
    static final V UNKNOWN=V.of("unknown",null,"unknown");
    final CapabilityIndex idx;
    final Map<String,Summary> cache=new java.util.concurrent.ConcurrentHashMap<>();
    record Refinement(List<V> probes,List<V> values,Summary summary) {}
    final Map<String,List<Refinement>> refinements=new ConcurrentHashMap<>();
    private enum Guard { NONE, NUMERIC, GENERAL, CLASS_FACTORY, SWITCH_FACTORY }
    private final Map<String,Guard> guards=new ConcurrentHashMap<>();
    private final Set<String> reportedRefinementBudget=ConcurrentHashMap.newKeySet();
    final long deadline;
    final Map<String,List<V>> baseGuardProbes=new ConcurrentHashMap<>();
    int decoded,refined;
    DexFlow(CapabilityIndex i,long deadline){idx=i;this.deadline=deadline;}
    static V union(V a,V b){
        if(a==null)return b;if(b==null||a==b||a.equals(b))return a;
        if(a.equals(UNKNOWN)||b.equals(UNKNOWN))return UNKNOWN;
        Set<V> vs=new LinkedHashSet<>();if(a.kind.equals("union"))vs.addAll(a.args);else vs.add(a);if(b.kind.equals("union"))vs.addAll(b.args);else vs.add(b);
        if(vs.size()>12)return UNKNOWN;
        return joined(a,b,vs);
    }
    static V joined(V a,V b,Collection<V> vs){
        String identity=vs.stream().map(v->v.kind+":"+v.type+":"+v.id).sorted().reduce("",(x,y)->x+"|"+y);
        return new V("union",Objects.equals(a.type,b.type)?a.type:null,"union:"+UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8)),null,List.copyOf(vs));
    }
    static List<V> alternatives(V v){return v.kind.equals("union")?v.args:List.of(v);}
    static V expr(String kind,String type,String id,List<V> args){
        for(V v:args)if(depth(v)>6)return V.of("unknown",type,"expression_depth");
        return new V(kind,type,id,null,List.copyOf(args));
    }
    static boolean collectionCopy(String id){
        return Set.of("Ljava/util/ArrayList;","Ljava/util/LinkedList;","Ljava/util/HashSet;","Ljava/util/LinkedHashSet;","Ljava/util/Vector;").stream()
            .anyMatch(owner->id.equals(owner+"-><init>(Ljava/util/Collection;)V"));
    }
    static int depth(V v){
        int max=0;
        for(V child:v.args)max=Math.max(max,1+depth(child));
        return max;
    }
    private final Map<String,Map<V,List<Call>>> allocationConstructors=new java.util.concurrent.ConcurrentHashMap<>();
    List<Call> constructors(Method method,V allocation){
        String id=idx.methodId(method);
        Map<V,List<Call>> byAllocation=allocationConstructors.computeIfAbsent(id,unused->{
            Map<V,List<Call>> entries=new HashMap<>();
            for(Call call:summary(method).calls())if(call.method().contains("-><init>(")&&!call.args().isEmpty())
                entries.computeIfAbsent(call.args().get(0),key->new ArrayList<>()).add(call);
            entries.replaceAll((key,value)->List.copyOf(value));
            return Map.copyOf(entries);
        });
        return byAllocation.getOrDefault(allocation,List.of());
    }
    Summary summary(Method m){
        String key=idx.methodId(m);Summary old=cache.get(key);if(old!=null)return old;
        // Base summarization never resolves calls recursively. Publish probes before the
        // summary, and keep the contextual resolver out of the cache's mapping function.
        return cache.computeIfAbsent(key,id->{
            Set<V> probes=new LinkedHashSet<>();
            Summary result=idx.jimple.summarize(this,m,probes);
            baseGuardProbes.put(id,List.copyOf(probes));
            synchronized(baseGuardProbes){decoded++;}
            return result;
        });
    }
    Summary summary(Method m,java.util.function.UnaryOperator<V> resolver){
        Summary base=summary(m);if(!base.branched()&&!ManifestProtocols.consumer(idx,m))return base;
        return refine(m,resolver,base);
    }
    private Guard classify(Method m,String key){
        int count=0;
        boolean contextual=false,numeric=false;
        for(Instruction instruction:m.getImplementation().getInstructions()){
            count++;
            switch(instruction.getOpcode()){
                case INSTANCE_OF,PACKED_SWITCH,SPARSE_SWITCH -> contextual=true;
                default -> numeric|=instruction.getOpcode().name.startsWith("if-");
            }
        }
        if(count<=500){
            if(contextual||ManifestProtocols.consumer(idx,m))return Guard.GENERAL;
            return numeric?Guard.NUMERIC:Guard.NONE;
        }
        if(classFactory(m)){
            if(count<=4096)return Guard.CLASS_FACTORY;
            idx.diagnostics.add("summary_class_factory_budget:"+key);
        }else if(switchFactory(m)){
            if(count<=4096)return Guard.SWITCH_FACTORY;
            idx.diagnostics.add("summary_switch_factory_budget:"+key);
        }
        return Guard.NONE;
    }
    private Summary refine(Method m,java.util.function.UnaryOperator<V> resolver,Summary base){
        String key=idx.methodId(m);
        Guard guard=guards.computeIfAbsent(key,k->classify(m,k));
        if(guard==Guard.NONE)return base;
        if(guard==Guard.SWITCH_FACTORY){
            Summary selected=idx.jimple.dispatch(this,m,key,resolver);
            if(selected!=null)return selected;
        }
        if(guard==Guard.CLASS_FACTORY&&baseGuardProbes.getOrDefault(key,List.of()).stream().noneMatch(v->!knownClass(v)&&knownClass(resolver.apply(v))))return base;
        if(guard==Guard.SWITCH_FACTORY&&baseGuardProbes.getOrDefault(key,List.of()).stream().noneMatch(v->number(v)==null&&number(resolver.apply(v))!=null))return base;
        // Ordinary integer/boolean guards need specialization only when this actual
        // context resolves a previously nonconstant operand. Unknown calls reuse base.
        if(guard==Guard.NUMERIC&&baseGuardProbes.getOrDefault(key,List.of()).stream()
                .noneMatch(v->{
                    if(number(v)!=null)return false;
                    V resolved=resolver.apply(v);
                    return number(resolved)!=null||knownClass(resolved)&&!knownClass(v);
                }))return base;
        List<Refinement> variants=refinements.computeIfAbsent(key,k->new java.util.concurrent.CopyOnWriteArrayList<>());
        // Guards can recursively evaluate another method. Keep hits lock-free
        // and use one reentrant monitor for misses to avoid lock-order cycles.
        int checked=0;
        for(Refinement variant:variants){
            if(matches(variant,resolver))return variant.summary;
            checked++;
        }
        synchronized(refinements){
            while(checked<variants.size()){
                Refinement variant=variants.get(checked++);
                if(matches(variant,resolver))return variant.summary;
            }
            // Retain the conservative summary when specialization would exceed its budget.
            if(variants.size()>=16){
                if(reportedRefinementBudget.add(key))idx.diagnostics.add("summary_refinement_budget:"+key);
                return base;
            }
            List<V> probes=new ArrayList<>(),values=new ArrayList<>();
            synchronized(baseGuardProbes){refined++;}
            Summary result=idx.jimple.refine(this,m,probes,values,resolver);
            if(result==null)return base;
            if(System.nanoTime()>=deadline)return result;
            variants.add(new Refinement(List.copyOf(probes),List.copyOf(values),result));return result;
        }
    }
    private static boolean matches(Refinement variant,java.util.function.UnaryOperator<V> resolver){
        for(int i=0;i<variant.probes.size();i++)
            if(!Objects.equals(resolver.apply(variant.probes.get(i)),variant.values.get(i)))return false;
        return true;
    }
    V invoke(MethodReference target,String op,int at,List<V> args,Map<Integer,Call> calls,
             Set<Write> writes,boolean metadataConsumer,java.util.function.UnaryOperator<V> resolver){
        boolean stat=op.startsWith("invoke-static");
        String targetKey=idx.methodId(target);Call previous=calls.get(at);
        if(previous!=null){for(int k=0;k<args.size();k++)args.set(k,union(previous.args.get(k),args.get(k)));}
        if(!stat&&collectionCopy(targetKey)&&args.size()==2)
            writes.add(new Write("$contentsAll",args.get(0),args.get(1)));
        if(!stat&&idx.collection(CapabilityIndex.cls(target.getDefiningClass()))&&args.size()==2){
            if(target.getName().equals("add"))writes.add(new Write("$contents",args.get(0),args.get(1)));
            if(target.getName().equals("addAll"))writes.add(new Write("$contentsAll",args.get(0),args.get(1)));
        }
        if(!stat&&idx.map(CapabilityIndex.cls(target.getDefiningClass()))&&target.getName().equals("put")&&target.getParameterTypes().equals(List.of("Ljava/lang/Object;","Ljava/lang/Object;"))&&args.size()==3)
            writes.add(new Write("$map_entry",args.get(0),expr("map_entry",null,"entry",List.of(args.get(1),args.get(2)))));
        if(!stat&&idx.map(CapabilityIndex.cls(target.getDefiningClass()))&&Set.of("remove","clear","replace","putAll","compute","computeIfAbsent","computeIfPresent","merge").contains(target.getName())&&!args.isEmpty())
            writes.add(new Write("$map_mutation:"+targetKey,args.get(0),UNKNOWN));
        calls.put(at,new Call(targetKey,at,List.copyOf(args),stat,op.startsWith("invoke-super"),op.startsWith("invoke-direct")));
        if(target.getName().equals("getSettings")&&idx.webview(CapabilityIndex.cls(target.getDefiningClass()))&&!args.isEmpty())return expr("settings",CapabilityIndex.cls(target.getReturnType()),"settings",List.of(args.get(0)));
        else if(!target.getReturnType().equals("V")){
            if(!stat&&args.size()==2&&targetKey.endsWith("->get(Ljava/lang/Object;)Ljava/lang/Object;")&&idx.map(CapabilityEngine.owner(targetKey))){
                V lookup=ClassRegistry.lookup(args.getFirst(),args.get(1));
                if(lookup!=null)return lookup;
            }
            String resultKind=(targetKey.equals(ReflectiveFactories.CLASS_NEW)||targetKey.equals(ReflectiveFactories.CONSTRUCTOR_NEW))?"return_reflective_factory:"+at:FragmentTransactions.begin(targetKey)?(op.startsWith("invoke-super")?"return_fragment_transaction_super:":"return_fragment_transaction:")+at:CapabilityIndex.fragmentFactory(targetKey)?"return_fragment_factory:"+at:target.getName().equals("inflate")&&!op.startsWith("invoke-direct")&&!op.startsWith("invoke-super")?"return_inflate:"+at:op.startsWith("invoke-super")?"return_super":op.startsWith("invoke-direct")?"return_direct":"return";
            if(metadataConsumer&&ManifestProtocols.pure(idx,targetKey)){
                V raw=new V((op.startsWith("invoke-super")?"return_manifest_native_super:":"return_manifest_native:")+at,CapabilityIndex.cls(target.getReturnType()),targetKey,null,List.copyOf(args));
                V resolved=resolver.apply(raw);return resolved.equals(UNKNOWN)?raw:resolved;
            }else return expr(resultKind,CapabilityIndex.cls(target.getReturnType()),targetKey,args);
        }
        return null;
    }
    static boolean knownClass(V value){return value.kind().equals("class")&&value.type()!=null;}
    /** Bounded forward Class selector factory; other large methods retain the base model. */
    static boolean classFactory(Method method){
        if(method.getParameterTypes().stream().noneMatch(p->p.toString().equals("Ljava/lang/Class;")))return false;
        boolean constant=false,branch=false;int count=0;
        for(Instruction instruction:method.getImplementation().getInstructions()){
            if(++count>4096)return constant&&branch; // no refinement beyond this explicit size boundary
            String opcode=instruction.getOpcode().name;
            if(opcode.equals("const-class"))constant=true;
            if(opcode.startsWith("if-")){
                if(!Set.of("if-eq","if-ne").contains(opcode)||!(instruction instanceof OffsetInstruction jump)||jump.getCodeOffset()<=0)return false;
                branch=true;
            }
            if(opcode.startsWith("goto")||opcode.contains("switch"))return false;
        }return constant&&branch;
    }
    static boolean switchFactory(Method method){
        if((method.getAccessFlags()&8)==0||!method.getReturnType().startsWith("L"))return false;
        int switches=0,count=0;boolean allocation=false,objectReturn=false;
        for(Instruction instruction:method.getImplementation().getInstructions()){
            if(++count>4096)return switches==1&&allocation&&objectReturn;
            String op=instruction.getOpcode().name;
            if(op.equals("new-instance"))allocation=true;if(op.equals("return-object"))objectReturn=true;
            if((op.startsWith("if-")||op.startsWith("goto"))&&instruction instanceof OffsetInstruction jump&&jump.getCodeOffset()<=0)return false;
            if(op.equals("packed-switch")||op.equals("sparse-switch")){if(++switches>1)return false;}
            if(instruction instanceof SwitchPayload payload&&payload.getSwitchElements().stream().anyMatch(element->element.getOffset()<=0))return false;
        }
        return switches==1&&allocation&&objectReturn;
    }
    static Boolean condition(String op,V left,V right){
        if(left.kind().equals("boxed_integer")&&Long.valueOf(0).equals(number(right))&&Set.of("if-eqz","if-nez","if-eq","if-ne").contains(op))return op.startsWith("if-ne");
        if(Set.of("if-eq","if-ne").contains(op)&&knownClass(left)&&knownClass(right))return op.equals("if-eq")==left.type().equals(right.type());
        Long a=number(left),b=number(right);
        if(a==null||b==null)return null;
        if(op.startsWith("if-eq"))return a.longValue()==b.longValue();if(op.startsWith("if-ne"))return a.longValue()!=b.longValue();
        if(op.startsWith("if-lt"))return a<b;if(op.startsWith("if-le"))return a<=b;if(op.startsWith("if-gt"))return a>b;if(op.startsWith("if-ge"))return a>=b;return null;
    }
    static Long number(V v){
        if(!v.kind().equals("literal"))return null;
        if("true".equals(v.literal()))return 1L;if("false".equals(v.literal()))return 0L;
        if(!"number".equals(v.type())&&!"boolean".equals(v.type()))return null;
        try{return Long.valueOf(v.literal());}catch(NumberFormatException ex){return null;}
    }
    static V encoded(EncodedValue e){
        if(e instanceof StringEncodedValue v)return V.literal("java.lang.String",v.getValue());
        if(e instanceof BooleanEncodedValue v)return V.literal("boolean",String.valueOf(v.getValue()));
        if(e instanceof IntEncodedValue v)return V.literal("number",String.valueOf(v.getValue()));
        if(e instanceof TypeEncodedValue v)return V.of("class",CapabilityIndex.cls(v.getValue()),v.getValue());
        return UNKNOWN;
    }
}
