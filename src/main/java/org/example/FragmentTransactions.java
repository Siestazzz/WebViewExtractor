package org.example;
import java.util.Set;
/** Public framework transaction contracts; receiver identity is handled by the engine. */
final class FragmentTransactions {
 static final Set<String> PREFIXES=Set.of("android.app","androidx.fragment.app","android.support.v4.app");
 static boolean manager(String signature){
  for(String p:PREFIXES)if(signature.endsWith("->getFragmentManager()L"+p.replace('.','/')+"/FragmentManager;")||signature.endsWith("->getSupportFragmentManager()L"+p.replace('.','/')+"/FragmentManager;")||signature.endsWith("->getChildFragmentManager()L"+p.replace('.','/')+"/FragmentManager;"))return true;return false;
 }
 static boolean begin(String signature){for(String p:PREFIXES){String d="L"+p.replace('.','/')+"/";if(signature.equals(d+"FragmentManager;->beginTransaction()"+d+"FragmentTransaction;"))return true;}return false;}
 // These are immutable framework contracts, independent of APK and analysis context.
 // Indexing tests every invoke: construct the signature sets once, not per call site.
 static final Set<String> COMMITS, REMOVALS, FLUENT, OPERATIONS;
 static {
  var commits=new java.util.HashSet<String>();var removals=new java.util.HashSet<String>();
  var fluent=new java.util.HashSet<String>();var operations=new java.util.HashSet<String>();
  for(String p:PREFIXES){
   String d="L"+p.replace('.','/')+"/",t=d+"FragmentTransaction;";
   for(String shape:Set.of("commit()I","commitAllowingStateLoss()I","commitNow()V","commitNowAllowingStateLoss()V"))commits.add(t+"->"+shape);
   removals.add(t+"->remove("+d+"Fragment;)"+t);
   fluent.add(t+"->show("+d+"Fragment;)"+t);
   for(String name:Set.of("add","replace"))for(String shape:Set.of("(I"+d+"Fragment;)"+t,"(I"+d+"Fragment;Ljava/lang/String;)"+t,"("+d+"Fragment;Ljava/lang/String;)"+t))operations.add(t+"->"+name+shape);
  }
  operations.addAll(commits);operations.addAll(removals);
  COMMITS=Set.copyOf(commits);REMOVALS=Set.copyOf(removals);FLUENT=Set.copyOf(fluent);OPERATIONS=Set.copyOf(operations);
 }
 static boolean commit(String signature){return COMMITS.contains(signature);}
 static boolean remove(String signature){return REMOVALS.contains(signature);}
 static boolean fluent(String signature){return FLUENT.contains(signature);}
 static boolean operation(String signature){return OPERATIONS.contains(signature);}
}
