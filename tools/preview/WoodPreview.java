import java.nio.file.*;
import java.util.*;

/** Dumps WoodShapes' plans for wood_preview.py: java WoodPreview dragon|world out.txt */
public class WoodPreview {
    public static void main(String[] a) throws Exception {
        Class<?> c = Class.forName("net.homer.ninjatools.WoodShapes");
        java.lang.reflect.Method m = c.getDeclaredMethod(a[0].equals("dragon") ? "dragon" : "flowerWorld", long.class);
        m.setAccessible(true);
        @SuppressWarnings("unchecked") List<int[]> blocks = (List<int[]>) m.invoke(null, 7L);
        StringBuilder sb = new StringBuilder();
        for (int[] b : blocks) sb.append(b[0]).append(' ').append(b[1]).append(' ').append(b[2]).append(' ').append(b[3]).append(' ').append(b[4]).append('\n');
        Files.writeString(Path.of(a[1]), sb);
        System.out.println(blocks.size() + " blocks");
    }
}
