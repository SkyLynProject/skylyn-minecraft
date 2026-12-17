package skylyn.minecraft.core;
public class TransferEvidenceSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  check(TransferEvidence.verify(10,7,2,5,4).quantity()==3);
  check(TransferEvidence.verify(10,10,2,2,4).status()==TransferEvidence.Status.NO_EFFECT);
  check(TransferEvidence.verify(10,7,2,6,4).status()==TransferEvidence.Status.INCONSISTENT);
  check(TransferEvidence.verify(10,5,2,7,4).status()==TransferEvidence.Status.INCONSISTENT);
  check(TransferEvidence.verify(10,10,2,5,4).status()==TransferEvidence.Status.INCONSISTENT);
  System.out.println("TransferEvidenceSmoke OK");
 }
}
