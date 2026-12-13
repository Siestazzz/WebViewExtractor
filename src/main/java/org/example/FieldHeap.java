package org.example;

import java.util.*;

/** Per-host write overlay on an immutable startup heap, with indexed field queries. */
final class FieldHeap extends AbstractMap<String,DexFlow.V> {
 static final class Snapshot {
  static final Snapshot EMPTY=new Snapshot(Map.of());
  final Map<String,DexFlow.V> values;
  final Map<String,Map<String,DexFlow.V>> fields=new java.util.concurrent.ConcurrentHashMap<>();
  final java.util.concurrent.atomic.AtomicInteger fieldIndexScans=new java.util.concurrent.atomic.AtomicInteger();
  Snapshot(Map<String,DexFlow.V> values){this.values=Map.copyOf(values);}
  int size(){return values.size();}
  boolean isEmpty(){return values.isEmpty();}
  Set<String> keySet(){return values.keySet();}
  Map<String,DexFlow.V> fieldEntries(String field,Runnable checkBudget){
   if(values.isEmpty())return Map.of();
   return fields.computeIfAbsent(field,key->{
    Map<String,DexFlow.V> result=new HashMap<>();
    for(var entry:values.entrySet()){checkBudget.run();if(key.equals(field(entry.getKey())))result.put(entry.getKey(),entry.getValue());}
    fieldIndexScans.incrementAndGet();return Map.copyOf(result);
   });
  }
 }
 private Snapshot snapshot=Snapshot.EMPTY;
 private final Map<String,DexFlow.V> values=new HashMap<>();
 private final Set<String> removed=new HashSet<>();
 private final Map<String,Map<String,DexFlow.V>> fields=new HashMap<>();
 private int count;
 long fieldIndexScans;
 void installSnapshot(Snapshot snapshot){
  if(count!=0||!values.isEmpty()||!removed.isEmpty())throw new IllegalStateException("Snapshot requires an empty host heap");
  this.snapshot=Objects.requireNonNull(snapshot);count=snapshot.size();fields.clear();
 }
 Collection<DexFlow.V> valuesForField(String field){return valuesForField(field,()->{});}
 Collection<DexFlow.V> valuesForField(String field,Runnable checkBudget){
  Map<String,DexFlow.V> indexed=fields.get(field);
  if(indexed==null){
   indexed=new HashMap<>(snapshot.fieldEntries(field,checkBudget));fieldIndexScans++;
   for(String key:removed){checkBudget.run();indexed.remove(key);}
   for(var entry:values.entrySet()){checkBudget.run();if(field.equals(field(entry.getKey())))indexed.put(entry.getKey(),entry.getValue());}
   fields.put(field,indexed);
  }
  return Collections.unmodifiableCollection(indexed.values());
 }
 private static String field(String key){int split=key.lastIndexOf("::");return split<0?null:key.substring(split+2);}
 @Override public DexFlow.V get(Object key){DexFlow.V value=values.get(key);return value!=null?value:removed.contains(key)?null:snapshot.values.get(key);}
 @Override public boolean containsKey(Object key){return get(key)!=null;}
 @Override public int size(){return count;}
 @Override public DexFlow.V put(String key,DexFlow.V value){
  Objects.requireNonNull(key);Objects.requireNonNull(value);
  DexFlow.V previous=get(key);values.put(key,value);removed.remove(key);if(previous==null)count++;
  if(!fields.isEmpty()){var indexed=fields.get(field(key));if(indexed!=null)indexed.put(key,value);}
  return previous;
 }
 @Override public DexFlow.V remove(Object key){
  DexFlow.V previous=get(key);if(previous==null)return null;
  values.remove(key);if(snapshot.values.containsKey(key))removed.add((String)key);count--;
  if(key instanceof String text&&!fields.isEmpty()){var indexed=fields.get(field(text));if(indexed!=null)indexed.remove(key);}
  return previous;
 }
 @Override public void clear(){snapshot=Snapshot.EMPTY;values.clear();removed.clear();fields.clear();count=0;}
 // Iterate the merged view without copying the startup heap. Entries cannot mutate it.
 @Override public Set<Entry<String,DexFlow.V>> entrySet(){
  return Collections.unmodifiableSet(new AbstractSet<>(){
   @Override public int size(){return count;}
   @Override public Iterator<Entry<String,DexFlow.V>> iterator(){
    var base=snapshot.values.entrySet().iterator();var local=values.entrySet().iterator();
    return new Iterator<>(){
     Entry<String,DexFlow.V> next;
     @Override public boolean hasNext(){
      if(next!=null)return true;
      while(base.hasNext()){var entry=base.next();if(!removed.contains(entry.getKey())&&!values.containsKey(entry.getKey())){next=entry;return true;}}
      if(local.hasNext()){next=local.next();return true;}return false;
     }
     @Override public Entry<String,DexFlow.V> next(){if(!hasNext())throw new NoSuchElementException();var result=new SimpleImmutableEntry<>(next);next=null;return result;}
    };
   }
  });
 }
}
