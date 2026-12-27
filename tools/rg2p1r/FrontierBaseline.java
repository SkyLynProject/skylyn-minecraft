import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import skylyn.minecraft.core.ObservedWorldMap;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Offline L0 query golden. Runs with the exact preserved P1 JAR, no host/world. */
public class FrontierBaseline {
    private static final UUID WHO = new UUID(0L, 1L);
    private static final long NOW = 5000;
    private static final Cell O = new Cell(0, 64, 0);
    private static volatile long sink;
    private static int cases;

    private record Spec(String id, ObservedWorldMap map, Cell origin, long now, int limit,
                        Predicate<Cell> within, Predicate<Cell> eligible, boolean timed) {}
    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    private static void add(MessageDigest d, String s) {
        d.update(s.getBytes(StandardCharsets.UTF_8));
    }
    private static String hex(MessageDigest d) {
        return java.util.HexFormat.of().formatHex(d.digest());
    }
    private static String cell(Cell c) {
        return c.x()+","+c.y()+","+c.z();
    }
    private static final class Trace implements Predicate<Cell> {
        final Predicate<Cell> test;
        final MessageDigest hash = digest();
        long calls;
        Trace(Predicate<Cell> test) { this.test = test; }
        @Override public boolean test(Cell c) {
            boolean yes = test.test(c);
            calls++;
            add(hash, cell(c)+":"+(yes?"1":"0")+"\n");
            return yes;
        }
    }
    private static List<ObservedWorldMap.Frontier> query(Spec q, Predicate<Cell> within, Predicate<Cell> eligible) {
        return q.map.frontiers(q.origin,q.now,q.limit,within,eligible);
    }
    private static void consume(List<ObservedWorldMap.Frontier> out) {
        long v=out.size();
        for (var f:out) v=31*v+f.cell().hashCode()+Double.doubleToLongBits(f.score());
        sink=v;
    }
    private static void check(boolean v, String reason) {
        if (!v) throw new IllegalStateException(reason);
    }
    private static void run(Spec q) {
        var w=new Trace(q.within); var e=new Trace(q.eligible);
        var out=query(q,w,e);
        var w2=new Trace(q.within); var e2=new Trace(q.eligible);
        var again=query(q,w2,e2);
        String wh=hex(w.hash),eh=hex(e.hash);
        check(out.equals(again) && w.calls==w2.calls && e.calls==e2.calls &&
              wh.equals(hex(w2.hash)) && eh.equals(hex(e2.hash)),q.id+" unstable query");
        check(out.size()<=Math.max(0,Math.min(32,q.limit)),q.id+" cap");
        var seen=new HashSet<Cell>();var d=digest();
        for(var f:out) {
            check(seen.add(f.cell()) && f.unknown()>=4 && q.within.test(f.cell()) && q.eligible.test(f.cell()),q.id+" candidate");
            add(d,cell(f.cell())+":"+f.unknown()+":"+Long.toHexString(Double.doubleToLongBits(f.score()))+"\n");
        }
        // Contract digest includes every ranked cell and exact score bits in returned order.
        System.out.println("VECTOR\t"+q.id+"\t"+out.size()+"\t"+hex(d)+"\t"+w.calls+"\t"+wh+"\t"+e.calls+"\t"+eh);
        if(q.timed) {
            int warm=96, repeats=64;
            for(int i=0;i<warm;i++) consume(query(q,q.within,q.eligible));
            var results=new ArrayList<Long>();
            for(int pass=0;pass<5;pass++) {
                long start=System.nanoTime();
                for(int i=0;i<repeats;i++) consume(query(q,q.within,q.eligible));
                results.add(System.nanoTime()-start);
            }
            results.sort(Long::compare);
            System.out.println("TIMING\t"+q.id+"\t"+repeats+"\t"+results.get(2)+"\t"+results.get(0)+"\t"+results.get(4));
        }
        cases++;
    }
    private static Spec spec(String id, ObservedWorldMap map, Cell origin, long now, int limit,
                             Predicate<Cell> within, Predicate<Cell> eligible, boolean timed) {
        return new Spec(id,map,origin,now,limit,within,eligible,timed);
    }
    private static void addStand(ObservedWorldMap m,int x,int y,int z,long tick) {
        m.stand(new Cell(x,y,z),tick,true);
    }
    private static ObservedWorldMap dense(boolean facts) {
        var m=new ObservedWorldMap(65536);
        // Fixed order and >2048 entries exercise bounded stand eviction.
        for(int dy=-3;dy<=3;dy++) for(int x=-18;x<=18;x++) for(int z=-18;z<=18;z++)
            if(Math.floorMod(13*x+7*z+dy,3)==0)
                addStand(m,x,64+dy,z,NOW-Math.floorMod(x*13+z*17+dy,1500));
        for(int x=-20;x<=20;x++) for(int z=-20;z<=20;z++) for(int dy=-4;dy<=5;dy++)
            if(facts ? Math.floorMod(x*31+z*17+dy,5)!=0 : Math.floorMod(x*31+z*17+dy,19)==0)
                m.observe(new Cell(x,64+dy,z),"observed",WHO,NOW-1);
        for(int x=-16;x<=16;x+=4) for(int z=-16;z<=16;z+=4)
            if(Math.floorMod(x+z,8)==0) m.surveyed(new Cell(x,64,z),NOW-200);
        return m;
    }
    public static void main(String[] argv) {
        Predicate<Cell> all=c->true;
        Predicate<Cell> region=c->Math.abs(c.x()+3)<=13 && Math.abs(c.z()-2)<=13 && c.y()>=62 && c.y()<=69;
        Predicate<Cell> eligible=c->Math.floorMod(c.x()*17+c.y()*7+c.z(),5)!=0;
        var empty=new ObservedWorldMap(64);
        run(spec("empty",empty,O,NOW,24,all,all,false));

        var b=new ObservedWorldMap(64);
        addStand(b,3,64,0,NOW-1200);   // inclusive evidence age
        addStand(b,4,64,0,NOW-1201);   // expired
        addStand(b,0,64,12,NOW);       // inclusive distance
        addStand(b,0,64,13,NOW);       // outside
        addStand(b,-5,64,-1,NOW+1);    // future
        addStand(b,-4,68,0,NOW);       // y=+4
        addStand(b,3,69,0,NOW);        // y=+5
        addStand(b,-7,64,-1,NOW);
        addStand(b,-8,64,-1,NOW);
        addStand(b,7,64,1,NOW);
        b.surveyed(new Cell(7,64,1),NOW-599);
        b.surveyed(new Cell(-7,64,-1),NOW-600);
        run(spec("bound_zero_limit",b,O,NOW,0,all,all,false));
        run(spec("bound_one",b,O,NOW,1,all,all,false));
        run(spec("bound_all",b,O,NOW,48,all,all,false));
        run(spec("bound_filtered",b,O,NOW,24,region,eligible,false));
        b.stand(new Cell(3,64,0),NOW,false);
        for(int x=-9;x<=2;x++) for(int z=-4;z<=4;z++)
            b.observe(new Cell(x,64,z),"observed",WHO,NOW);
        b.surveyed(new Cell(-7,64,-1),NOW);
        run(spec("bound_mutated",b,O,NOW+1,24,all,all,false));
        run(spec("negative_origin",b,new Cell(-4,64,-4),NOW+601,8,region,eligible,false));

        var sparse=dense(false); var dense=dense(true);
        run(spec("sparse_24",sparse,O,NOW,24,region,eligible,true));
        run(spec("dense_24",dense,O,NOW,24,region,eligible,true));
        run(spec("dense_cap32",dense,new Cell(-3,64,2),NOW,48,all,all,false));
        run(spec("deny_within",dense,O,NOW,24,c->false,all,false));
        run(spec("deny_eligible",sparse,O,NOW,24,region,c->false,false));
        check(cases==12,"case count");
        System.out.println("FRONTIER_BASELINE_COMPLETE\t"+cases);
    }
}
