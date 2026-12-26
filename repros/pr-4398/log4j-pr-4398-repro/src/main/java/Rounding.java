public final class Rounding {
    public static void main(final String[] args) {
        final long[][] rows = {
            {1755031147200L, 1755031147000L},
            {1755031147600L, 1755031147900L},
            {1755031147000L, 1755031147000L},
            {1755031147200L, 1755031146000L},
            {1755031147600L, 1755031147000L},
            {1755031147200L, 1755031146600L},
            {1755031147400L, 1755031146999L},
            {1755031147600L, 1755031147499L},
        };
        System.out.println("startTime fileTime | file < start | round(file) < round(start)");
        for (final long[] row : rows) {
            System.out.println(row[0] + " " + row[1] + " | " + (row[1] < row[0]) + " | " + (align(row[1]) < align(row[0])));
        }
    }

    private static long align(final long millis) {
        return Math.round(millis / 1000d) * 1000;
    }
}
