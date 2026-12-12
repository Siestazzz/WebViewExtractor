package org.example;
import java.util.*;
/** Differential regression against the frozen pre-optimization public API predicates. */
final class FragmentContractEquivalenceFixture {
 static void run(){
  var signatures=new HashSet<String>();
  for(String family:List.of("android.app","androidx.fragment.app","android.support.v4.app","unrelated")){
   String d="L"+family.replace('.','/')+"/";
   for(String owner:List.of("FragmentTransaction","FragmentManager","Unrelated"))
    for(String name:List.of("add","replace","remove","show","commit","commitNow","commitAllowingStateLoss","commitNowAllowingStateLoss","other"))
     for(String args:List.of("","I",d+"Fragment;","I"+d+"Fragment;","I"+d+"Fragment;Ljava/lang/String;",d+"Fragment;Ljava/lang/String;"))
      for(String result:List.of("V","I",d+"FragmentTransaction;","Ljava/lang/Object;"))signatures.add(d+owner+";->"+name+"("+args+")"+result);
  }
  for(String s:signatures){
   if(FragmentTransactions.commit(s)!=BeforeOptimization.commit(s)||FragmentTransactions.remove(s)!=BeforeOptimization.remove(s)||FragmentTransactions.fluent(s)!=BeforeOptimization.fluent(s)||FragmentTransactions.operation(s)!=BeforeOptimization.operation(s))throw new AssertionError("Contract changed: "+s);
  }
  System.out.println("FragmentContractEquivalenceFixture PASS: "+signatures.size()+" full signatures");
 }
static final class BeforeOptimization {
 static final Set<String> PREFIXES=Set.of("android.app","androidx.fragment.app","android.support.v4.app");
 static boolean manager(String signature){
  for(String p:PREFIXES)if(signature.endsWith("->getFragmentManager()L"+p.replace('.','/')+"/FragmentManager;")||signature.endsWith("->getSupportFragmentManager()L"+p.replace('.','/')+"/FragmentManager;")||signature.endsWith("->getChildFragmentManager()L"+p.replace('.','/')+"/FragmentManager;"))return true;return false;
 }
 static boolean begin(String signature){for(String p:PREFIXES){String d="L"+p.replace('.','/')+"/";if(signature.equals(d+"FragmentManager;->beginTransaction()"+d+"FragmentTransaction;"))return true;}return false;}
 static boolean commit(String signature){for(String p:PREFIXES){String d="L"+p.replace('.','/')+"/FragmentTransaction;->";if(Set.of(d+"commit()I",d+"commitAllowingStateLoss()I",d+"commitNow()V",d+"commitNowAllowingStateLoss()V").contains(signature))return true;}return false;}
 static boolean remove(String signature){for(String p:PREFIXES){String d="L"+p.replace('.','/')+"/";if(signature.equals(d+"FragmentTransaction;->remove("+d+"Fragment;)"+d+"FragmentTransaction;"))return true;}return false;}
 static boolean fluent(String signature){for(String p:PREFIXES){String d="L"+p.replace('.','/')+"/";if(signature.equals(d+"FragmentTransaction;->show("+d+"Fragment;)"+d+"FragmentTransaction;"))return true;}return false;}
 static boolean operation(String signature){if(commit(signature)||remove(signature))return true;for(String p:PREFIXES){String d="L"+p.replace('.','/')+"/",t=d+"FragmentTransaction;";for(String name:Set.of("add","replace"))for(String shape:Set.of("(I"+d+"Fragment;)"+t,"(I"+d+"Fragment;Ljava/lang/String;)"+t,"("+d+"Fragment;Ljava/lang/String;)"+t))if(signature.equals(t+"->"+name+shape))return true;}return false;}
}

}
