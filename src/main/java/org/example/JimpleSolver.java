package org.example;

import java.util.*;
import soot.*;
import soot.jimple.*;
import soot.toolkits.graph.*;
import soot.toolkits.scalar.ForwardFlowAnalysis;
import static org.example.DexFlow.*;

/** Split guarded edges so the Soot solver can invalidate and revisit loop exits.
 * Exception handlers observe the state before a potentially throwing statement. */
final class JimpleSolver extends ForwardFlowAnalysis<JimpleSolver.Step,JimpleSolver.State> {
    static final class Step {
        final Stmt stmt;
        final Unit target;

        Step(Stmt stmt, Unit target) { this.stmt=stmt; this.target=target; }
    }
    static final class Graph extends HashMutableDirectedGraph<Step> {
        final Map<Unit,Step> entries=new IdentityHashMap<>();
        final Step start=new Step(null,null);
        @Override public List<Step> getHeads(){return List.of(start);}
        Graph(Body body){
            var normal=new BriefUnitGraph(body);
            addNode(start);
            for(Unit unit:body.getUnits()){
                Step entry=new Step(null,null);
                entries.put(unit,entry);
                addNode(entry);
            }
            addEdge(start,entries.get(body.getUnits().getFirst()));
            for(Unit unit:body.getUnits()){
                Stmt stmt=(Stmt)unit;
                for(Unit successor:normal.getSuccsOf(unit)){
                    Step transfer=new Step(stmt,successor);
                    addNode(transfer);
                    addEdge(entries.get(unit),transfer);
                    addEdge(transfer,entries.get(successor));
                }
            }
            for(Trap trap:body.getTraps()){
                for(Unit u=trap.getBeginUnit();u!=trap.getEndUnit();u=body.getUnits().getSuccOf(u))
                    addEdge(entries.get(u),entries.get(trap.getHandlerUnit()));
            }
        }
    }
    static final class State {
        boolean reachable;
        final Map<Integer,V> locals=new HashMap<>();
        @Override public boolean equals(Object other){
            return other instanceof State s && reachable==s.reachable && locals.equals(s.locals);
        }
        @Override public int hashCode(){return locals.hashCode()+(reachable?1:0);}
    }
    static final class Limit extends RuntimeException {}
    private final JimpleFlow.Run run;
    private int steps;
    private final Map<Step,Integer> visits=new IdentityHashMap<>();
    JimpleSolver(Graph graph,JimpleFlow.Run run){
        super(graph);
        this.run=run;
        doAnalysis();
    }
    @Override protected State newInitialFlow(){return new State();}
    @Override protected State entryInitialFlow(){var state=new State();state.reachable=true;return state;}
    @Override protected void copy(State source,State dest){
        if(source==dest)return;
        dest.reachable=source.reachable;
        dest.locals.clear();
        dest.locals.putAll(source.locals);
    }
    @Override protected void merge(State a,State b,State dest){
        if(!a.reachable){copy(b,dest);return;}
        if(!b.reachable){copy(a,dest);return;}
        var joined=new State();
        joined.reachable=true;
        for(var e:a.locals.entrySet())
            joined.locals.put(e.getKey(),JimpleCalls.join(e.getValue(),b.locals.getOrDefault(e.getKey(),UNKNOWN)));
        for(int key:b.locals.keySet())joined.locals.putIfAbsent(key,UNKNOWN);
        copy(joined,dest);
    }
    @Override protected void flowThrough(State in,Step step,State out){
        if(++steps>200000||visits.merge(step,1,Integer::sum)>24||System.nanoTime()>=run.flow.deadline)throw new Limit();
        copy(in,out);
        if(!in.reachable||step.stmt==null)return;
        if(!run.permitted(step.stmt,step.target,in.locals)){
            out.reachable=false;
            out.locals.clear();
        }else {
            // Local transfer must depend only on this edge's input, never on
            // partial effects collected on an earlier iteration of this loop.
            run.calls.clear();
            run.writes.clear();
            run.transfer(step.stmt,out.locals);
        }
    }
}
