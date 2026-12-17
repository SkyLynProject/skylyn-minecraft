package skylyn.minecraft.core;
import java.util.*;
public class ResourceOfferLedgerSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  UUID actor=UUID.randomUUID(),other=UUID.randomUUID(),source=UUID.randomUUID();
  var scope=new Knowledge.Scope("rules","world",actor,1);
  var foreign=new Knowledge.Scope("rules","world",other,1);
  var newer=new Knowledge.Scope("rules","world",actor,2);
  var ledger=new ResourceOfferLedger(1);
  var offer=new ResourceOfferLedger.Offer(UUID.randomUUID(),source,actor,scope,20);
  var competing=new ResourceOfferLedger.Offer(UUID.randomUUID(),source,other,foreign,20);
  check(ledger.designate(offer,1));
  check(!ledger.designate(competing,1));
  check(!ledger.current(offer,foreign,2)&&!ledger.consume(offer,newer,2));
  check(ledger.consume(offer,scope,2)&&!ledger.consume(offer,scope,2));
  check(ledger.designate(competing,3));ledger.revokeRecipient(other);
  check(!ledger.current(competing,foreign,4));
  check(ledger.designate(offer,5));check(!ledger.current(offer,scope,21));
  var replacement=new ResourceOfferLedger.Offer(UUID.randomUUID(),source,actor,newer,40);
  check(ledger.designate(replacement,21)&&!ledger.consume(offer,scope,21));
  ledger.revokeSource(source);check(!ledger.current(replacement,newer,22));
 }
}
