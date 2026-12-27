import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Predicate;
import skylyn.minecraft.core.ObservedWorldMap;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Differential falsifiers for the query-local membership memo and fused pipeline. */
public class FrontierAdversarial {
    private static final UUID WHO=new UUID(0,13);
    private static final long NOW=5000;
    private static final Cell O=new Cell(-21,64,17);
    private static int rows;
    private static String hash(String s)throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }
    private static String cell(Cell c){return c.x()+","+c.y()+","+c.z();}
    private static String vector(List<ObservedWorldMap.Frontier> v) {
        var s=new StringBuilder();
        for(var f:v)s.append(cell(f.cell())).append(':').append(f.unknown()).append(':')
            .append(Long.toHexString(Double.doubleToRawLongBits(f.score()))).append('\n');
        return s.toString();
    }
    private static ObservedWorldMap map(int cap,Cell o,boolean nearFacts) {
        var m=new ObservedWorldMap(cap);
        if(nearFacts) {
            for(int x=-5;x<=5;x++)for(int z=-5;z<=5;z++)
                m.observe(o.offset(x,0,z),"near",WHO,NOW);
        }
        for(int i=0;m.size()<Math.min(cap,256);i++)
            m.observe(new Cell(100000+i,50,100000),"far",WHO,NOW);
        for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)
            if(Math.abs(x)+Math.abs(z)>=3)m.stand(o.offset(x,0,z),NOW,true);
        return m;
    }
    private static ObservedWorldMap evictionMap(){
        var m=new ObservedWorldMap(128);
        m.observe(O.offset(6,2,0),"oldest",WHO,NOW);
        for(int i=0;i<127;i++)m.observe(new Cell(100000+i,50,100000),"far",WHO,NOW);
        m.stand(O.offset(3,0,0),NOW,true);
        m.stand(O.offset(6,0,0),NOW,true);
        return m;
    }
    private static final class Probe {
        final ObservedWorldMap map;
        final Cell origin;
        final String mode;
        final Map<Cell,Integer> seen=new HashMap<>();
        final StringBuilder trace=new StringBuilder();
        int actions, calls;
        Probe(ObservedWorldMap m,Cell o,String mode){map=m;origin=o;this.mode=mode;}
        boolean within(Cell c){
            int count=seen.merge(c,1,Integer::sum);
            trace.append("W:").append(cell(c)).append(':').append(count).append('\n');
            calls++;
            switch(mode){
                case "insert" -> {
                    if(count==2&&map.fact(c).isEmpty()){
                        map.observe(c,"callback",WHO,NOW+1);actions++;
                        trace.append("insert\n");
                    }
                }
                case "evict" -> {
                    // The same target was a known neighbor of the first stand,
                    // and is now tested again while scoring the second stand.
                    if(count==2&&c.equals(origin.offset(6,2,0))) {
                        if(map.fact(c).isEmpty())throw new AssertionError("target not resident before eviction");
                        map.observe(new Cell(200000,80,200000),"evict",WHO,NOW+1);
                        if(map.fact(c).isPresent())throw new AssertionError("target not evicted");
                        actions++;trace.append("evict\n");
                    }
                }
                case "reenter" -> {
                    if(calls==60||calls==120){
                        var v=map.frontiers(origin,NOW,6,x->true,x->true);
                        trace.append("nested\n").append(vector(v));
                        map.observe(c,"nested-mutation",WHO,NOW+1);actions++;
                    }
                }
                case "standMutation" -> {
                    if(calls==25){map.stand(origin.offset(30,0,30),NOW,true);actions++;}
                }
                case "surveyMutation" -> {
                    if(calls==25){map.surveyed(origin.offset(5,0,5),NOW);actions++;}
                }
                default -> {}
            }
            return true;
        }
        boolean eligible(Cell c){trace.append("E:").append(cell(c)).append('\n');return true;}
    }
    private static void print(String id,String status,String value,String trace,int actions)throws Exception{
        System.out.println("EDGE\t"+id+"\t"+status+"\t"+hash(value)+"\t"+hash(trace)+"\t"+actions);rows++;
    }
    private static void test(String id,ObservedWorldMap m,Cell o,String mode)throws Exception{
        var p=new Probe(m,o,mode);
        String result,status;
        try {
            var v=m.frontiers(o,NOW,24,p::within,p::eligible);
            result=vector(v);status="RETURN";
            try {v.add(null);throw new AssertionError("mutable result");}
            catch(UnsupportedOperationException ok){p.trace.append("immutable\n");}
        } catch (ConcurrentModificationException expected){
            if(!mode.equals("standMutation"))throw expected;
            result="";status="ConcurrentModificationException";
        }
        if(!mode.equals("wrap")&&p.actions<=0)throw new AssertionError("unexercised: "+id);
        if(mode.equals("standMutation")&&!status.equals("ConcurrentModificationException"))
            throw new AssertionError("stand iterator mutation not detected");
        // Probe the updated map with fresh callbacks after all earlier effects/exception.
        result+="\nAFTER\n"+vector(m.frontiers(o,NOW,24,c->true,c->true))+"\nFACTS:"+m.size();
        print(id,status,result,p.trace.toString(),p.actions);
    }
    private static void nil(String id,int limit,boolean nullWithin,boolean nullEligible,boolean expectedThrow)throws Exception {
        var m=new ObservedWorldMap(64);
        Predicate<Cell> yes=c->true;
        try {
            var v=m.frontiers(null,NOW,limit,nullWithin?null:yes,nullEligible?null:yes);
            if(expectedThrow)throw new AssertionError("missing eager NPE");
            print(id,"RETURN",vector(v),"",0);
        } catch(NullPointerException ex) {
            if(!expectedThrow)throw ex;
            print(id,"NullPointerException","","",0);
        }
    }
    private static void unknownDirect()throws Exception {
        var m=map(4096,O,false);
        var trace=new StringBuilder();int[] n={0};
        int first=m.unknown(O,c->{trace.append(cell(c)).append('\n');if(n[0]++%2==0)m.observe(c,"direct",WHO,NOW);return true;});
        if(n[0]!=18)throw new AssertionError("unknown callback coverage");
        print("direct_unknown","RETURN",first+":"+m.unknown(O),trace.toString(),n[0]);
    }
    public static void main(String[] args)throws Exception{
        Path actual=Path.of(ObservedWorldMap.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
        if(args.length!=1||!actual.equals(Path.of(args[0]).toRealPath()))throw new IllegalStateException("class origin");
        test("callback_insert",map(4096,O,false),O,"insert");
        test("callback_evict",evictionMap(),O,"evict");
        test("callback_reentrant",map(4096,O,false),O,"reenter");
        test("callback_stand_mutation",map(4096,O,false),O,"standMutation");
        test("callback_survey_mutation",map(4096,O,false),O,"surveyMutation");
        var extreme=new Cell(Integer.MAX_VALUE-2,Integer.MIN_VALUE+2,Integer.MIN_VALUE+2);
        test("integer_wrap",map(4096,extreme,true),extreme,"wrap");
        nil("null_within",24,true,false,true);
        nil("null_eligible",24,false,true,true);
        nil("zero_limit_null",0,true,true,false);
        unknownDirect();
        if(rows!=10)throw new AssertionError("row count");
        System.out.println("EDGE_COMPLETE\t"+rows);
    }
}
