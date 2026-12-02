package FoodSeer.ops;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import FoodSeer.entity.Food;
import FoodSeer.live.OutboxWriter;

/**
 * Sends stock.low to staff and admins when an order takes a food below the
 * low-stock threshold (foodseer.ops.low-stock-threshold).
 *
 * <p>
 * It keeps no state. It fires when one reservation moves the amount from at
 * or above the threshold to below it, so it fires once per crossing: later
 * orders that take the food lower don't cross again. It can only fire again
 * after the amount goes back to the threshold or above (a restock, or a
 * cancelled order's units coming back) and then drops below it again.
 * </p>
 */
@Component
public class StockAlerts {

    /** The outbox message type, and the SSE event name. */
    public static final String STOCK_LOW = "stock.low";

    private final OutboxWriter outbox;
    private final int          threshold;

    /**
     * @param outbox
     *            writes the message in the order's transaction
     * @param props
     *            for the threshold
     */
    public StockAlerts ( final OutboxWriter outbox, final OpsProperties props ) {
        this.outbox = outbox;
        this.threshold = props.lowStockThreshold();
    }

    /**
     * Called after a reservation changes a food's amount.
     *
     * @param food
     *            the food, already holding its new amount
     * @param before
     *            the amount before the reservation
     * @param after
     *            the amount after it
     * @return true if stock.low was sent
     */
    @Transactional ( propagation = Propagation.MANDATORY )
    public boolean reserved ( final Food food, final int before, final int after ) {
        if ( before < threshold || after >= threshold ) {
            return false;
        }
        final Map<String, Object> payload = new LinkedHashMap<>();
        payload.put( "foodId", food.getId() );
        payload.put( "foodName", food.getFoodName() );
        payload.put( "amount", after );
        payload.put( "threshold", threshold );
        outbox.write( STOCK_LOW, payload, null, List.of(), List.of( "STAFF", "ADMIN" ) );
        return true;
    }
}
