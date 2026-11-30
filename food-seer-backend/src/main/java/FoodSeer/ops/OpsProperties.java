package FoodSeer.ops;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings for the Command Center, from the foodseer.ops.* properties. The
 * defaults here match application.properties, so a context that doesn't load
 * that file still gets sensible values.
 *
 * @param targetMinutes
 *            an order is on time if delivered within this many minutes of
 *            being placed
 * @param lowStockThreshold
 *            a food is low on stock below this amount
 * @param ticketAmberMinutes
 *            board tickets older than this turn amber
 * @param ticketRedMinutes
 *            board tickets older than this turn red
 * @param boardColumnCap
 *            tickets shown per board column before "+N more"
 */
@ConfigurationProperties ( "foodseer.ops" )
public record OpsProperties ( @DefaultValue ( "45" ) int targetMinutes, @DefaultValue ( "10" ) int lowStockThreshold,
        @DefaultValue ( "10" ) int ticketAmberMinutes, @DefaultValue ( "20" ) int ticketRedMinutes,
        @DefaultValue ( "5" ) int boardColumnCap ) {
}
