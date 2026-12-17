package skylyn.minecraft.core;
import java.util.*;
public class PlotAdvisorSmoke{
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var a=new PlotAdvisor.Cell(0,0,0);var b=new PlotAdvisor.Cell(2,0,2);var r=new PlotAdvisor.Region(a,b);
  var outside=new PlotAdvisor.Cell(3,0,0);
  check(r.contains(a)&&r.contains(b)&&!r.contains(outside));
  check(r.overlaps(new PlotAdvisor.Region(b,b))&&!r.overlaps(new PlotAdvisor.Region(outside,outside)));
  var candidates=List.of(new PlotAdvisor.Candidate(a,true,false,true,true,4),new PlotAdvisor.Candidate(b,true,false,true,true,1),new PlotAdvisor.Candidate(outside,true,false,true,true,0));
  check(PlotAdvisor.rank(r,candidates,2).equals(List.of(b,a)));
  check(PlotAdvisor.rank(r,List.of(new PlotAdvisor.Candidate(a,false,false,true,true,1),new PlotAdvisor.Candidate(b,true,true,true,true,1)),2).isEmpty());
  check(PlotAdvisor.rank(r,List.of(new PlotAdvisor.Candidate(a,true,false,true,false,1)),1).isEmpty());
  try{new PlotAdvisor.Region(a,new PlotAdvisor.Cell(17,0,0));throw new AssertionError();}catch(IllegalArgumentException expected){}
 }
}
