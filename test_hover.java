import net.minecraft.network.chat.HoverEvent;
public class test_hover {
    public static void main(String[] args) {
        for (java.lang.reflect.Method m : HoverEvent.class.getDeclaredMethods()) {
            System.out.println(m.toString());
        }
    }
}
