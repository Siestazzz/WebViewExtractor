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
   // Every old public contract remains recognized. Minified framework members
   // intentionally add conservative matches and are checked separately below.
   if(BeforeOptimization.commit(s)&&!FragmentTransactions.commit(s)||BeforeOptimization.remove(s)&&!FragmentTransactions.remove(s)||BeforeOptimization.fluent(s)&&!FragmentTransactions.fluent(s)||BeforeOptimization.operation(s)&&!FragmentTransactions.operation(s))throw new AssertionError("Contract regressed: "+s);
  }
  String d="Landroidx/fragment/app/";
  if(!FragmentTransactions.begin(d+"FragmentManager;->d()"+d+"FragmentTransaction;")||
     !FragmentTransactions.operation(d+"FragmentTransaction;->n(I"+d+"Fragment;Ljava/lang/String;)V")||
     !FragmentTransactions.commit(d+"FragmentTransaction;->e()I"))throw new AssertionError("Minified AndroidX transaction not recognized");
  if(FragmentTransactions.begin(d+"FragmentManager;->d()Ljava/lang/Object;")||
     FragmentTransactions.operation(d+"FragmentTransaction;->n(ILjava/lang/Object;)V")||
     FragmentTransactions.commit("Lunrelated/FragmentTransaction;->e()I"))throw new AssertionError("Structural match escaped framework boundary");
  System.out.println("FragmentContractEquivalenceFixture PASS: "+signatures.size()+" old signatures plus minified AndroidX contracts");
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
