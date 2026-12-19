package skylyn.minecraft.core;
/** Stable wire codes for presentation only. No inventory rights, command or effects. */
public enum ActionPresentation {
 IDLE(0), MINE(1), PICKUP(2), CRAFT(3), PLACE(4), TRANSFER(5), EAT(6), ATTACK(7), SMELT(8), HARVEST(9);
 private final int id;
 ActionPresentation(int id){this.id=id;}
 public int id(){return id;}
 public static ActionPresentation fromId(int id){for(var a:values())if(a.id==id)return a;return IDLE;}
}
