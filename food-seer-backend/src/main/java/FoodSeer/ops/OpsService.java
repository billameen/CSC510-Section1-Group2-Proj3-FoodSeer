package FoodSeer.ops;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import FoodSeer.constant.OrderStatus;
import FoodSeer.dto.OpsBoardDto;
import FoodSeer.dto.OpsBoardDto.Item;
import FoodSeer.dto.OpsBoardDto.Ticket;
import FoodSeer.dto.OpsSummaryDto;
import FoodSeer.dto.OpsSummaryDto.Config;
import FoodSeer.dto.OpsSummaryDto.DayStat;
import FoodSeer.dto.OpsSummaryDto.OrdersPerHour;
import FoodSeer.dto.OpsSummaryDto.StageStat;
import FoodSeer.dto.OpsSummaryDto.Totals;
import FoodSeer.entity.AllergyAcknowledgment;
import FoodSeer.entity.Order;
import FoodSeer.entity.OrderLine;
import FoodSeer.repositories.AllergyAcknowledgmentRepository;
import FoodSeer.repositories.OrderRepository;

/**
 * Builds the Command Center summary. All the counting happens in SQL
 * ({@link OpsStatsRepository}); this class only picks the time bounds and
 * turns counts into percentages.
 */
@Service
public class OpsService {

    /** The board's columns, in order. */
    static final List<OrderStatus> OPEN = List.of( OrderStatus.PLACED, OrderStatus.CLAIMED, OrderStatus.PICKED_UP );

    private final OpsStatsRepository              stats;
    private final OpsProperties                   props;
    private final OrderRepository                 orders;
    private final AllergyAcknowledgmentRepository acknowledgments;

    /**
     * @param stats
     *            the SQL behind the numbers
     * @param props
     *            foodseer.ops.* settings
     * @param orders
     *            orders, for the board
     * @param acknowledgments
     *            allergy hand-off acknowledgments, for the board
     */
    public OpsService ( final OpsStatsRepository stats, final OpsProperties props, final OrderRepository orders,
            final AllergyAcknowledgmentRepository acknowledgments ) {
        this.stats = stats;
        this.props = props;
        this.orders = orders;
        this.acknowledgments = acknowledgments;
    }

    /**
     * @return every open order, oldest first
     */
    public OpsBoardDto board () {
        return board( LocalDateTime.now() );
    }

    /**
     * @param now
     *            the current time, for ticket ages
     * @return every open order, oldest first
     */
    @Transactional ( readOnly = true )
    public OpsBoardDto board ( final LocalDateTime now ) {
        final List<Order> open = new ArrayList<>( orders.findByStatusIn( OPEN ) );
        open.sort( Comparator.comparing( ( final Order o ) -> o.getCreatedAt() == null ? now : o.getCreatedAt() )
                .thenComparing( Order::getId ) );

        // One query for every hand-off on the board, not one per ticket.
        final Set<String> acked = new HashSet<>();
        if ( !open.isEmpty() ) {
            for ( final AllergyAcknowledgment a : acknowledgments
                    .findByOrderIdIn( open.stream().map( Order::getId ).toList() ) ) {
                acked.add( a.getOrder().getId() + ":" + a.getActorRole() );
            }
        }

        final Map<String, Long> counts = new LinkedHashMap<>();
        OPEN.forEach( s -> counts.put( s.label(), 0L ) );
        final List<Ticket> tickets = new ArrayList<>();
        for ( final Order o : open ) {
            counts.merge( o.getStatus().label(), 1L, Long::sum );
            final LocalDateTime placedAt = o.getCreatedAt() == null ? now : o.getCreatedAt();
            final String restrictions = o.getAllergyRestrictions();
            final boolean allergy = restrictions != null && !restrictions.isBlank();
            tickets.add( new Ticket( o.getId(), o.getStatus().label(), placedAt,
                    Math.max( 0, Duration.between( placedAt, now ).getSeconds() ), items( o ),
                    o.getDriver() == null ? null : o.getDriver().getUsername(), allergy,
                    allergy ? restrictions.trim() : null, acked.contains( o.getId() + ":STAFF" ),
                    acked.contains( o.getId() + ":DRIVER" ) ) );
        }
        return new OpsBoardDto( now, counts, tickets );
    }

    /** Groups an order's lines (one per unit) into dishes with quantities, in order. */
    private static List<Item> items ( final Order order ) {
        final Map<String, Integer> byName = new LinkedHashMap<>();
        if ( order.getLines() != null && !order.getLines().isEmpty() ) {
            for ( final OrderLine line : order.getLines() ) {
                byName.merge( line.getFoodName(), 1, Integer::sum );
            }
        }
        else if ( order.getFoods() != null ) {
            // Orders from before line snapshots existed.
            order.getFoods().forEach( f -> byName.merge( f.getFoodName(), 1, Integer::sum ) );
        }
        final List<Item> items = new ArrayList<>();
        byName.forEach( ( name, qty ) -> items.add( new Item( name, qty ) ) );
        return items;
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

        // Sparklines: always the last 7 days. Read first, because for today
        // and 7d the window is exactly some of these days, so the totals are
        // the sum of their rows and need no query of their own.
        final LocalDate today = now.toLocalDate();
        final LocalDate firstDay = today.minusDays( 6 );
        final List<OpsStatsRepository.DayRow> days = stats.daily( firstDay.atStartOfDay(), now, targetSeconds );

        final OpsStatsRepository.Counts c = switch ( window ) {
            case TODAY -> days.stream().filter( d -> d.day().equals( today ) ).map( OpsStatsRepository.DayRow::counts )
                    .reduce( OpsStatsRepository.Counts.NONE, OpsStatsRepository.Counts::plus );
            case D7 -> days.stream().map( OpsStatsRepository.DayRow::counts )
                    .reduce( OpsStatsRepository.Counts.NONE, OpsStatsRepository.Counts::plus );
            case H24 -> stats.totals( from, now, targetSeconds );
        };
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

        final Map<LocalDate, long[]> hourly = stats.ordersPerHour( today.minusDays( 1 ).atStartOfDay(), now );
        final OrdersPerHour perHour = new OrdersPerHour( hourly.getOrDefault( today, new long[24] ),
                hourly.getOrDefault( today.minusDays( 1 ), new long[24] ) );

        // Empty days are filled in, so there are always 7 points.
        final Map<LocalDate, DayStat> byDay = new LinkedHashMap<>();
        days.forEach( row -> byDay.put( row.day(), row.toStat() ) );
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
