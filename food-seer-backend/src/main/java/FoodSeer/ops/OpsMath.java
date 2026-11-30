package FoodSeer.ops;

/** Small helpers for the Command Center numbers. */
final class OpsMath {

    private OpsMath () {
    }

    /**
     * @param part
     *            numerator
     * @param whole
     *            denominator
     * @return part / whole as a percentage rounded to one decimal, or null
     *         when whole is 0
     */
    static Double percent ( final long part, final long whole ) {
        if ( whole == 0 ) {
            return null;
        }
        return Math.round( 1000.0 * part / whole ) / 10.0;
    }
}
