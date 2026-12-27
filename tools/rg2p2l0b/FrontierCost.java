import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Predicate;
import skylyn.minecraft.core.ObservedWorldMap;
import skylyn.minecraft.core.VoxelTerrain.Cell;

/** Pure L0 cost fixture; fixed synthetic loads, no host, no recording. */
public class FrontierCost {
    private static final UUID WHO=new UUID(0L,1L);
    private static final Cell O=new Cell(0,64,0);
    private static final long NOW=5000;
    private static volatile long sink;
    private record Spec(String id,ObservedWorldMap map,Cell origin,int limit,
                        Predicate<Cell> within,Predicate<Cell> eligible,int warm,int measured,boolean churn) {}
    private static ObservedWorldMap dense(boolean facts) {
        var m=new ObservedWorldMap(65536);
        for(int dy=-3;dy<=3;dy++)for(int x=-18;x<=18;x++)for(int z=-18;z<=18;z++)
            if(Math.floorMod(13*x+7*z+dy,3)==0)
                m.stand(new Cell(x,64+dy,z),NOW-Math.floorMod(x*13+z*17+dy,1500),true);
        for(int x=-20;x<=20;x++)for(int z=-20;z<=20;z++)for(int dy=-4;dy<=5;dy++)
            if(facts?Math.floorMod(x*31+z*17+dy,5)!=0:Math.floorMod(x*31+z*17+dy,19)==0)
                m.observe(new Cell(x,64+dy,z),"observed",WHO,NOW-1);
        for(int x=-16;x<=16;x+=4)for(int z=-16;z<=16;z+=4)
            if(Math.floorMod(x+z,8)==0)m.surveyed(new Cell(x,64,z),NOW-200);
        return m;
    }
    private static Spec[] workloads() {
        Predicate<Cell> region=c->Math.abs(c.x()+3)<=13&&Math.abs(c.z()-2)<=13&&c.y()>=62&&c.y()<=69;
        Predicate<Cell> eligible=c->Math.floorMod(c.x()*17+c.y()*7+c.z(),5)!=0;
        var small=new ObservedWorldMap(64);
        Cell o=new Cell(-40,64,-40);
        for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)
            small.stand(new Cell(o.x()+x,64,o.z()+z),NOW-Math.floorMod(x+z,4)*400,true);
        small.surveyed(o.offset(-4,0,-4),NOW-599);
        var churn=new ObservedWorldMap(256);
        for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++)churn.stand(new Cell(x,64,z),NOW,true);
        // Seed the last half of a cyclic 512-cell stream, so every timed
        // observation inserts a new resident key and evicts the oldest.
        for(int i=256;i<512;i++)churn.observe(churnCell(i),"churn",WHO,NOW);
        return new Spec[]{
            new Spec("sparse_24",dense(false),O,24,region,eligible,2048,256,false),
            new Spec("dense_24",dense(true),O,24,region,eligible,2048,256,false),
            new Spec("boundary_1",small,o,1,c->c.x()<=o.x()+3,c->true,8192,2048,false),
            new Spec("dynamic_24",churn,O,24,region,eligible,2048,512,true)
        };
    }
    private static Cell churnCell(int i){return new Cell(i%32-16,64,i/32-8);}
    private static long consume(Spec q,int n) {
        long v=0;
        for(int i=0;i<n;i++) {
            if(q.churn)q.map.observe(churnCell(i%512),"churn",WHO,NOW);
            var out=q.map.frontiers(q.origin,NOW,q.limit,q.within,q.eligible);
            v=31*v+out.size();
            for(var f:out) v=31*v+f.cell().hashCode()+f.unknown()+Double.doubleToRawLongBits(f.score());
        }
        sink=v; return v;
    }
    private static void run(Spec q) {
        consume(q,q.warm);
        long witness=consume(q,q.measured);
        long[] times=new long[7];
        for(int i=0;i<times.length;i++) {
            long start=System.nanoTime();
            long got=consume(q,q.measured);
            times[i]=System.nanoTime()-start;
            if(got!=witness||times[i]<=0)throw new IllegalStateException("unstable query: "+q.id);
        }
        System.out.print("COST\t"+q.id+"\t"+q.warm+"\t"+q.measured+"\t"+Long.toHexString(witness));
        for(long t:times)System.out.print("\t"+t);
        System.out.println();
    }
    public static void main(String[] args)throws Exception {
        if(args.length!=2)throw new IllegalArgumentException("expected class origin and block index");
        Path actual=Path.of(ObservedWorldMap.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
        if(!actual.equals(Path.of(args[0]).toRealPath()))throw new IllegalStateException("wrong class origin: "+actual);
        int block=Integer.parseInt(args[1]);
        if(block<0||block>=7)throw new IllegalArgumentException("block");
        Spec[] specs=workloads();
        for(int i=0;i<specs.length;i++)run(specs[(i+block)%specs.length]);
        System.out.println("COST_COMPLETE\t"+block);
    }
}
