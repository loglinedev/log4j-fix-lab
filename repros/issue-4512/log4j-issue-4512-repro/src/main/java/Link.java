public class Link {
    public static void main(String[] a) {
        for (String n : a) {
            try {
                Class.forName(n, true, Link.class.getClassLoader());
                System.out.println(n + ": links and initializes");
            } catch (Throwable t) {
                Throwable c = t.getCause() == null ? t : t.getCause();
                System.out.println(n + ": " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
    }
}
