package skylyn.minecraft.core;
import java.util.*;
import java.util.stream.IntStream;
public final class FarmTickBudgetTest {
    record Site(String dimension, int x, int z) {}
    public static void main(String[] args) {
        int cases=0;
        var keys=IntStream.range(0,40).mapToObj(i->new Site("overworld",i,0)).toList();
        for(int old=0;old<=40;old++)for(int first=0;first<=40;first++)for(int last=first;last<=40;last++){
            var current=keys.subList(0,old);var eligible=keys.subList(first,last);
            var selected=FarmTickBudget.select(current,eligible);
            assert selected.size()==Math.min(16,eligible.size());assert eligible.containsAll(selected);
            var expected=new LinkedHashSet<Site>();
            for(var site:current)if(eligible.contains(site)&&expected.size()<16)expected.add(site);
            for(var site:eligible)if(expected.size()<16)expected.add(site);
            assert new ArrayList<>(selected).equals(new ArrayList<>(expected));
            assert FarmTickBudget.select(selected,eligible).equals(selected);cases++;
        }
        var a=new Site("overworld",0,0);var b=new Site("nether",0,0);
        assert FarmTickBudget.select(List.of(),List.of(a,a,b,b)).equals(Set.of(a,b));
        assert FarmTickBudget.select(List.of(a,b),List.of()).isEmpty();
        try {FarmTickBudget.select(List.of(),List.of(a)).clear();throw new AssertionError("mutable");}
        catch(UnsupportedOperationException expected){}
        System.out.println("FarmTickBudgetTest OK: "+cases+" combinations, duplicate/dimension/cleanup checks");
    }
}
