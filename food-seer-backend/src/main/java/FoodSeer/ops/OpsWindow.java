package FoodSeer.ops;

import java.time.LocalDateTime;

/**
 * The time window a summary covers. Bounds are computed in Java from the
 * server's clock and zone, never with SQL NOW(), because order_events stores
 * LocalDateTime values written in the JVM's zone and MySQL's session zone
 * may differ.
 */
public enum OpsWindow {

    /** From midnight today. */
    TODAY ( "today" ),
    /** The last 24 hours. */
    H24 ( "24h" ),
    /** Today and the six days before it, from midnight. */
    D7 ( "7d" );

    private final String param;

    OpsWindow ( final String param ) {
        this.param = param;
    }

    /** @return the value used in ?window= */
    public String param () {
        return param;
    }

    /**
     * @param now
     *            the current time
     * @return the inclusive start of the window
     */
    public LocalDateTime from ( final LocalDateTime now ) {
        return switch ( this ) {
            case TODAY -> now.toLocalDate().atStartOfDay();
            case H24 -> now.minusHours( 24 );
            case D7 -> now.toLocalDate().minusDays( 6 ).atStartOfDay();
        };
    }

    /**
     * @param value
     *            today, 24h or 7d (case-insensitive); null means today
     * @return the window
     * @throws IllegalArgumentException
     *             (400) for anything else
     */
    public static OpsWindow parse ( final String value ) {
        if ( value == null || value.isBlank() ) {
            return TODAY;
        }
        for ( final OpsWindow w : values() ) {
            if ( w.param.equalsIgnoreCase( value.trim() ) ) {
                return w;
            }
        }
        throw new IllegalArgumentException( "window must be today, 24h or 7d, not '" + value + "'." );
    }
}
