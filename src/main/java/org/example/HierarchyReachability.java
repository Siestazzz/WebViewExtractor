package org.example;

import java.util.*;
import org.jf.dexlib2.iface.ClassDef;

/** Exact union of subtype queries, without the classes x bases Cartesian product. */
final class HierarchyReachability {
    static Set<String> descendants(Map<String,ClassDef> classes,
                                   Map<String,List<String>> platformParents,
                                   Set<String> bases) {
        if(bases.isEmpty())return Set.of();
        Set<String> visited=descendants(children(classes,platformParents),bases);
        visited.retainAll(classes.keySet());return visited;
    }
    static Map<String,Set<String>> children(Map<String,ClassDef> classes,Map<String,List<String>> platformParents){
        Map<String,Set<String>> children=new HashMap<>();
        // APK definitions override SDK definitions exactly as CapabilityIndex.subtype does.
        for(var entry:platformParents.entrySet())if(!classes.containsKey(entry.getKey()))
            for(String parent:entry.getValue())edge(children,parent,entry.getKey());
        for(var entry:classes.entrySet()){
            ClassDef definition=entry.getValue();
            String parent=CapabilityIndex.cls(definition.getSuperclass());
            if(parent!=null)edge(children,parent,entry.getKey());
            for(String iface:definition.getInterfaces())edge(children,CapabilityIndex.cls(iface),entry.getKey());
        }
        return children;
    }
    static Set<String> descendants(Map<String,Set<String>> children,Set<String> bases){
        Set<String> visited=new HashSet<>();ArrayDeque<String> pending=new ArrayDeque<>(bases);
        while(!pending.isEmpty()){
            String type=pending.remove();if(!visited.add(type))continue;
            pending.addAll(children.getOrDefault(type,Set.of()));
        }
        return visited;
    }
    private static void edge(Map<String,Set<String>> children,String parent,String child){
        children.computeIfAbsent(parent,k->new HashSet<>()).add(child);
    }
}
