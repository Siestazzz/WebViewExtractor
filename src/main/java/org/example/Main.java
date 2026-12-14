package org.example;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Supervisor enforces a wall-clock deadline even if a library fails to cooperate. */
public class Main {
    static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
    static final Gson COMPACT_JSON=new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    static long reportWriteNanos,reportWrites;
    public static void main(String[] args) throws Exception {
        if(Arrays.asList(args).contains("--legacy")||Arrays.asList(args).contains("--read-apk-only")){LegacyMain.main(args);return;}
        Map<String,String> options=options(args);
        Path apk=Path.of(required(options,"--apkpath")).toAbsolutePath();
        if(!Files.isRegularFile(apk))throw new IllegalArgumentException("APK not found: "+apk);
        int hard=number(options,"--hard-seconds",600),target=number(options,"--target-seconds",300);
        int analysisWorkers=analysisWorkers(options);
        if(target>hard)throw new IllegalArgumentException("target seconds must not exceed hard seconds");
        Path out=Path.of(options.getOrDefault("--out","output/"+Util.apkTag(apk))).toAbsolutePath();Files.createDirectories(out);
        if(options.containsKey("--worker")){worker(apk,out,target,hard,analysisWorkers);return;}
        long start=System.nanoTime();Path report=out.resolve("capabilities.json");
        write(report,Map.of("schema_version",1,"status","starting","apk",apk.toString(),"activities",List.of(),"unattributed",List.of()));
        List<String> cmd=workerCommand(apk,out,target,hard,analysisWorkers);
        Process process=new ProcessBuilder(cmd).inheritIO().start();
        Thread shutdown=new Thread(()->{process.descendants().forEach(ProcessHandle::destroyForcibly);process.destroyForcibly();});Runtime.getRuntime().addShutdownHook(shutdown);
        boolean done=process.waitFor(Math.max(1,hard-2),TimeUnit.SECONDS);
        if(!done){process.destroy();if(!process.waitFor(250,TimeUnit.MILLISECONDS))process.destroyForcibly();}
        Runtime.getRuntime().removeShutdownHook(shutdown);
        JsonObject finalReport;
        try(Reader r=Files.newBufferedReader(report)){finalReport=JsonParser.parseReader(r).getAsJsonObject();}
        if(!done)finalReport.addProperty("status","timeout");else if(process.exitValue()!=0)finalReport.addProperty("status","failed");
        if(!done||process.exitValue()!=0){JsonArray issues=finalReport.has("diagnostics")?finalReport.getAsJsonArray("diagnostics"):new JsonArray();issues.add(!done?"supervisor_hard_deadline":"worker_exit_code:"+process.exitValue());finalReport.add("diagnostics",issues);}
        finalReport.addProperty("wall_seconds",(System.nanoTime()-start)/1e9);finalReport.addProperty("target_seconds",target);finalReport.addProperty("hard_seconds",hard);
        write(report,finalReport);
        System.out.println("Wrote: "+report+" status="+finalReport.get("status"));
        if(!done||process.exitValue()!=0)System.exit(2);
    }
    static int analysisWorkers(Map<String,String> options){
        int workers=number(options,"--analysis-workers",Math.min(8,Runtime.getRuntime().availableProcessors()));
        if(workers>8)throw new IllegalArgumentException("--analysis-workers must be between 1 and 8");return workers;
    }
    static List<String> workerCommand(Path apk,Path out,int target,int hard,int analysisWorkers){
        return new ArrayList<>(List.of(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-Xmx"+Runtime.getRuntime().maxMemory(),"-XX:ActiveProcessorCount="+Runtime.getRuntime().availableProcessors(),"-cp",System.getProperty("java.class.path"),Main.class.getName(),"--worker","--apkpath",apk.toString(),"--out",out.toString(),"--target-seconds",String.valueOf(target),"--hard-seconds",String.valueOf(Math.max(1,hard-5)),"--analysis-workers",String.valueOf(analysisWorkers)));
    }
    static void worker(Path apk,Path out,int target,int hard,int analysisWorkers) throws Exception {
        long start=System.nanoTime(),deadline=start+hard*1_000_000_000L;Map<String,Object> metrics=new LinkedHashMap<>();
        String hash;try(InputStream stream=Files.newInputStream(apk)){MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] b=new byte[1024*1024];int n;while((n=stream.read(b))!=-1)digest.update(b,0,n);hash=HexFormat.of().formatHex(digest.digest());}
        metrics.put("hash_seconds",(System.nanoTime()-start)/1e9);
        long inventoryStart=System.nanoTime();ApkInventory inventory=ApkInventory.read(apk);
        metrics.put("inventory_seconds",(System.nanoTime()-inventoryStart)/1e9);
        metrics.put("layout_resource_ids",inventory.layoutResources.size());metrics.put("layout_xml_files",inventory.layoutRoots.size());
        write(out.resolve("capabilities.json"),Map.of("schema_version",1,"status","indexing","apk_sha256",hash,"package",inventory.packageName,"version",inventory.version,"activities",List.of(),"unattributed",List.of(),"diagnostics",List.of("index_not_finished")));
        JimpleFlow jimple=JimpleFlow.start(apk);
        long t=System.nanoTime();CapabilityIndex idx=new CapabilityIndex();idx.read(apk,deadline);
        if(jimple!=null){jimple.ready();idx.jimple=jimple;}
        metrics.put("platform_hierarchy_source",idx.platformSource);metrics.put("platform_hierarchy_classes",idx.platformParents.size());
        metrics.put("index_seconds",(System.nanoTime()-t)/1e9);metrics.put("classes",idx.classes.size());metrics.put("methods",idx.methods.size());metrics.put("instructions",idx.instructions);metrics.put("seed_methods",idx.seeds.size());metrics.put("relevant_methods",idx.relevant.size());metrics.put("manifest_activities",inventory.activities.size());
        metrics.put("index_stage_seconds",new LinkedHashMap<>(idx.indexStageSeconds));
        metrics.put("index_discovery_seconds",new LinkedHashMap<>(idx.discoverySeconds));
        metrics.put("index_discovery_decoded_methods",new LinkedHashMap<>(idx.discoveryDecodedMethods));
        System.out.println("Indexed: "+JSON.toJson(metrics));
        List<String> roots=new ArrayList<>(inventory.activities);
        if(roots.isEmpty())idx.classes.keySet().stream().filter(idx::activity).sorted().forEach(roots::add);
        // Direct seed hosts first; remaining hosts are still examined, not silently excluded.
        roots.sort(Comparator.comparingInt((String a)->idx.hierarchyMethods(a).stream().anyMatch(m->idx.seeds.contains(CapabilityIndex.key(m)))?0:1).thenComparing(a->a));
        try(ParallelActivityScheduler scheduler=new ParallelActivityScheduler(idx,inventory,roots,start,deadline,start+target*1_000_000_000L,analysisWorkers)){
        CapabilityEngine engine=scheduler.aggregate;
        ReportBudget exportBudget=new ReportBudget(deadline);
        long[] checkpoint={System.nanoTime()};
        engine.checkpoint=()->{
            long now=System.nanoTime();
            // Large reports pause every worker. Bound checkpoint overhead and
            // avoid writing another snapshot just before the final export.
            long interval=Math.clamp(exportBudget.maximumExportNanos*12,10_000_000_000L,30_000_000_000L);
            if(now-checkpoint[0]<interval||exportBudget.analysisNanos(now)<interval/2)return;
            if(jimple!=null)metrics.put("jimple",jimple.stats());
            updateCoverage(engine,roots,metrics);
            metrics.put("decoded_methods",engine.flow.decoded);metrics.put("refined_summaries",engine.flow.refined);metrics.put("elapsed_seconds",(now-start)/1e9);
            metrics.put("prior_report_write_seconds",reportWriteNanos/1e9);metrics.put("prior_report_writes",reportWrites);
            metrics.put("report_reserve_seconds",exportBudget.reserveNanos()/1e9);
            metrics.put("maximum_checkpoint_export_seconds",exportBudget.maximumExportNanos/1e9);
            try{write(out.resolve("capabilities.json"),engine.report(hash,"partial",metrics));}catch(IOException ex){throw new UncheckedIOException(ex);}
            exportBudget.observe(System.nanoTime()-now);
            checkpoint[0]=System.nanoTime();
        };
        metrics.put("target_seconds",target);metrics.put("worker_budget_seconds",hard);
        metrics.put("analysis_strategy","dex_index_parameterized_summaries");
        metrics.put("analysis_workers",analysisWorkers);metrics.put("shared_summary_cache",true);
        metrics.put("checkpoint_consistency","worker_quiescent_barrier");
        long initialExport=System.nanoTime();write(out.resolve("capabilities.json"),engine.report(hash,"partial",metrics));exportBudget.observe(System.nanoTime()-initialExport);
        metrics.put("scheduling","initial_pass_then_weighted_round_robin");
        metrics.put("productive_slice_streak_limit",3);
        metrics.put("exploratory_streak_policy","2 when exploratory > 4x productive, else 1");
        metrics.put("productive_streak_policy","1 when exploratory > 2x productive, 2 when exploratory > productive, else 3");
        metrics.put("scheduling_weight_unit","slices_not_elapsed_time");
        metrics.put("initial_slice_max_contexts",8);metrics.put("initial_slice_max_millis",50);
        metrics.put("deep_slice_max_contexts",150);metrics.put("deep_slice_max_millis",75);
        metrics.put("deep_slice_default_contexts",100);metrics.put("deep_slice_default_millis",50);
        metrics.put("deep_slice_boost","first phase with evidence");
        metrics.put("scheduling_stage","initial_pass");
        long initialStart=System.nanoTime();
        scheduler.initialPass(engine.checkpoint);
        metrics.put("initial_scan_seconds",(System.nanoTime()-initialStart)/1e9);
        metrics.put("initial_scan_barriers",scheduler.barriers);
        metrics.put("initial_pass_seconds",(System.nanoTime()-start)/1e9);
        metrics.put("scheduling_stage","deep_analysis");updateCoverage(engine,roots,metrics);
        long firstPassExport=System.nanoTime();write(out.resolve("capabilities.json"),engine.report(hash,"partial",metrics));exportBudget.observe(System.nanoTime()-firstPassExport);
        while(scheduler.pending()){
            long available=exportBudget.analysisNanos(System.nanoTime());if(available<=0)break;
            scheduler.deepEpoch(Math.min(10_000_000_000L,available),engine.checkpoint);
        }
        metrics.put("scheduling_stage",scheduler.finished()?(engine.states.values().stream().anyMatch(s0->s0.limited||s0.provisionalFacts>0)?"finished_with_limits":"finished"):System.nanoTime()>=deadline?"deadline":"report_reserve");
        metrics.put("report_reserve_seconds",exportBudget.reserveNanos()/1e9);
        metrics.put("maximum_checkpoint_export_seconds",exportBudget.maximumExportNanos/1e9);
        metrics.put("quiescent_barriers",scheduler.barriers);
        if(jimple!=null)metrics.put("jimple",jimple.stats());
        updateCoverage(engine,roots,metrics);
        metrics.put("elapsed_seconds",(System.nanoTime()-start)/1e9);metrics.put("decoded_methods",engine.flow.decoded);metrics.put("refined_summaries",engine.flow.refined);
        metrics.put("prior_report_write_seconds",reportWriteNanos/1e9);metrics.put("prior_report_writes",reportWrites);
        String status=scheduler.finished()&&engine.diagnostics.isEmpty()&&idx.diagnostics.isEmpty()?"complete":"partial";
        write(out.resolve("capabilities.json"),engine.report(hash,status,metrics));
        }
    }
    static void updateCoverage(CapabilityEngine engine,List<String> roots,Map<String,Object> metrics){
        metrics.put("started_activities",engine.states.size());
        metrics.put("initial_pass_activities",engine.states.values().stream().filter(s->s.initialPass).count());
        metrics.put("processed_activities",engine.states.values().stream().filter(s->s.done).count());
        metrics.put("traversal_finished_activities",engine.states.values().stream().filter(s->s.done&&!s.limited).count());
        metrics.put("budget_exhausted_activities",engine.states.values().stream().filter(s->s.done&&s.limited).count());
        metrics.put("pending_activities",engine.states.values().stream().filter(s->!s.done).count());
        metrics.put("not_started_activities",roots.size()-engine.states.size());
        long pending=engine.states.values().stream().filter(s->s.host!=null).count();
        metrics.put("peak_retained_hosts",Math.max(((Number)metrics.getOrDefault("peak_retained_hosts",0L)).longValue(),pending));
        metrics.put("retained_heap_entries",engine.states.values().stream().filter(s->s.host!=null).mapToLong(s->s.host.heap.size()).sum());
        metrics.put("queued_contexts",engine.states.values().stream().filter(s->s.host!=null).mapToLong(s->s.host.queue.size()).sum());
        metrics.put("discarded_contexts",engine.states.values().stream().mapToLong(s->s.discardedContexts).sum());
        metrics.put("provisional_facts",engine.states.values().stream().mapToLong(s->s.host==null?s.provisionalFacts:engine.remainingProvisional(s).size()).sum());
    }
    static void write(Path path,Object value)throws IOException{
        long start=System.nanoTime(),priorNanos=reportWriteNanos;
        boolean compactOutput=Set.of("capabilities.compact.json","capabilities.counts.json").contains(path.getFileName().toString());
        // Serialize the detailed object graph once for both projections.
        if(path.getFileName().toString().equals("capabilities.json")&&!(value instanceof JsonObject))
            value=JSON.toJsonTree(value);
        Path temp=path.resolveSibling(path.getFileName()+".tmp");
        try(Writer w=Files.newBufferedWriter(temp)){
            if(path.getFileName().toString().equals("capabilities.compact.json"))
                CompactReport.writeFormatted((JsonObject)value,w);
            else (compactOutput?COMPACT_JSON:JSON).toJson(value,w);
            if(compactOutput)w.write("\n");
        }
        try{Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}
        if(path.getFileName().toString().equals("capabilities.json")){
            JsonObject compact=CompactReport.project((JsonObject)value);
            write(path.resolveSibling("capabilities.compact.json"),compact);
            write(path.resolveSibling("capabilities.counts.json"),CompactReport.countsOnly(compact));
        }
        // The detailed report recursively writes both projections. Count their time
        // once, while preserving reportWrites as the number of individual files.
        long nestedNanos=reportWriteNanos-priorNanos;
        reportWriteNanos+=System.nanoTime()-start-nestedNanos;reportWrites++;
    }
    static Map<String,String> options(String[] args){
        Map<String,String> result=new LinkedHashMap<>();Set<String> allowed=Set.of("--apkpath","--out","--target-seconds","--hard-seconds","--worker","--pathcount","--analysis-workers");
        for(int i=0;i<args.length;i++){
            String key=args[i];if(!allowed.contains(key))throw new IllegalArgumentException("Unknown argument: "+key);
            if(key.equals("--worker")){result.put(key,"true");continue;}
            if(i+1==args.length)throw new IllegalArgumentException("Missing value: "+key);result.put(key,args[++i]);
        }return result;
    }
    static String required(Map<String,String> opts,String key){if(!opts.containsKey(key))throw new IllegalArgumentException("Missing "+key);return opts.get(key);}
    static int number(Map<String,String> opts,String key,int fallback){int n=Integer.parseInt(opts.getOrDefault(key,String.valueOf(fallback)));if(n<1)throw new IllegalArgumentException(key+" must be positive");return n;}
}
