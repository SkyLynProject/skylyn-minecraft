import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;
import skylyn.minecraft.core.ObservedWorldMap;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/**
 * Offline differential oracle, never called by a live Actor.
 * One ordered transcript covers BOTH predicates, including thrown callbacks.
 * No assertion about unprovided internal implementation or timing.
 */
public class FrontierOracle {
    private static final UUID WHO = new UUID(0L, 7L);
    private static final long NOW = 5000L;
    private static int rows, expectedThrows, actualThrows, wThrows, eThrows;
    private static final int SEEDS = 32, STEPS = 12;
    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (Exception e) { throw new AssertionError(e); }
    }
    private static void add(MessageDigest d, String s) {
        d.update(s.getBytes(StandardCharsets.UTF_8));
    }
    private static String hex(MessageDigest d) { return HexFormat.of().formatHex(d.digest()); }
    private static String cell(Cell c) { return c.x()+","+c.y()+","+c.z(); }
    private static void check(boolean v, String msg) {
        if (!v) throw new IllegalStateException(msg);
    }
    private static final class Marker extends RuntimeException {}
    private static final class Pair {
        final MessageDigest trace = digest();
        final Marker marker = new Marker();
        final int mode, salt, throwAt;
        final char throwWhich;
        long w, e, seq;
        boolean requested;
        Pair(int mode, int salt, char throwWhich, int throwAt) {
            this.mode=mode; this.salt=salt; this.throwWhich=throwWhich; this.throwAt=throwAt;
        }
        boolean call(char which, Cell c) {
            long ordinal=++seq;
            long local=which=='W'?++w:++e;
            String tag=ordinal+":"+which+":"+cell(c)+":";
            if (which==throwWhich && local==throwAt) {
                requested=true;
                add(trace,tag+"THROW\n");
                throw marker;
            }
            long key=17L*c.x()+31L*c.y()+43L*c.z()+salt;
            // Mode 2 is deliberately stateful: order across BOTH predicates matters.
            boolean result=switch(mode) {
                case 0 -> true;
                case 1 -> Math.floorMod(key+(which=='W'?0:7),5)!=0;
                case 2 -> Math.floorMod(key+ordinal*13+w*3+e*7,7)>1;
                case 3 -> which!='W';
                case 4 -> which!='E';
                default -> throw new AssertionError("mode");
            };
            add(trace,tag+(result?"1":"0")+"\n");
            return result;
        }
    }
    private static void query(String id, ObservedWorldMap m, Cell origin,
                              long now, int limit, int mode, int salt,
                              char throwWhich, int throwAt) {
        var p = new Pair(mode,salt,throwWhich,throwAt);
        List<ObservedWorldMap.Frontier> out = null;
        String status = "RETURN";
        try { out=m.frontiers(origin,now,limit,c->p.call('W',c),c->p.call('E',c)); }
        catch (Marker marker) {
            check(marker==p.marker && p.requested, id+" foreign marker");
            status="THROW"; actualThrows++;
            if(throwWhich=='W') wThrows++; else if(throwWhich=='E') eThrows++;
        }
        // The targeted throw probes must actually exercise their branches.
        // Other exceptions are intentionally not converted into a successful row.
        if(throwWhich!='-') {
            expectedThrows++;
            check(p.requested && status.equals("THROW"),id+" marker not reached/propagated");
        }
        var d=digest();
        int count=-1;
        if(out!=null) {
            count=out.size();
            check(count<=Math.max(0,Math.min(32,limit)),id+" limit violated");
            for(var f:out) {
                add(d,cell(f.cell())+":"+f.unknown()+":"+
                    Long.toHexString(Double.doubleToRawLongBits(f.score()))+"\n");
            }
        } else check(status.equals("THROW"),id+" null return");
        System.out.println("ROW\t"+id+"\t"+status+"\t"+count+"\t"+hex(d)+
                           "\t"+p.w+"\t"+p.e+"\t"+hex(p.trace));
        rows++;
    }
    private static Cell position(Random r, Cell o, int radius) {
        return new Cell(o.x()+r.nextInt(2*radius+1)-radius,
                        o.y()+r.nextInt(11)-5,o.z()+r.nextInt(2*radius+1)-radius);
    }
    private static void sequence(int seed) {
        Random r=new Random(0x51C000L+seed*8191L);
        Cell o=new Cell((seed%2==0?-1:1)*(seed+3),64,(seed%3==0?-1:1)*(seed+7));
        var m=new ObservedWorldMap(new int[]{64,256,4096,65536}[seed%4]);
        // Stand evidence density spans small and eviction-scale maps.
        int n=new int[]{36,180,600,2500}[seed%4];
        for(int i=0;i<n;i++) {
            Cell c=position(r,o,21);
            m.stand(c,NOW-r.nextInt(1502)+1,true);
            if(i%5==0) m.surveyed(c,NOW-r.nextInt(800));
        }
        for(int i=0;i<n*2;i++) m.observe(position(r,o,21),"observed",WHO,NOW);
        // Mutations and advancement between queries deliberately invalidate
        // assumptions about time, facts, stand admissibility and survey retry.
        int[] limits={0,1,7,24,48,24,1,32,24,48,24,3};
        long[] offsets={0,1,599,600,601,1199,1200,1201,0,2400,2,3};
        Cell anchor=new Cell(o.x()+3,o.y(),o.z());
        for(int step=0;step<STEPS;step++) {
            long now=NOW+offsets[step];
            for(int j=0;j<24;j++) {
                Cell c=position(r,o,15);
                m.stand(c,now,j%3!=0);
                if(j%2==0) m.observe(position(r,c,2),"observed",WHO,now);
                if(j%5==0) m.surveyed(c,now-599);
            }
            m.stand(anchor,now,step%3!=2);
            if(step%4==1) m.surveyed(anchor,now);
            Cell from=step%3==0?o:new Cell(o.x()-1,o.y()+1,o.z()+2);
            query("seed"+seed+".step"+step,m,from,now,limits[step],
                  new int[]{0,1,2,2,3,4}[step%6],seed*71+step,'-',0);
        }
    }
    private static void exceptions() {
        var m=new ObservedWorldMap(4096);
        Cell o=new Cell(-12,64,-13);
        // Sparse facts, fresh legal stand evidence, several potential sectors.
        for(int x=-9;x<=9;x++) for(int z=-9;z<=9;z++)
            m.stand(new Cell(o.x()+x,o.y(),o.z()+z),NOW,true);
        query("exception.within",m,o,NOW,24,0,0,'W',1);
        query("exception.eligible",m,o,NOW,24,0,0,'E',1);
        query("post_exception.stateful",m,o,NOW,24,2,31,'-',0);
        m.stand(new Cell(o.x()+3,o.y(),o.z()),NOW+1,false);
        query("post_exception.mutated",m,o,NOW+1,24,1,17,'-',0);
    }
    public static void main(String[] args) throws Exception {
        check(args.length==1,"expected code source argument");
        Path actual=Path.of(ObservedWorldMap.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
        check(actual.equals(Path.of(args[0]).toRealPath()),"ObservedWorldMap loaded from unexpected code source");
        for(int seed=0;seed<SEEDS;seed++) sequence(seed);
        exceptions();
        check(rows==SEEDS*STEPS+4 && actualThrows==2 && expectedThrows==2 &&
              wThrows==1 && eThrows==1,"oracle coverage");
        System.out.println("ORACLE_COMPLETE\t"+rows+"\t"+actualThrows);
    }
}
