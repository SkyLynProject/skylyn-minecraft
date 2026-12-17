package skylyn.minecraft.core;
import java.util.*;
public record CraftGrid(int width,int height,List<String> cells){
 public CraftGrid{cells=List.copyOf(cells);if(width<1||width>3||height<1||height>3||cells.size()!=width*height)throw new IllegalArgumentException();}
 public Map<String,Integer> demand(){var m=new HashMap<String,Integer>();for(String s:cells)if(!s.isEmpty())m.merge(s,1,Integer::sum);return Map.copyOf(m);}
 public boolean available(Map<String,Integer> stock){return demand().entrySet().stream().allMatch(e->stock.getOrDefault(e.getKey(),0)>=e.getValue());}
}
