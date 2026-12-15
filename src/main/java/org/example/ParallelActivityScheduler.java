package org.example;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Host ownership stays in fixed lanes; snapshots are read only after all lanes stop. */
final class ParallelActivityScheduler implements AutoCloseable {
    final List<String> roots;
    final List<Lane> lanes=new ArrayList<>();
    final CapabilityEngine aggregate;
    final ExecutorService executor;
    final long start,deadline,targetDeadline;
    final AtomicInteger attempted=new AtomicInteger();
    boolean quiescent=true;
    int barriers;
    static final class Lane {
        final CapabilityEngine engine;
        final List<String> roots=new ArrayList<>();
        final ArrayDeque<CapabilityEngine.ActivityState> productive=new ArrayDeque<>(),exploratory=new ArrayDeque<>();
        int productiveStreak,exploratoryStreak;
        int initialIndex;
        final Set<String> inheritedWork=new HashSet<>();
        boolean preferred(CapabilityEngine.ActivityState state){
            return hasEvidence(state)||inheritedWork.contains(state.activity);
        }
        Lane(CapabilityEngine engine){this.engine=engine;}
        boolean hasPending(){return !productive.isEmpty()||!exploratory.isEmpty();}
        static boolean hasEvidence(CapabilityEngine.ActivityState state){
            return !state.previousFacts.isEmpty()||state.host!=null&&(!state.host.facts.isEmpty()||state.host.queue.prioritySize()>0);
        }
        void offer(CapabilityEngine.ActivityState state){
            (preferred(state)?productive:exploratory).add(state);
        }
        // Reserve more turns for first evidence when unexplored hosts dominate.
        // Keep the 3:1 ceiling even when the productive queue is very large.
        static int streakLimit(int known,int unexplored){
            if(unexplored>known*2L)return 1;
            if(unexplored>known)return 2;
            return 3;
        }
        static int exploratoryLimit(int known,int unexplored){
            return unexplored>4L*known?2:1;
        }
        CapabilityEngine.ActivityState poll(){
            int known=productive.size(),unexplored=exploratory.size();
            boolean continueExploring=exploratoryStreak>0&&exploratoryStreak<exploratoryLimit(known,unexplored);
            if(known>0&&(unexplored==0||!continueExploring&&productiveStreak<streakLimit(known,unexplored))){
                exploratoryStreak=0;
                productiveStreak=Math.min(3,productiveStreak+1);return productive.remove();
            }
            productiveStreak=0;
            exploratoryStreak=Math.min(2,exploratoryStreak+1);
            return exploratory.remove();
        }
    }
    ParallelActivityScheduler(CapabilityIndex index,ApkInventory apk,List<String> roots,long start,long deadline,long targetDeadline,int workers){
        if(workers<1||workers>8)throw new IllegalArgumentException("analysis workers must be between 1 and 8");
        this.roots=List.copyOf(roots);this.start=start;this.deadline=deadline;this.targetDeadline=targetDeadline;
        DexFlow shared=index.takeDiscoveryFlow(deadline);
        aggregate=new CapabilityEngine(index,apk,deadline,shared);
        ApplicationBootstrap.State bootstrap=aggregate.applicationBootstrap();
        for(int i=0;i<workers;i++){var engine=new CapabilityEngine(index,apk,deadline,shared);engine.bootstrapState=bootstrap;lanes.add(new Lane(engine));}
        for(int i=0;i<roots.size();i++)lanes.get(i%workers).roots.add(roots.get(i));
        AtomicInteger ids=new AtomicInteger();
        executor=Executors.newFixedThreadPool(workers,task->{Thread thread=new Thread(task,"activity-analysis-"+ids.incrementAndGet());thread.setDaemon(true);return thread;});
    }
    void barrier(List<Callable<Void>> tasks)throws Exception {
        if(!quiescent)throw new IllegalStateException("Concurrent scheduler batch");
        quiescent=false;
        // Await every task, even after one failure, before any caller can read hosts.
        List<Future<Void>> futures=new ArrayList<>();Throwable failure=null;boolean interrupted=false;
        try{for(var task:tasks)futures.add(executor.submit(task));}
        catch(RuntimeException error){failure=error;}
        for(var future:futures){
            boolean complete=false;
            while(!complete)try{future.get();complete=true;}
            catch(InterruptedException error){interrupted=true;}
            catch(ExecutionException error){if(failure==null)failure=error.getCause();complete=true;}
        }
        quiescent=true;barriers++;refreshAggregate();
        if(interrupted){Thread.currentThread().interrupt();if(failure==null)failure=new InterruptedException("Interrupted while waiting for worker quiescence");}
        if(failure instanceof Error error)throw error;
        if(failure instanceof Exception error)throw error;
        if(failure!=null)throw new RuntimeException(failure);
    }
    void refreshAggregate(){
        if(!quiescent)throw new IllegalStateException("Snapshot while workers mutate hosts");
        aggregate.states.clear();aggregate.boundSites.clear();aggregate.diagnostics.clear();
        if(aggregate.bootstrapState!=null)aggregate.diagnostics.addAll(aggregate.bootstrapState.diagnostics());
        // Mirror the round-robin assignment while preserving manifest order.
        for(int i=0;i<roots.size();i++){
            String root=roots.get(i);
            var state=lanes.get(i%lanes.size()).engine.states.get(root);
            if(state!=null)aggregate.states.put(root,state);
        }
        // At a barrier, promote declared children of a host that reached a
        // concrete capability. Share only the scheduling hint, never facts,
        // field values, pending jobs or receivers. Do not propagate hints.
        for(Lane lane:lanes){
            var iterator=lane.exploratory.iterator();
            while(iterator.hasNext()){
                var child=iterator.next();
                var definition=aggregate.idx.classes.get(child.activity);
                if(definition==null||definition.getSuperclass()==null)continue;
                var parent=aggregate.states.get(CapabilityIndex.cls(definition.getSuperclass()));
                if(parent==null||parent.previousFacts.isEmpty()&&(parent.host==null||parent.host.facts.isEmpty())
                    &&(parent.completedReport==null||!(parent.completedReport.get("facts") instanceof Collection<?> facts)||facts.isEmpty()))continue;
                iterator.remove();
                lane.inheritedWork.add(child.activity);
                lane.productive.add(child);
            }
        }
        for(Lane lane:lanes){aggregate.boundSites.addAll(lane.engine.boundSites);aggregate.diagnostics.addAll(lane.engine.diagnostics);}
        Collections.sort(aggregate.diagnostics);
    }
    void initialPass(Runnable checkpoint)throws Exception {
        while(System.nanoTime()<deadline&&lanes.stream().anyMatch(lane->lane.initialIndex<lane.roots.size())){
            List<Callable<Void>> tasks=new ArrayList<>();
            for(Lane lane:lanes)if(lane.initialIndex<lane.roots.size())tasks.add(()->{
                // Amortize barriers without letting a busy lane defer checkpoints indefinitely.
                long stop=Math.min(deadline,System.nanoTime()+250_000_000L);
                int end=Math.min(lane.roots.size(),lane.initialIndex+16);
                while(lane.initialIndex<end&&System.nanoTime()<stop){
                    String root=lane.roots.get(lane.initialIndex++);int before=attempted.getAndIncrement();
                    long share=Math.max(1_000_000L,(Math.min(deadline,targetDeadline)-System.nanoTime())/Math.max(1,roots.size()-before));
                    var state=lane.engine.beginActivity(root);
                    lane.engine.advanceActivity(state,Math.min(50_000_000L,share),8);
                    state.initialPass=true;
                    if(!state.done)lane.offer(state);
                }
                return null;
            });
            barrier(tasks);checkpoint.run();
        }
    }
    boolean pending(){return lanes.stream().anyMatch(Lane::hasPending);}
    void deepEpoch(long durationNanos,Runnable checkpoint)throws Exception {
        long stop=Math.min(deadline,System.nanoTime()+durationNanos);List<Callable<Void>> tasks=new ArrayList<>();
        for(Lane lane:lanes)if(lane.hasPending())tasks.add(()->{
            while(lane.hasPending()&&System.nanoTime()<stop){
                var state=lane.poll();
                // Give reached capabilities enough time to replay with the
                // accumulated heap. Keep rotation and per-host caps unchanged.
                boolean firstPass=state.phase==0&&lane.preferred(state);
                long slice=firstPass?75_000_000L:50_000_000L;
                lane.engine.advanceActivity(state,Math.min(slice,Math.max(1,stop-System.nanoTime())),firstPass?150:100);
                if(!state.done)lane.offer(state);
            }return null;
        });
        barrier(tasks);checkpoint.run();
    }
    boolean finished(){return attempted.get()==roots.size()&&!pending();}
    @Override public void close(){executor.shutdownNow();}
}
