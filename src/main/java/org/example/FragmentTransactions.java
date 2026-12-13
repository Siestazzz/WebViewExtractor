package org.example;
import java.util.Set;
/** Public framework transaction contracts; receiver identity is handled by the engine. */
final class FragmentTransactions {
 static final Set<String> PREFIXES=Set.of("android.app","androidx.fragment.app","android.support.v4.app");
 static boolean manager(String signature){
  for(String p:PREFIXES)if(signature.endsWith("->getFragmentManager()L"+p.replace('.','/')+"/FragmentManager;")||signature.endsWith("->getSupportFragmentManager()L"+p.replace('.','/')+"/FragmentManager;")||signature.endsWith("->getChildFragmentManager()L"+p.replace('.','/')+"/FragmentManager;"))return true;return false;
 }
 static boolean begin(String signature){
  for(String p:PREFIXES){
   String d="L"+p.replace('.','/')+"/",prefix=d+"FragmentManager;->";
   if(signature.equals(prefix+"beginTransaction()"+d+"FragmentTransaction;"))return true;
   // AndroidX is frequently bundled and minified inside an APK. Its public method
   // name can change, while the framework owner, zero arguments and concrete
   // FragmentTransaction result remain intact.
   if(signature.startsWith(prefix)&&signature.endsWith("()"+d+"FragmentTransaction;"))return true;
  }return false;
 }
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
 static boolean commit(String signature){
  if(COMMITS.contains(signature))return true;
  for(String p:PREFIXES){String t="L"+p.replace('.','/')+"/FragmentTransaction;->";
   if(signature.startsWith(t)&&(signature.endsWith("()I")||signature.endsWith("()V")))return true;
  }return false;
 }
 static boolean remove(String signature){return REMOVALS.contains(signature);}
 static boolean fluent(String signature){
  if(FLUENT.contains(signature))return true;
  for(String p:PREFIXES){String t="L"+p.replace('.','/')+"/FragmentTransaction;";
   if(signature.startsWith(t+"->")&&signature.endsWith("()"+t))return true;
  }return false;
 }
 static boolean operation(String signature){
  if(OPERATIONS.contains(signature)||commit(signature))return true;
  for(String p:PREFIXES){
   String d="L"+p.replace('.','/')+"/",t=d+"FragmentTransaction;",fragment=d+"Fragment;";
   if(!signature.startsWith(t+"->"))continue;
   int open=signature.indexOf('('),close=signature.indexOf(')',open);
   if(open<0||close<0)continue;
   String parameters=signature.substring(open+1,close),result=signature.substring(close+1);
   if(parameters.contains(fragment)&&(result.equals("V")||result.equals(t)))return true;
  }return false;
 }
}
