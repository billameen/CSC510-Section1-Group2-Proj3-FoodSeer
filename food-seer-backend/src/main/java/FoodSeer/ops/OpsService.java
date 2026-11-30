package FoodSeer.ops;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import FoodSeer.constant.OrderStatus;
import FoodSeer.dto.OpsSummaryDto;
import FoodSeer.dto.OpsSummaryDto.Config;
import FoodSeer.dto.OpsSummaryDto.DayStat;
import FoodSeer.dto.OpsSummaryDto.OrdersPerHour;
import FoodSeer.dto.OpsSummaryDto.StageStat;
import FoodSeer.dto.OpsSummaryDto.Totals;

/**
 * Builds the Command Center summary. All the counting happens in SQL
 * ({@link OpsStatsRepository}); this class only picks the time bounds and
 * turns counts into percentages.
 */
@Service
public class OpsService {

    private final OpsStatsRepository stats;
    private final OpsProperties      props;

    /**
     * @param stats
     *            the SQL behind the numbers
     * @param props
     *            foodseer.ops.* settings
     */
    public OpsService ( final OpsStatsRepository stats, final OpsProperties props ) {
        this.stats = stats;
        this.props = props;
    }

    /**
     * @param window
     *            the window to summarise
     * @return the summary, as of now
     */
    public OpsSummaryDto summary ( final OpsWindow window ) {
        return summary( window, LocalDateTime.now() );
    }

    /**
     * @param window
     *            the window to summarise
     * @param now
     *            the current time (server zone); tests pass a fixed one
     * @return the summary
     */
    @Transactional ( readOnly = true )
    public OpsSummaryDto summary ( final OpsWindow window, final LocalDateTime now ) {
        final LocalDateTime from = window.from( now );
        final long targetSeconds = props.targetMinutes() * 60L;

        final OpsStatsRepository.Counts c = stats.totals( from, now, targetSeconds );
        final List<StageStat> stages = stats.stageStats( from, now );
        final Double avgDelivery = stages.stream().filter( s -> "total".equals( s.stage() ) ).findFirst()
                .map( StageStat::avgSeconds ).orElse( null );
        final long open = c.openPlaced() + c.openClaimed() + c.openPickedUp();
        final Totals totals = new Totals( c.orders(), c.delivered(), c.cancelled(), open, c.onTime(),
                OpsMath.percent( c.onTime(), c.delivered() ), OpsMath.percent( c.cancelled(), c.orders() ),
                c.revenue(), avgDelivery );

        final Map<String, Long> statusCounts = new LinkedHashMap<>();
        statusCounts.put( OrderStatus.PLACED.label(), c.openPlaced() );
        statusCounts.put( OrderStatus.CLAIMED.label(), c.openClaimed() );
        statusCounts.put( OrderStatus.PICKED_UP.label(), c.openPickedUp() );
        statusCounts.put( OrderStatus.DELIVERED.label(), c.delivered() );
        statusCounts.put( OrderStatus.CANCELLED.label(), c.cancelled() );

        final LocalDate today = now.toLocalDate();
        final Map<LocalDate, long[]> hourly = stats.ordersPerHour( today.minusDays( 1 ).atStartOfDay(), now );
        final OrdersPerHour perHour = new OrdersPerHour( hourly.getOrDefault( today, new long[24] ),
                hourly.getOrDefault( today.minusDays( 1 ), new long[24] ) );

        // Sparklines: always the last 7 days, with empty days filled in.
        final LocalDate firstDay = today.minusDays( 6 );
        final Map<LocalDate, DayStat> byDay = new LinkedHashMap<>();
        stats.daily( firstDay.atStartOfDay(), now, targetSeconds )
                .forEach( row -> byDay.put( row.day(), row.toStat() ) );
        final List<DayStat> daily = new ArrayList<>();
        for ( LocalDate d = firstDay; !d.isAfter( today ); d = d.plusDays( 1 ) ) {
            daily.add( byDay.getOrDefault( d,
                    new DayStat( d, 0, null, null, BigDecimal.ZERO.setScale( 2 ), null ) ) );
        }

        final Config config = new Config( props.targetMinutes(), props.lowStockThreshold(),
                props.ticketAmberMinutes(), props.ticketRedMinutes(), props.boardColumnCap() );

        return new OpsSummaryDto( window.param(), from, now, config, totals, statusCounts, stages, perHour, daily,
                stats.topDishes( from, now ), stats.lowStock( props.lowStockThreshold() ), stats.openIncidents() );
    }
}
