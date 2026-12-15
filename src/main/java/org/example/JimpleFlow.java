package org.example;

import java.nio.file.Path;
import java.nio.file.Files;
import java.util.zip.*;
import java.util.*;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.LongAdder;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.iface.reference.TypeReference;
import soot.*;
import soot.jimple.*;
import soot.options.Options;
import java.util.function.UnaryOperator;
import static org.example.DexFlow.*;

/** One worker JVM per APK. Only the shared base-summary cache requests bodies. */
final class JimpleFlow {
    final JimpleCalls interprocedural=new JimpleCalls();
    // Retain only context-sensitive bodies. Host bindings never enter this cache.
    private record Plan(Body body,Map<Unit,Site> sites,JimpleSolver.Graph graph) {}
    private final Map<SootMethod,Plan> plans=new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger planUnits=new java.util.concurrent.atomic.AtomicInteger();
    private final LongAdder accepted=new LongAdder(), refined=new LongAdder(), solved=new LongAdder(),
        unsupported=new LongAdder(), unresolved=new LongAdder(), errors=new LongAdder(),
        reused=new LongAdder(), incompleteContexts=new LongAdder(), syntheticSites=new LongAdder();

    FutureTask<Void> start(Path apk){
        var setup=new FutureTask<Void>(()->{ startScene(apk);return null; });
        Thread.ofPlatform().daemon().name("soot-load").start(setup);
        return setup;
    }

    Map<String,Long> stats(){
        Map<String,Long> stats=new TreeMap<>();
        stats.put("dispatchHits",dispatchHits.sum());
        stats.put("plans",(long)plans.size());
        stats.put("virtualTargets",interprocedural.resolved.sum());
        stats.put("virtualFallback",interprocedural.fallback.sum());
        stats.put("returnFlows",interprocedural.returns.sum());
        stats.put("accepted",accepted.sum());
        stats.put("solved",solved.sum());
        stats.put("refined",refined.sum());
        stats.put("reusedPlans",reused.sum());
        stats.put("incompleteContexts",incompleteContexts.sum());
        stats.put("unsupported",unsupported.sum());
        stats.put("unresolved",unresolved.sum());
        stats.put("errors",errors.sum());
        stats.put("syntheticSites",syntheticSites.sum());
        return stats;
    }

    // Soot 4.6 keys dex entries by basename. Preserve every entry when a
    // secondary archive under assets/ shadows a root classes*.dex.
    static void startScene(Path apk) throws Exception {
        if(!apk.toString().endsWith(".dex")){
            try(ZipFile zip=new ZipFile(apk.toFile())){
                List<? extends ZipEntry> dex=zip.stream().filter(e->e.getName().endsWith(".dex")).toList();
                if(dex.stream().map(e->basename(e.getName())).distinct().count()!=dex.size()){
                    Path input=Files.createTempFile("soot-input-", ".apk");
                    try{
                        try(var out=new ZipOutputStream(Files.newOutputStream(input))){
                            Set<String> names=new HashSet<>();
                            for(ZipEntry e:dex)names.add(e.getName());
                            int n=0;
                            for(ZipEntry e:dex){
                                String name=e.getName();
                                if(!name.equals(basename(name))){
                                    do{name="nested"+(++n)+"_"+basename(e.getName());}while(!names.add(name));
                                }
                                ZipEntry copy=new ZipEntry(name);
                                copy.setMethod(ZipEntry.STORED);
                                copy.setSize(e.getSize());
                                copy.setCrc(e.getCrc());
                                out.putNextEntry(copy);
                                try(var in=zip.getInputStream(e)){in.transferTo(out);}
                                out.closeEntry();
                            }
                        }
                        loadScene(input);
                        return;
                    }finally{Files.deleteIfExists(input);}
                }
            }
        }
        loadScene(apk);
    }

    private static String basename(String path){return path.substring(path.lastIndexOf('/')+1);}

    private static void loadScene(Path apk) throws Exception {
        G.reset();
        Options options = Options.v();
        options.set_src_prec(Options.src_prec_apk);
        options.set_process_multiple_dex(true);
        options.set_keep_offset(true);
        options.set_process_dir(List.of(apk.toString()));
        options.set_whole_program(false);
        options.set_drop_bodies_after_load(false);
        options.set_allow_phantom_refs(true);
        options.set_output_format(Options.output_format_none);
        options.set_android_jars(Objects.requireNonNull(SootReader.androidJars(), "Set ANDROID_HOME").toString());
        Scene.v().loadNecessaryClasses();
    }

    static SootMethod resolve(Method method) {
        String owner = CapabilityIndex.cls(method.getDefiningClass());
        SootClass type = Scene.v().getSootClassUnsafe(owner,false);
        if (type == null || type.isPhantom()) return null;
        String shape = CapabilityIndex.shape(method);
        for (SootMethod candidate : type.getMethods()) {
            if (candidate.getName().equals(method.getName())
                    && shape.equals(candidate.getName() + AbstractJasminClass.jasminDescriptorOf(candidate.makeRef())))
                return candidate;
        }
        return null;
    }

    private final Map<String,Set<String>> readOnlyFields=new java.util.concurrent.ConcurrentHashMap<>();

    boolean closedReads(DexFlow flow,String field,String initializer){
        CapabilityIndex index=flow.idx;
        Set<String> readers=index.mapReaders.getOrDefault(field,Set.of());
        if(readers.isEmpty()||readers.size()>8||!index.fieldWriters.getOrDefault(field,Set.of()).equals(Set.of(initializer)))return false;
        for(String id:readers){
            Method method=index.methods.get(id);
            if(method==null||flow.summary(method).truncated()||!readOnlyFields.getOrDefault(id,Set.of()).contains(field))return false;
        }
        return true;
    }

    private final Map<String,Plan> dispatches=new java.util.concurrent.ConcurrentHashMap<>();
    private final LongAdder dispatchHits=new LongAdder();

    // A large switch fed by a final table has many selectors. Walk only a
    // uniquely determined path in the shared graph, without caching any
    // receiver, selector or contextual result.
    Summary dispatch(DexFlow flow,Method method,String id,UnaryOperator<V> resolver){
        Plan plan=dispatches.get(id);
        if(plan==null)return null;
        Run run=new Run(flow,method,plan.body);
        run.resolver=resolver;
        run.sites=plan.sites;
        Map<Integer,V> state=new HashMap<>();
        Unit u=plan.body.getUnits().getFirst();
        boolean selected=false;
        for(int step=0;step<64&&u!=null&&System.nanoTime()<flow.deadline;step++){
            Stmt st=(Stmt)u;
            if(st instanceof SwitchStmt sw){
                Long key=number(run.probe(run.value(sw.getKey(),state)));
                if(key==null||key<Integer.MIN_VALUE||key>Integer.MAX_VALUE)return null;
                u=sw.getTargetForValue(key.intValue());
                selected=true;
            }else if(st instanceof IfStmt branch){
                Unit next=plan.body.getUnits().getSuccOf(u);
                boolean take=run.permitted(st,branch.getTarget(),state);
                if(take==run.permitted(st,next,state))return null;
                u=take?branch.getTarget():next;
            }else if(st instanceof GotoStmt jump)u=jump.getTarget();
            else{
                run.transfer(st,state);
                if(st instanceof ReturnStmt&&selected){
                    dispatchHits.increment();
                    run.branched=true;
                    return run.finish();
                }
                if(st.branches()||!st.fallsThrough())return null;
                u=plan.body.getUnits().getSuccOf(u);
            }
        }
        return null;
    }
    final Map<String,Write> lazyFields=new java.util.concurrent.ConcurrentHashMap<>();
    private record Site(int offset,String opcode,MethodReference method) {}
    private static final Summary NO_BODY=new Summary(List.of(),List.of(),List.of(),false,false);
    private static Summary incomplete(Method method){
        return new Summary(List.of(),List.of(),"V".equals(method.getReturnType())?List.of():List.of(UNKNOWN),false,true);
    }

    Summary summarize(DexFlow flow,Method method,Set<V> probes){
        if(method.getImplementation()==null)return NO_BODY;
        Run run=analyze(flow,method,null);
        if(run==null){
            if(DexFlow.switchFactory(method)||DexFlow.classFactory(method)){
                // Preserve the large-factory diagnostic even if its Jimple
                // graph itself exceeds the solver budget.
                int count=0;
                for(var ignored:method.getImplementation().getInstructions())if(++count>4096){
                    flow.idx.diagnostics.add((DexFlow.classFactory(method)?"summary_class_factory_budget:":"summary_switch_factory_budget:")+flow.idx.methodId(method));
                    break;
                }
            }
            return incomplete(method);
        }
        probes.addAll(run.probes);
        if(!run.mapReads.isEmpty())readOnlyFields.put(flow.idx.methodId(method),run.readOnlyFields());
        Summary result=run.finish();
        run.recordLazyField(result);
        boolean table=!run.mapReads.isEmpty()&&run.body.getTraps().isEmpty()
            &&run.body.getUnits().size()>500&&DexFlow.switchFactory(method)
            &&run.sites.values().stream().noneMatch(site->site.opcode.startsWith("filled-new-array"));
        if(result.branched()&&!run.probes.isEmpty()&&(table||run.body.getUnits().size()<=500)){
            int count=run.body.getUnits().size();
            if(planUnits.addAndGet(count)>150000||
                plans.putIfAbsent(run.body.getMethod(),new Plan(run.body,run.sites,run.graph))!=null)
                planUnits.addAndGet(-count);
            else if(table)dispatches.put(flow.idx.methodId(method),plans.get(run.body.getMethod()));
        }
        accepted.increment();
        if(run.graph!=null)solved.increment();
        return result;
    }

    Summary refine(DexFlow flow,Method method,List<V> probes,List<V> values,UnaryOperator<V> resolver){
        // Include every guard observed during fixed-point iteration, even if
        // the last iteration no longer reaches that branch.
        var inputs=new LinkedHashMap<V,V>();
        Run run=analyze(flow,method,v->inputs.computeIfAbsent(v,resolver));
        if(run==null){incompleteContexts.increment();return null;}
        probes.addAll(inputs.keySet());
        values.addAll(inputs.values());
        refined.increment();
        return run.finish();
    }

    private Run analyze(DexFlow flow,Method method,UnaryOperator<V> resolver){
        if(System.nanoTime()>=flow.deadline)return null;
        SootMethod target=interprocedural.declaration(flow.idx,method);
        if(target==null){unresolved.increment();return null;}
        Plan plan=plans.get(target);
        try{
            Run run=new Run(flow,method,plan==null?target.retrieveActiveBody():plan.body);
            if(plan!=null){run.reuse(plan);reused.increment();}
            if(resolver!=null)run.resolver=resolver;
            if(!run.analyze()){unsupported.increment();return null;}
            return run;
        }catch(CapabilityEngine.RefreshExpired expired){throw expired;}catch(RuntimeException error){
            errors.increment();
            if(errors.sum()<=3)error.printStackTrace(System.err);
            return null;
        }finally{
            if(plan==null)target.releaseActiveBody();
        }
    }

    static final class Run {
        final DexFlow flow;
        final Method method;
        final Body body;
        Map<Unit,Site> sites = new IdentityHashMap<>();
        final Set<String> mapReads=new HashSet<>();
        final Map<Unit,List<Value>> filled=new IdentityHashMap<>();
        final Set<Unit> initializers=Collections.newSetFromMap(new IdentityHashMap<>());
        final Map<Local,Integer> locals = new IdentityHashMap<>();
        final Map<Integer,Call> calls = new TreeMap<>();
        final Set<Write> writes = new LinkedHashSet<>();
        final Set<V> probes = new LinkedHashSet<>();
        final boolean manifest;
        UnaryOperator<V> resolver=UnaryOperator.identity();
        V returned;
        boolean branched;

        Run(DexFlow flow, Method method, Body body) {
            this.flow = flow;
            this.method = method;
            this.body = body;
            manifest = ManifestProtocols.consumer(flow.idx, method);
            for (Local local : body.getLocals()) locals.put(local, locals.size());
        }

        // DEX is a source map only. Never discard a Jimple body because Soot
        // folded an unreachable call or introduced a temporary allocation.
        void mapSites(){
            var original=new HashMap<Integer,Map.Entry<String,Site>>();
            var arrays=new HashMap<String,ArrayDeque<Site>>();
            int offset=0;
            for(var ins:method.getImplementation().getInstructions()){
                String op=ins.getOpcode().name;
                // Constant folding must not turn a conditional initializer into
                // proof of an unconditional, immutable lookup table.
                if(op.startsWith("if-")||op.equals("packed-switch")||op.equals("sparse-switch"))branched=true;
                if(ins instanceof ReferenceInstruction r){
                    if(op.equals("sget-object")&&r.getReference() instanceof org.jf.dexlib2.iface.reference.FieldReference f
                            &&f.getType().endsWith("Map;")&&flow.idx.mapReaders.containsKey(CapabilityIndex.field(f)))
                        mapReads.add(CapabilityIndex.field(f));
                    if(op.startsWith("invoke-")&&r.getReference() instanceof MethodReference ref)
                        original.put(offset,Map.entry(CapabilityIndex.key(ref),new Site(offset,op,ref)));
                    if((op.equals("new-instance")||op.equals("new-array")||op.startsWith("filled-new-array"))
                            &&r.getReference() instanceof TypeReference t){
                        Site site=new Site(offset,op,null);
                        original.put(offset,Map.entry(t.getType(),site));
                        if(t.getType().startsWith("["))arrays.computeIfAbsent(t.getType(),k->new ArrayDeque<>()).add(site);
                    }
                }
                offset+=ins.getCodeUnits();
            }
            // Dexpler can omit position tags on synthesized array operations.
            // Recover offsets only when every occurrence of that type matches.
            Map<String,Integer> counts=new HashMap<>();
            if(!arrays.isEmpty())for(Unit u:body.getUnits())
                if(u instanceof AssignStmt a&&a.getRightOp() instanceof NewArrayExpr n)
                    counts.merge(desc(n.getType()),1,Integer::sum);
            arrays.entrySet().removeIf(e->counts.getOrDefault(e.getKey(),0)!=e.getValue().size());
            int synthetic=-1;
            for(Unit u:body.getUnits()){
                String id;
                InvokeExpr invoke=null;
                if(u instanceof Stmt st&&st.containsInvokeExpr()){
                    invoke=st.getInvokeExpr();
                    SootMethodRef ref=invoke.getMethodRef();
                    id=desc(ref.getDeclaringClass().getType())+"->"+ref.getName()+AbstractJasminClass.jasminDescriptorOf(ref);
                }else if(u instanceof AssignStmt a&&a.getRightOp() instanceof AnyNewExpr n)id=desc(n.getType());
                else continue;
                if(invoke==null&&arrays.containsKey(id)&&!arrays.get(id).isEmpty()){
                    Site site=arrays.get(id).remove();
                    sites.put(u,site);
                    continue;
                }
                var tag=(soot.tagkit.BytecodeOffsetTag)u.getTag("BytecodeOffsetTag");
                var entry=tag==null?null:original.remove(tag.getBytecodeOffset());
                if(entry!=null&&entry.getKey().equals(id)){
                    sites.put(u,entry.getValue());
                    continue;
                }
                flow.idx.jimple.syntheticSites.increment();
                if(invoke==null){sites.put(u,new Site(synthetic--,"new",null));continue;}
                SootMethodRef r=invoke.getMethodRef();
                String owner=desc(r.getDeclaringClass().getType());
                String op=invoke instanceof StaticInvokeExpr?"invoke-static":
                    invoke instanceof SpecialInvokeExpr?("<init>".equals(r.getName())||owner.equals(method.getDefiningClass())
                        ?"invoke-direct":"invoke-super"):"invoke-virtual";
                sites.put(u,new Site(synthetic--,op,new org.jf.dexlib2.immutable.reference.ImmutableMethodReference(
                    owner,r.getName(),r.getParameterTypes().stream().map(Run::desc).toList(),desc(r.getReturnType()))));
            }
        }

        // A final reference alone is insufficient. Reject aliases, field
        // copies, returned maps, argument escapes and every non-read operation.
        Set<String> readOnlyFields(){
            Map<Local,String> loads=new IdentityHashMap<>();
            Set<String> observed=new HashSet<>(),unsafe=new HashSet<>();
            for(Unit u:body.getUnits())if(u instanceof AssignStmt a&&a.getRightOp() instanceof StaticFieldRef f){
                String id=field(f);
                if(!mapReads.contains(id))continue;
                observed.add(id);
                if(!(a.getLeftOp() instanceof Local l)){unsafe.add(id);continue;}
                String previous=loads.put(l,id);
                if(previous!=null&&!previous.equals(id)){unsafe.add(previous);unsafe.add(id);}
            }
            for(Unit u:body.getUnits())for(ValueBox box:u.getUseBoxes()){
                if(!(box.getValue() instanceof Local l)||!loads.containsKey(l))continue;
                if(u instanceof Stmt stmt&&stmt.containsInvokeExpr()
                    &&stmt.getInvokeExpr() instanceof InstanceInvokeExpr call&&call.getBase()==l
                    &&!call.getArgs().contains(l)){
                    String sig=call.getMethodRef().getSubSignature().toString();
                    if(sig.equals("java.lang.Object get(java.lang.Object)")||sig.equals("boolean containsKey(java.lang.Object)")
                        ||sig.equals("int size()"))continue;
                }
                unsafe.add(loads.get(l));
            }
            observed.removeAll(unsafe);
            return Set.copyOf(observed);
        }

        // Dexpler expands filled-new-array into newarray and consecutive
        // stores. Capture all elements at allocation for demand-driven returns.
        void bindArrays(){
            for(var entry:sites.entrySet()){
                if(!entry.getValue().opcode.startsWith("filled-new-array"))continue;
                Unit unit=entry.getKey();
                if(!(unit instanceof AssignStmt assign)||!(assign.getRightOp() instanceof NewArrayExpr array)
                    ||!(array.getSize() instanceof IntConstant length)||length.value<0||length.value>256)continue;
                var items=new ArrayList<Value>();
                var stores=new ArrayList<Unit>();
                Unit next=unit;
                for(int i=0;i<length.value;i++){
                    next=body.getUnits().getSuccOf(next);
                    if(!(next instanceof AssignStmt store)||!(store.getLeftOp() instanceof ArrayRef slot)
                        ||slot.getBase()!=assign.getLeftOp()||!(slot.getIndex() instanceof IntConstant pos)
                        ||pos.value!=i||!next.getBoxesPointingToThis().isEmpty()
                        ||!(store.getRightOp() instanceof Immediate)||store.getRightOp()==assign.getLeftOp())break;
                    stores.add(next);
                    items.add(store.getRightOp());
                }
                if(items.size()==length.value){
                    filled.put(unit,items);
                    initializers.addAll(stores);
                }
            }
        }

        static String desc(Type t) { return AbstractJasminClass.jasminDescriptorOf(t); }
        static String type(Type t) { return CapabilityIndex.cls(desc(t)); }
        static String field(FieldRef f) {
            var r = f.getFieldRef();
            return desc(r.declaringClass().getType()) + "->" + r.name() + ":" + desc(r.type());
        }
        V receiver(FieldRef f, Map<Integer,V> state) {
            if (f instanceof InstanceFieldRef instance) return value(instance.getBase(), state);
            var owner = f.getFieldRef().declaringClass();
            return V.of("static",owner.getName(),desc(owner.getType()));
        }
        V probe(V v) { probes.add(v); return resolver.apply(v); }
        V value(Value v, Map<Integer,V> state) {
            if(v instanceof CaughtExceptionRef)return V.of("unknown","java.lang.Throwable","exception");
            if(v instanceof InstanceOfExpr test){
                V actual=probe(value(test.getOp(),state));
                if(actual.kind().equals("literal")&&"0".equals(actual.literal()))return V.literal("number","0");
                if(Set.of("host","object","new","class").contains(actual.kind())&&actual.type()!=null)
                    return V.literal("number",flow.idx.subtype(actual.type(),type(test.getCheckType()))?"1":"0");
                return UNKNOWN;
            }
            if (v instanceof Local l) return state.getOrDefault(locals.get(l),UNKNOWN);
            if (v instanceof ThisRef) return V.of("param",type(v.getType()),"0");
            if (v instanceof ParameterRef p)
                return V.of("param",type(p.getType()),Integer.toString(p.getIndex() + (body.getMethod().isStatic() ? 0 : 1)));
            if (v instanceof StringConstant c) return V.literal("java.lang.String",c.value);
            if (v instanceof NullConstant) return V.literal("number","0");
            if (v instanceof IntConstant c) return V.literal("number",Integer.toString(c.value));
            if (v instanceof LongConstant c) return V.literal("number",Long.toString(c.value));
            if (v instanceof ClassConstant c) return V.of("class",CapabilityIndex.cls(c.value),c.value);
            if (v instanceof FieldRef f) return expr("field",type(f.getType()),field(f),List.of(receiver(f,state)));
            if(v instanceof CastExpr c){
                V operand=value(c.getOp(),state);
                if(operand.equals(UNKNOWN))return UNKNOWN;
                return expr("cast",type(c.getCastType()),"cast",List.of(operand));
            }
            if (v instanceof ArrayRef a) return expr("array_element",null,"array_element",List.of(value(a.getBase(),state),value(a.getIndex(),state)));
            if (v instanceof BinopExpr b && (b instanceof XorExpr || b instanceof OrExpr || b instanceof AndExpr))
                return expr("int_binary","number",b instanceof XorExpr ? "xor" : b instanceof OrExpr ? "or" : "and",
                    List.of(value(b.getOp1(),state),value(b.getOp2(),state)));
            return UNKNOWN;
        }

        void transfer(Stmt st, Map<Integer,V> state) {
            if(initializers.contains(st))return;
            V result = null;
            if (st.containsInvokeExpr()) {
                var call = st.getInvokeExpr();
                var site = sites.get(st);
                var args = new ArrayList<V>();
                if (call instanceof InstanceInvokeExpr i) args.add(value(i.getBase(),state));
                for (Value arg : call.getArgs()) args.add(value(arg,state));
                result = flow.invoke(site.method,site.opcode,site.offset,args,calls,writes,manifest,this::probe);
            }
            if (st instanceof DefinitionStmt d) {
                Value right = d.getRightOp(), left = d.getLeftOp();
                if (right instanceof AnyNewExpr) {
                    String id = flow.idx.methodId(method) + "@" + sites.get(st).offset;
                    if(filled.containsKey(st))
                        result=expr("array",desc(right.getType()),id,filled.get(st).stream().map(v->value(v,state)).toList());
                    else result = right instanceof NewArrayExpr a
                        ? expr("array_new",desc(a.getType()),id,List.of(value(a.getSize(),state)))
                        : V.of("new",type(right.getType()),id);
                }
                if (result == null) result = value(right,state);
                if (left instanceof Local l) state.put(locals.get(l),result);
                else if (left instanceof FieldRef f) writes.add(new Write(field(f),receiver(f,state),result));
                else if (left instanceof ArrayRef a) writes.add(new Write("$element:" + value(a.getIndex(),state).literal(),value(a.getBase(),state),result));
            } else if (st instanceof ReturnStmt r) returned = JimpleCalls.join(returned,value(r.getOp(),state));
        }

        JimpleSolver.Graph graph;
        void reuse(Plan plan){
            sites=plan.sites;
            graph=plan.graph;

        }
        boolean analyze() {
            if(body.getUnits().isEmpty())return false;
            if(graph==null)mapSites();
            bindArrays();
            boolean linear=body.getTraps().isEmpty();
            if(linear)for(Unit u:body.getUnits())if(u.branches()){linear=false;break;}
            if(linear){
                Map<Integer,V> state=new HashMap<>();
                for(Unit u:body.getUnits()){
                    if(System.nanoTime()>=flow.deadline)return false;
                    transfer((Stmt)u,state);
                }
                return true;
            }
            if(body.getUnits().size()>4096)return false;
            if(graph==null)graph=new JimpleSolver.Graph(body);
            JimpleSolver solver;
            try { solver=new JimpleSolver(graph,this); }
            catch(JimpleSolver.Limit limit){return false;}
            // Drop intermediate fixed-point effects; summarize only reachable final states.
            calls.clear();writes.clear();returned=null;
            branched|=!body.getTraps().isEmpty();
            for(Unit u:body.getUnits()){
                var before=solver.getFlowBefore(graph.entries.get(u));
                if(before==null||!before.reachable)continue;
                var stmt=(Stmt)u;
                permitted(stmt,null,before.locals);
                transfer(stmt,new HashMap<>(before.locals));
            }
            return true;
        }

        boolean permitted(Stmt stmt,Unit successor,Map<Integer,V> state){
            if(stmt instanceof SwitchStmt sw){
                branched=true;
                Long key=number(probe(value(sw.getKey(),state)));
                return successor==null||key==null||key<Integer.MIN_VALUE||key>Integer.MAX_VALUE||
                    successor==sw.getTargetForValue(key.intValue());
            }
            if(stmt instanceof IfStmt branch && branch.getCondition() instanceof ConditionExpr test){
                branched=true;
                String op=test instanceof EqExpr?"if-eq":test instanceof NeExpr?"if-ne":
                    test instanceof LtExpr?"if-lt":test instanceof LeExpr?"if-le":test instanceof GtExpr?"if-gt":"if-ge";
                V left=probe(value(test.getOp1(),state)),right=value(test.getOp2(),state);
                if(test.getOp2() instanceof Local)right=probe(right);
                Boolean take=condition(op,left,right);
                return successor==null||take==null||successor==(take?branch.getTarget():body.getUnits().getSuccOf(stmt));
            }
            return true;
        }

        // A static getter that reads a single field, initializes it only
        // when null and returns that same field. Reject extra paths, writers,
        // side effects and alternate return values.
        void recordLazyField(Summary result){
            if(!body.getMethod().isStatic()||!method.getParameterTypes().isEmpty()||!body.getTraps().isEmpty()
                ||body.getUnits().size()>12||result.writes().size()!=1||result.returns().size()!=1||result.calls().size()!=1)return;
            Write w=result.writes().getFirst();
            V ret=result.returns().getFirst();
            Call ctor=result.calls().getFirst();
            String id=flow.idx.methodId(method);
            if(!w.receiver().kind().equals("static")||!w.value().kind().equals("new")
                ||!ret.kind().equals("field")||!ret.id().equals(w.field())
                ||!ctor.method().contains("-><init>(")||!ctor.args().getFirst().equals(w.value())
                ||!flow.idx.fieldWriters.getOrDefault(w.field(),Set.of()).equals(Set.of(id)))return;
            var units=body.getUnits();
            Unit first=units.getFirst();
            if(!(first instanceof AssignStmt read)||!(read.getRightOp() instanceof StaticFieldRef f)
                ||!field(f).equals(w.field())||!(units.getSuccOf(first) instanceof IfStmt branch)
                ||!(branch.getCondition() instanceof NeExpr test)||test.getOp1()!=read.getLeftOp()
                ||!(test.getOp2() instanceof NullConstant))return;
            Unit merge=branch.getTarget();
            if(!(merge instanceof AssignStmt load)||!(load.getRightOp() instanceof StaticFieldRef ref)
                ||!field(ref).equals(w.field())||!(units.getSuccOf(merge) instanceof ReturnStmt exit)
                ||exit.getOp()!=load.getLeftOp()||exit!=units.getLast())return;
            if(!(units.getPredOf(merge) instanceof AssignStmt store)||!(store.getLeftOp() instanceof StaticFieldRef written)
                ||!field(written).equals(w.field()))return;
            for(Unit u=units.getSuccOf(branch);u!=merge;u=units.getSuccOf(u))if(u==null||u.branches()||!u.fallsThrough())return;
            flow.idx.jimple.lazyFields.put(id,w);
        }
        Summary finish() {
            return new Summary(List.copyOf(calls.values()),List.copyOf(writes),
                returned==null ? List.of() : alternatives(returned),branched,false);
        }
    }
}
