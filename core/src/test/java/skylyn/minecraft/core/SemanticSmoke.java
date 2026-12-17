package skylyn.minecraft.core;
import java.util.*;
public class SemanticSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var e=new Knowledge.Evidence("fixture",Knowledge.Kind.OBSERVATION,"observed feature",1);
  var tree=new SemanticInterpreter.Pattern("tree",Set.of("trunk","canopy"),Set.of("roof"),Set.of("resource"));
  var house=new SemanticInterpreter.Pattern("house",Set.of("trunk","roof"),Set.of(),Set.of("shelter"));
  var trunk=new SemanticInterpreter.Feature("trunk",SemanticInterpreter.Truth.PRESENT,List.of(e));
  var canopy=new SemanticInterpreter.Feature("canopy",SemanticInterpreter.Truth.PRESENT,List.of(e));
  var roof=new SemanticInterpreter.Feature("roof",SemanticInterpreter.Truth.PRESENT,List.of(e));
  var a=SemanticInterpreter.interpret(List.of(trunk,canopy),List.of(tree,house));
  check(a.get(0).assessment()==SemanticInterpreter.Assessment.UNRESOLVED);
  check(a.get(1).assessment()==SemanticInterpreter.Assessment.UNRESOLVED);
  var b=SemanticInterpreter.interpret(List.of(trunk,canopy,roof),List.of(tree,house));
  check(b.get(0).assessment()==SemanticInterpreter.Assessment.CONTRADICTED);
  check(b.get(1).assessment()==SemanticInterpreter.Assessment.SUPPORTED);
  var absent=new SemanticInterpreter.Feature("roof",SemanticInterpreter.Truth.ABSENT,List.of(e));
  check(SemanticInterpreter.interpret(List.of(trunk,canopy,absent),List.of(tree)).get(0).assessment()==SemanticInterpreter.Assessment.SUPPORTED);
  var conflict=new SemanticInterpreter.Feature("roof",SemanticInterpreter.Truth.CONFLICT,List.of(e));
  check(SemanticInterpreter.interpret(List.of(trunk,canopy,conflict),List.of(tree)).get(0).assessment()==SemanticInterpreter.Assessment.CONFLICT);
  var x=new ObservedStructure.Pos(0,0,0);var y=new ObservedStructure.Pos(0,1,0);
  var g=new ObservedStructure(List.of(new ObservedStructure.Cell(x,Set.of("wood")),new ObservedStructure.Cell(y,Set.of("wood"))));
  check(g.connected(x,"wood",2).observed().size()==2);
  check(g.connected(x,"wood",2).unknownBoundary());
  check(g.connected(x,"wood",1).truncated());
  check(g.at(new ObservedStructure.Pos(1,0,0)).isEmpty());
  System.out.println("SemanticSmoke OK");
 }
}
