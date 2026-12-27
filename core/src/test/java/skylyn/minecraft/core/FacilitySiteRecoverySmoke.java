package skylyn.minecraft.core;
import java.util.*;

/** Deterministic contract replay: no native host behavior asserted. */
public final class FacilitySiteRecoverySmoke {
    private static UUID id(long n){return new UUID(0,n);}
    public static void main(String[] args){
        var r=new FacilitySiteRecovery<String>();String role="materials";var a=id(1);var g=id(2);
        assert r.observe(role,"old",a,g,id(3),1881);
        assert !r.observe(role,"old",a,g,id(3),1981);
        assert r.beginReview(role,"old",a,g,id(3),1981).isEmpty();
        assert r.observe(role,"old",a,g,id(4),2312);
        assert r.beginReview(role,"old",a,g,id(4),2312).isEmpty();
        assert r.observe(role,"old",a,g,id(5),2898);
        var review=r.beginReview(role,"old",a,g,id(5),2898).orElseThrow();
        assert review.missions().size()==3&&review.first()==1881&&review.last()==2898&&review.attempt()==1;
        assert r.beginReview(role,"old",a,g,id(5),2900).isEmpty();
        var p=new FacilitySitePlan<String>();
        assert p.assign("materials","old")&&p.assign("general","taken")&&p.assign("table","table");
        assert !p.relocateUnbuilt(role,"old","new",2898,false,false,false,false,true);
        assert !p.relocateUnbuilt(role,"old","new",2898,true,true,false,false,true);
        assert !p.relocateUnbuilt(role,"old","new",2898,true,false,true,false,true);
        assert !p.relocateUnbuilt(role,"old","new",2898,true,false,false,true,true);
        assert !p.relocateUnbuilt(role,"old","new",2898,true,false,false,false,false);
        assert !p.relocateUnbuilt(role,"old","taken",2898,true,false,false,false,true);
        assert !p.relocateUnbuilt("table","table","new",2898,true,false,false,false,true);
        assert !p.relocateUnbuilt(role,"wrong","new",2898,true,false,false,false,true);
        assert p.site(role).orElseThrow().equals("old");
        assert p.relocateUnbuilt(role,"old","new",2898,true,false,false,false,true);
        r.relocated(role);assert !r.eligible(role);
        assert p.site(role).orElseThrow().equals("new")&&!p.mayRetry(role,"old",2899);
        assert p.site("general").orElseThrow().equals("taken");
        assert !p.relocateUnbuilt(role,"new","old",2900,true,false,false,false,true);
        assert r.beginReview(role,"new",a,g,id(5),3200).isEmpty();
        // Old generation and site do not carry evidence into a new episode.
        var s=new FacilitySiteRecovery<String>();
        assert s.observe(role,"old",a,g,id(3),0);
        assert s.observe(role,"old",a,g,id(4),200);
        assert s.observe(role,"old",a,id(8),id(5),400);
        assert s.beginReview(role,"old",a,id(8),id(5),400).isEmpty();
        assert s.observe(role,"different",a,id(8),id(6),600);
        assert s.beginReview(role,"different",a,id(8),id(6),600).isEmpty();
        // Old failure ages out; many samples from one mission cannot qualify.
        var t=new FacilitySiteRecovery<String>();
        assert t.observe(role,"old",a,g,id(3),0)&&t.observe(role,"old",a,g,id(4),100);
        assert t.observe(role,"old",a,g,id(5),2501);
        assert t.beginReview(role,"old",a,g,id(5),2501).isEmpty();
        // Never scan continuously after three unsuccessful reviews.
        var u=new FacilitySiteRecovery<String>();
        assert u.observe(role,"old",a,g,id(3),0)&&u.observe(role,"old",a,g,id(4),100)&&u.observe(role,"old",a,g,id(5),200);
        assert u.beginReview(role,"old",a,g,id(5),200).isPresent();
        assert u.beginReview(role,"old",a,g,id(5),399).isEmpty();
        assert u.beginReview(role,"old",a,g,id(5),400).isPresent();
        assert u.beginReview(role,"old",a,g,id(5),600).isPresent();
        assert !u.eligible(role)&&u.beginReview(role,"old",a,g,id(5),900).isEmpty();
        System.out.println("PASS: prepared storage site review survives mission leases; bounded, atomic, fail-closed");
    }
}
