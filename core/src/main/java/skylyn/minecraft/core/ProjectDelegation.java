package skylyn.minecraft.core;
import java.util.*;
/** L2 allocation identity, stable across other workers' membership changes.
 * Not a Host authorization or permission to mutate the world. */
public record ProjectDelegation(UUID id,UUID projectId,UUID actor){
 public ProjectDelegation{Objects.requireNonNull(id);Objects.requireNonNull(projectId);Objects.requireNonNull(actor);}
}
