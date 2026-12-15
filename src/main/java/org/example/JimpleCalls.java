package org.example;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import org.jf.dexlib2.iface.Method;
import soot.*;
import soot.jimple.*;
import soot.toolkits.scalar.HashSparseSet;
import static org.example.DexFlow.*;
import static org.example.CapabilityEngine.*;

/**
 * Per-APK Soot declarations and flow functions. Only unbound templates are
 * shared. Actual arguments, field effects and returned objects belong to a Host.
 */
final class JimpleCalls {
    private final Map<String,Optional<SootMethod>> declarations=new ConcurrentHashMap<>();
    private final Map<String,Optional<Method>> dispatch=new ConcurrentHashMap<>();
    private final Map<SootMethod,Formals> formals=new ConcurrentHashMap<>();
    final LongAdder resolved=new LongAdder(), fallback=new LongAdder(), returns=new LongAdder();

    SootMethod declaration(CapabilityIndex index,Method method){
        String id=index.methodId(method);
        var known=declarations.get(id);
        if(known!=null)return known.orElse(null);
        return declarations.computeIfAbsent(id,key->{
            try {return Optional.ofNullable(JimpleFlow.resolve(method));}
            catch(RuntimeException unavailable){return Optional.empty();}
        }).orElse(null);
    }

    // Walk the Soot superclass chain for a concrete receiver. The original
    // contract excludes interface default methods and speculative subtypes.
    Method virtual(CapabilityIndex index,String receiver,Method declared){
        String signature=index.methodId(declared);
        String key=desc(receiver)+signature.substring(signature.indexOf("->"));
        return dispatch.computeIfAbsent(key,k->{
            try {
                SootMethod target=declaration(index,declared);
                SootClass type=Scene.v().getSootClassUnsafe(receiver,false);
                if(target!=null&&type!=null){
                    Set<SootClass> seen=new HashSet<>();
                    while(type!=null&&!type.isPhantom()&&seen.add(type)&&index.classes.containsKey(type.getName())){
                        SootMethod concrete=type.getMethodUnsafe(target.getNumberedSubSignature());
                        if(concrete!=null){
                            Method result=index.methods.get(desc(type.getName())+"->"+CapabilityIndex.shape(declared));
                            if(result!=null&&result==index.resolve(k)){
                                resolved.increment();
                                return Optional.of(result);
                            }
                            break;
                        }
                        type=type.getSuperclassUnsafe();
                    }
                }
            } catch(RuntimeException unavailable){
                // A phantom or incomplete hierarchy must not discard an existing edge.
            }
            fallback.increment();
            return Optional.ofNullable(index.resolve(k));
        }).orElse(null);
    }

    private record Formals(List<IdentityRef> refs){
        static Formals from(SootMethod method){
            List<IdentityRef> slots=new ArrayList<>();
            if(!method.isStatic())slots.add(Jimple.v().newThisRef(method.getDeclaringClass().getType()));
            for(int i=0;i<method.getParameterCount();i++)
                slots.add(Jimple.v().newParameterRef(method.getParameterType(i),i));
            return new Formals(List.copyOf(slots));
        }
        V bind(int slot,List<V> actuals){
            IdentityRef ref=refs.get(slot);
            int index=ref instanceof ParameterRef p?p.getIndex()+(refs.getFirst() instanceof ThisRef?1:0):0;
            return actuals.get(index);
        }
    }

    V parameter(CapabilityIndex index,Job job,int slot){
        SootMethod method=declaration(index,job.method());
        if(method!=null){
            Formals frame=formals.computeIfAbsent(method,Formals::from);
            if(slot<frame.refs.size())return frame.bind(slot,job.args());
        }
        // The engine attaches non-Java callback/manifest markers after the formals.
        return job.args().get(slot);
    }

    private final Map<String,Boolean> containerReturns=new ConcurrentHashMap<>();
    private boolean container(CapabilityIndex index,Method target){
        return containerReturns.computeIfAbsent(index.methodId(target),key->{
            SootMethod method=declaration(index,target);
            String type=method==null?CapabilityIndex.cls(target.getReturnType()):JimpleFlow.Run.type(method.getReturnType());
            return index.collection(type)||index.map(type);
        });
    }

    V returnFlow(CapabilityEngine engine,CapabilityEngine.Host host,Job caller,V expression,List<V> arguments,
                 Collection<Method> targets,int depth,Set<String> visiting){
        V result=null;
        for(Method target:targets){
            if(!visiting.add(engine.idx.methodId(target)))continue;
            Job callee=new Job(target,arguments,caller.path(),true);
            Summary summary=engine.flow.summary(target,v->engine.guardValue(v,callee,host,0));
            engine.prepareLayouts(summary,callee,host,depth+1,visiting);
            if(!summary.writes().isEmpty()&&container(engine.idx,target))
                for(Write write:summary.writes()){
                    V receiver=engine.eval(write.receiver(),callee,host,depth+1,new HashSet<>(visiting));
                    V value=engine.eval(write.value(),callee,host,depth+1,new HashSet<>(visiting));
                    engine.applyWrite(host,write.field(),receiver,value);
                }
            Write lazy=engine.idx.jimple.lazyFields.get(engine.idx.methodId(target));
            if(lazy!=null&&host.heap.get(CapabilityEngine.heapKey(lazy.field(),lazy.receiver()))==null){
                V fresh=engine.eval(lazy.value(),callee,host,depth+1,new HashSet<>(visiting));
                if(fresh.kind().equals("object"))engine.applyWrite(host,lazy.field(),lazy.receiver(),fresh);
            }
            ReturnedFieldWrites.capture(summary,callee,engine,host,depth,visiting);
            for(V ret:summary.returns()){
                V resolved=engine.eval(ret,callee,host,depth+1,new HashSet<>(visiting));
                // Failure of one reflective return does not invalidate a
                // separately constructed alternative at the caller's join.
                if(resolved.equals(UNKNOWN)&&ret.kind().startsWith("return_reflective_factory:")
                    &&summary.returns().size()>1)
                    resolved=V.of("unknown",ret.type(),"unresolved_reflective_return");
                result=join(result,resolved);
            }
            returns.increment();
        }
        return result==null?V.of("unknown",expression.type(),expression.id()):result;
    }

    // Soot's flow set retains insertion order. Keep the legacy serialization and
    // widening boundary because object IDs and cache keys form part of the API.
    static V join(V left,V right){
        if(left==null)return right;
        if(right==null||left.equals(right))return left;
        if(left.equals(UNKNOWN)||right.equals(UNKNOWN))return UNKNOWN;
        var facts=new HashSparseSet<V>();
        for(V value:alternatives(left))facts.add(value);
        for(V value:alternatives(right))facts.add(value);
        return facts.size()>12?UNKNOWN:DexFlow.joined(left,right,facts.toList());
    }
}
