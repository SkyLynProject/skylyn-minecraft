package skylyn.minecraft.core;
/** Quantity conservation for a single identified resource transfer. Not proof of causality. */
public final class TransferEvidence {
 public enum Status { CONFIRMED, NO_EFFECT, INCONSISTENT }
 public record Result(Status status,long quantity){}
 public static Result verify(long sourceBefore,long sourceAfter,long destinationBefore,long destinationAfter,long requested){
  if(sourceBefore<0||sourceAfter<0||destinationBefore<0||destinationAfter<0||requested<=0)throw new IllegalArgumentException();
  long removed=sourceBefore-sourceAfter,added=destinationAfter-destinationBefore;
  if(removed==0&&added==0)return new Result(Status.NO_EFFECT,0);
  if(removed<=0||removed!=added||removed>requested)return new Result(Status.INCONSISTENT,0);
  return new Result(Status.CONFIRMED,removed);
 }
}
